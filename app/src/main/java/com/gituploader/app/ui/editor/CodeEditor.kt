package com.gituploader.app.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material3.MaterialTheme
import com.gituploader.app.ui.components.Text
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gituploader.app.data.EditorSettings
import com.gituploader.app.util.BlockOps
import com.gituploader.app.util.Brackets
import com.gituploader.app.util.Completion
import com.gituploader.app.util.EditorOps
import com.gituploader.app.util.Folding
import com.gituploader.app.util.Snippets
import com.gituploader.app.util.Span
import com.gituploader.app.util.Syntax
import kotlinx.coroutines.delay

private const val MAX_HIGHLIGHT_CHARS = 200_000
private const val MAX_FIND_MATCHES = 3000

enum class EditorShortcut { SAVE, FIND, QUICK_OPEN, PALETTE }

private class SyntaxTransformation(
    private val spans: List<Span>,
    private val matches: List<IntRange>,
    private val current: Int,
    private val palette: EditorPalette,
    private val hidden: List<Folding.Hidden>,
    private val bracket: Pair<Int, Int>?
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        if (spans.isEmpty() && matches.isEmpty() && hidden.isEmpty() && bracket == null) return TransformedText(text, OffsetMapping.Identity)
        val orig = text.text
        val shown = if (hidden.isEmpty()) orig else Folding.transformedText(orig, hidden)
        val b = AnnotatedString.Builder(shown)
        val len = shown.length
        fun mapped(s: Int, e: Int): Pair<Int, Int>? {
            if (hidden.isEmpty()) return if (s < len && e > s) s to minOf(e, len) else null
            if (hidden.any { s >= it.start && e <= it.end }) return null
            val ms = Folding.toTransformed(s, hidden)
            val me = Folding.toTransformed(e, hidden)
            return if (me > ms && ms < len) ms to minOf(me, len) else null
        }
        for (sp in spans) mapped(sp.start, sp.end)?.let { (s, e) -> b.addStyle(palette.styleFor(sp.tok), s, e) }
        matches.forEachIndexed { i, r ->
            mapped(r.first, r.last + 1)?.let { (s, e) ->
                b.addStyle(androidx.compose.ui.text.SpanStyle(background = if (i == current) palette.matchActive else palette.matchBg), s, e)
            }
        }
        bracket?.let { (x, y) ->
            for (pos in intArrayOf(x, y)) mapped(pos, pos + 1)?.let { (s, e) ->
                b.addStyle(androidx.compose.ui.text.SpanStyle(background = palette.fg.copy(alpha = 0.22f)), s, e)
            }
        }
        for (h in hidden) {
            val t = Folding.toTransformed(h.start, hidden)
            if (t + Folding.ELLIPSIS.length <= len) b.addStyle(
                androidx.compose.ui.text.SpanStyle(color = palette.gutterFg, background = palette.currentLine), t, t + Folding.ELLIPSIS.length
            )
        }
        val mapping = if (hidden.isEmpty()) OffsetMapping.Identity else object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = Folding.toTransformed(offset.coerceIn(0, orig.length), hidden).coerceIn(0, len)
            override fun transformedToOriginal(offset: Int) = Folding.toOriginal(offset.coerceIn(0, len), hidden).coerceIn(0, orig.length)
        }
        return TransformedText(b.toAnnotatedString(), mapping)
    }
}

/** Gutter text (original line numbers + fold markers) and, per visual line, the 0-based logical line it starts (or -1). */
private fun buildGutter(
    layout: TextLayoutResult, original: String, hidden: List<Folding.Hidden>,
    regionStarts: Set<Int>, folds: Set<Int>
): Pair<String, IntArray> {
    val shown = layout.layoutInput.text.text
    val sb = StringBuilder()
    val map = IntArray(layout.lineCount) { -1 }
    var lastOrig = 0
    var origLine = 0
    for (v in 0 until layout.lineCount) {
        val s = layout.getLineStart(v)
        if (s == 0 || shown.getOrNull(s - 1) == '\n') {
            val o = Folding.toOriginal(s, hidden).coerceAtMost(original.length)
            for (i in lastOrig until o) if (original[i] == '\n') origLine++
            lastOrig = maxOf(lastOrig, o)
            sb.append(origLine + 1)
            sb.append(if (origLine in regionStarts) (if (origLine in folds) " ▸" else " ▾") else "  ")
            map[v] = origLine
        }
        sb.append('\n')
    }
    return sb.toString().trimEnd('\n') to map
}

@Composable
fun CodeEditor(
    doc: TabDoc,
    settings: EditorSettings,
    palette: EditorPalette,
    find: FindState,
    onShortcut: (EditorShortcut) -> Unit,
    onMatchCount: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val text = doc.tfv.text
    val lang = remember(doc.path) { Syntax.languageFor(doc.path) }
    val spans = remember(text, lang) {
        if (text.length <= MAX_HIGHLIGHT_CHARS) Syntax.tokenize(text, lang) else emptyList()
    }
    val regex = if (find.open) find.compile()?.getOrNull() else null
    val matches: List<IntRange> = remember(text, regex) {
        if (regex == null) emptyList()
        else regex.findAll(text).filter { it.value.isNotEmpty() }.take(MAX_FIND_MATCHES).map { it.range }.toList()
    }
    LaunchedEffect(matches.size, find.open) { onMatchCount(matches.size) }
    if (find.current >= matches.size && find.current != 0) find.current = 0

    val regions = remember(text, lang.id) { Folding.regions(text, lang.id) }
    val regionStarts = remember(regions) { regions.map { it.startLine }.toSet() }
    val lineCount = remember(text) { text.count { it == '\n' } }
    // Line numbers shift when lines are added/removed, so folds are reset then (they are cheap to redo).
    var prevLineCount by remember(doc) { mutableStateOf(lineCount) }
    LaunchedEffect(lineCount) {
        if (prevLineCount != lineCount) { prevLineCount = lineCount; if (doc.folds.isNotEmpty()) doc.folds = emptySet() }
    }
    val hidden = remember(text, regions, doc.folds) { Folding.hiddenRanges(text, regions, doc.folds) }
    val caret = doc.tfv.selection.let { if (it.collapsed) it.start else -1 }
    // The block (function, class, if …) whose header or closing line holds the caret is outlined, like VS Code.
    val hlBlock = remember(text, regions, caret) {
        if (caret < 0) null else {
            val line = BlockOps.lineOfOffset(text, caret)
            BlockOps.fromRegions(text, regions).filter { it.startLine == line || it.endLine == line }
                .minByOrNull { it.endLine - it.startLine }
                ?.let { b -> BlockOps.linesRange(text, b.startLine, b.endLine) }
        }
    }
    val bracket = remember(text, caret) { if (caret >= 0 && text.length < 60_000) Brackets.match(text, caret) else null }
    val transformation = remember(spans, matches, find.current, palette, hidden, bracket) {
        SyntaxTransformation(spans, matches, find.current, palette, hidden, bracket)
    }
    fun unfoldFor(offset: Int): Boolean {
        val line = text.substring(0, offset.coerceIn(0, text.length)).count { it == '\n' }
        val hit = regions.filter { it.startLine in doc.folds && line > it.startLine && line <= it.lastHiddenLine }.map { it.startLine }
        if (hit.isEmpty()) return false
        doc.folds = doc.folds - hit.toSet()
        return true
    }
    val fontSize = settings.fontSize.sp
    val textStyle = remember(settings.fontSize, palette) {
        TextStyle(fontFamily = FontFamily.Monospace, fontSize = fontSize, lineHeight = (settings.fontSize * 1.55f).sp, color = palette.fg)
    }
    val gutterStyle = remember(settings.fontSize, palette) {
        textStyle.copy(color = palette.gutterFg, textAlign = TextAlign.End)
    }

    val vScroll = rememberScrollState(doc.scrollY)
    val hScroll = rememberScrollState()
    var viewportH by remember { mutableStateOf(0) }
    var viewportW by remember { mutableStateOf(0) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    DisposableEffect(doc) { onDispose { doc.scrollY = vScroll.value } }
    var layout by remember(doc) { mutableStateOf<TextLayoutResult?>(null) }

    // History snapshot after a short typing pause
    LaunchedEffect(text) {
        delay(500)
        doc.pushHistory()
    }

    // Scroll to the current find match
    LaunchedEffect(find.current, matches.size, layout?.layoutInput?.text?.text?.length) {
        val l = layout ?: return@LaunchedEffect
        val r = matches.getOrNull(find.current) ?: return@LaunchedEffect
        if (unfoldFor(r.first)) return@LaunchedEffect
        val t = Folding.toTransformed(r.first, hidden)
        if (t < l.layoutInput.text.length) {
            val y = l.getLineTop(l.getLineForOffset(t))
            vScroll.animateScrollTo((y - viewportH / 3f).toInt().coerceAtLeast(0))
        }
    }
    // Scroll to a requested offset (search result, go to line)
    LaunchedEffect(doc.reveal, layout) {
        val off = doc.reveal ?: return@LaunchedEffect
        val l = layout ?: return@LaunchedEffect
        val o = off.coerceIn(0, doc.tfv.text.length)
        if (unfoldFor(o)) return@LaunchedEffect
        val to = Folding.toTransformed(o, hidden)
        if (l.layoutInput.text.length >= to) {
            val y = l.getLineTop(l.getLineForOffset(to.coerceAtMost(l.layoutInput.text.length)))
            doc.tfv = doc.tfv.copy(selection = TextRange(o))
            vScroll.animateScrollTo((y - viewportH / 3f).toInt().coerceAtLeast(0))
            doc.reveal = null
        }
    }

    // Keep the caret on screen: when typing, when the selection moves, and when the keyboard changes the viewport height.
    LaunchedEffect(doc.tfv.selection.end, viewportH, viewportW, layout) {
        val l = layout ?: return@LaunchedEffect
        if (viewportH <= 0 || doc.reveal != null) return@LaunchedEffect
        val off = Folding.toTransformed(doc.tfv.selection.end.coerceIn(0, doc.tfv.text.length), hidden).coerceAtMost(l.layoutInput.text.length)
        val rect = l.getCursorRect(off)
        val padTop = with(density) { 6.dp.toPx() }
        val margin = with(density) { (settings.fontSize * 1.55f * 1.5f).sp.toPx() }
        val top = rect.top + padTop
        val bottom = rect.bottom + padTop
        val v = vScroll.value
        if (bottom + margin > v + viewportH) vScroll.animateScrollTo((bottom + margin - viewportH).toInt().coerceAtLeast(0))
        else if (top - margin < v) vScroll.animateScrollTo((top - margin).toInt().coerceAtLeast(0))
        if (!settings.wrap && viewportW > 0) {
            val gutter = with(density) { 48.dp.toPx() }
            val x = rect.left
            val h = hScroll.value
            val room = viewportW - gutter
            if (x + 40f > h + room) hScroll.animateScrollTo((x + 40f - room).toInt().coerceAtLeast(0))
            else if (x < h + 20f) hScroll.animateScrollTo((x - 40f).toInt().coerceAtLeast(0))
        }
    }

    val lineComment = remember(lang) {
        when (lang.id) {
            "python", "ruby", "shell", "yaml", "config" -> "#"
            "sql", "lua" -> "--"
            "xml", "markdown", "json", "plain" -> ""
            else -> "//"
        }
    }

    Row(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bg)
            .onSizeChanged { viewportH = it.height; viewportW = it.width }
            .verticalScroll(vScroll)
            .padding(top = 6.dp, bottom = 120.dp)
    ) {
        if (settings.lineNumbers) {
            val built = remember(layout, hidden, regionStarts, doc.folds) { layout?.let { buildGutter(it, text, hidden, regionStarts, doc.folds) } }
            Text(
                text = built?.first ?: "1",
                style = gutterStyle,
                softWrap = false,
                modifier = Modifier
                    .background(palette.gutterBg)
                    .pointerInput(layout, built) {
                        fun lineAt(y: Float): Int {
                            val l = layout ?: return -1
                            val map = built?.second ?: return -1
                            val v = l.getLineForVerticalPosition(y).coerceIn(0, map.lastIndex.coerceAtLeast(0))
                            return map.getOrNull(v) ?: -1
                        }
                        detectTapGestures(
                            // tap: fold marker toggles the block, any other line number selects that line
                            onTap = { off ->
                                val logical = lineAt(off.y)
                                if (logical < 0) return@detectTapGestures
                                if (logical in regionStarts && !doc.shiftMode) doc.folds = if (logical in doc.folds) doc.folds - logical else doc.folds + logical
                                else EditorActions.selectLineAt(doc, logical)
                            },
                            // long press always selects the line (even on a fold marker)
                            onLongPress = { off -> lineAt(off.y).let { if (it >= 0) EditorActions.selectLineAt(doc, it) } }
                        )
                    }
                    .padding(start = 8.dp, end = 8.dp)
                    .widthIn(min = 24.dp)
            )
        }
        Box(
            Modifier
                .weight(1f)
                .then(if (settings.wrap) Modifier else Modifier.horizontalScroll(hScroll))
                .drawBehind {
                    val l = layout ?: return@drawBehind
                    hlBlock?.let { r ->
                        val a = Folding.toTransformed(r.min.coerceIn(0, doc.tfv.text.length), hidden).coerceAtMost(l.layoutInput.text.length)
                        val b = Folding.toTransformed(r.max.coerceIn(0, doc.tfv.text.length), hidden).coerceAtMost(l.layoutInput.text.length)
                        val top = l.getLineTop(l.getLineForOffset(a))
                        val bottom = l.getLineBottom(l.getLineForOffset(b))
                        drawRect(palette.fg.copy(alpha = 0.07f), topLeft = Offset(0f, top), size = Size(size.width, bottom - top))
                        drawRect(palette.fg.copy(alpha = 0.45f), topLeft = Offset(0f, top), size = Size(3.dp.toPx(), bottom - top))
                    }
                    val sel = doc.tfv.selection
                    val tOff = Folding.toTransformed(sel.start.coerceIn(0, doc.tfv.text.length), hidden)
                    if (sel.collapsed && tOff <= l.layoutInput.text.length) {
                        val line = l.getLineForOffset(tOff)
                        val top = l.getLineTop(line)
                        drawRect(
                            palette.currentLine,
                            topLeft = Offset(0f, top),
                            size = Size(size.width, l.getLineBottom(line) - top)
                        )
                    }
                }
        ) {
            BasicTextField(
                value = doc.tfv,
                onValueChange = { new ->
                    if (doc.shiftMode && new.text == doc.tfv.text) {
                        // Shift mode: a tap or caret move extends the selection from the anchor.
                        doc.tfv = new.copy(selection = TextRange(doc.anchor.coerceIn(0, new.text.length), new.selection.end))
                    } else if (!doc.readOnly) {
                        doc.tfv = EditorOps.afterEdit(doc.tfv, new, settings.tabSize, settings.autoPair)
                    } else {
                        doc.tfv = doc.tfv.copy(selection = new.selection)
                    }
                },
                readOnly = doc.readOnly,
                textStyle = textStyle,
                cursorBrush = SolidColor(palette.fg),
                visualTransformation = transformation,
                onTextLayout = { layout = it },
                modifier = Modifier
                    .padding(start = 8.dp, end = 24.dp)
                    .then(if (settings.wrap) Modifier.fillMaxWidth() else Modifier.widthIn(min = 200.dp))
                    .onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when {
                            ev.key == Key.Tab && !doc.readOnly -> {
                                val expanded = if (!ev.isShiftPressed) Snippets.tryExpand(doc.tfv, lang.id, settings.tabSize) else null
                                doc.tfv = expanded ?: EditorOps.tab(doc.tfv, settings.tabSize, ev.isShiftPressed); true
                            }
                            ev.isCtrlPressed && ev.key == Key.S -> { onShortcut(EditorShortcut.SAVE); true }
                            ev.isCtrlPressed && ev.key == Key.F -> { onShortcut(EditorShortcut.FIND); true }
                            ev.isCtrlPressed && ev.key == Key.P -> {
                                onShortcut(if (ev.isShiftPressed) EditorShortcut.PALETTE else EditorShortcut.QUICK_OPEN); true
                            }
                            ev.isCtrlPressed && ev.key == Key.L -> { EditorActions.selectLine(doc); true }
                            ev.isCtrlPressed && ev.isShiftPressed && ev.key == Key.K && !doc.readOnly -> { EditorActions.deleteLine(doc); true }
                            ev.isCtrlPressed && ev.isShiftPressed && ev.key == Key.Backspace && !doc.readOnly -> { EditorActions.deleteBlock(doc); true }
                            ev.isCtrlPressed && ev.isShiftPressed && ev.key == Key.LeftBracket -> { EditorActions.toggleFold(doc); true }
                            ev.isCtrlPressed && ev.isShiftPressed && ev.key == Key.RightBracket -> { EditorActions.toggleFold(doc); true }
                            ev.isAltPressed && ev.isShiftPressed && ev.key == Key.DirectionRight -> { EditorActions.expandSelection(doc); true }
                            ev.isCtrlPressed && ev.key == Key.Z -> { if (ev.isShiftPressed) doc.redo() else doc.undo(); true }
                            ev.isCtrlPressed && ev.key == Key.Y -> { doc.redo(); true }
                            ev.isCtrlPressed && ev.key == Key.Slash && !doc.readOnly -> {
                                doc.tfv = EditorOps.toggleComment(doc.tfv, lineComment); true
                            }
                            else -> false
                        }
                    }
            )
        }
    }
}

/** Keys that are hard to reach on a phone keyboard + line commands. */
@Composable
fun SymbolBar(
    doc: TabDoc,
    settings: EditorSettings,
    palette: EditorPalette,
    modifier: Modifier = Modifier,
    onMessage: (String) -> Unit = {}
) {
    val symbols = listOf(
        "→" to null, "{}" to 1, "()" to 1, "[]" to 1, "<>" to 1, "\"\"" to 1, "'" to 0, "`" to 0,
        ";" to 0, ":" to 0, "=" to 0, "." to 0, "," to 0, "/" to 0, "\\" to 0, "|" to 0, "&" to 0,
        "!" to 0, "?" to 0, "#" to 0, "$" to 0, "%" to 0, "*" to 0, "+" to 0, "-" to 0, "_" to 0, "~" to 0, "^" to 0, "@" to 0
    )
    val lang = remember(doc.path) { Syntax.languageFor(doc.path) }
    val tfv = doc.tfv
    val suggestions = remember(tfv.text, tfv.selection.start, lang) {
        if (tfv.selection.collapsed) Completion.suggest(tfv.text, tfv.selection.start, lang) else emptyList()
    }
    Column(modifier.fillMaxWidth().background(palette.currentLine)) {
    if (suggestions.isNotEmpty()) Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        suggestions.forEach { w ->
            Box(
                Modifier.padding(vertical = 4.dp).background(palette.bg, androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                    .clickable { doc.tfv = Completion.apply(doc.tfv, w) }.padding(horizontal = 12.dp, vertical = 5.dp)
            ) { Text(w, color = palette.fg, fontFamily = FontFamily.Monospace, fontSize = 14.sp, maxLines = 1) }
        }
    }
    // Structural editing: select / expand / fold / delete lines and whole blocks.
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BarKey("⇧ Select", palette, active = doc.shiftMode) { EditorActions.toggleShift(doc) }
        BarKey("Line", palette) { EditorActions.selectLine(doc) }
        BarKey("Expand", palette) { EditorActions.expandSelection(doc) }
        BarKey("Block", palette) { if (!EditorActions.selectBlock(doc)) onMessage("The caret is not inside a block.") }
        BarKey("Fold", palette) { if (!EditorActions.toggleFold(doc)) onMessage("Nothing to fold here.") }
        BarKey("Fold all", palette) { EditorActions.foldAll(doc) }
        BarKey("Unfold all", palette) { EditorActions.unfoldAll(doc) }
        if (!doc.readOnly) {
            BarKey("Del line", palette) { EditorActions.deleteLine(doc) }
            BarKey("Del block", palette) { if (!EditorActions.deleteBlock(doc)) onMessage("The caret is not inside a block.") }
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
        BarKey("⌨▾", palette) { keyboard?.hide() }
        BarKey("⟲", palette, enabled = doc.canUndo) { doc.undo() }
        BarKey("⟳", palette, enabled = doc.canRedo) { doc.redo() }
        BarKey("◀", palette) { moveCaret(doc, -1) }
        BarKey("▶", palette) { moveCaret(doc, 1) }
        BarKey("▲", palette) { moveCaretLine(doc, -1) }
        BarKey("▼", palette) { moveCaretLine(doc, 1) }
        BarKey("⇥", palette) { doc.tfv = Snippets.tryExpand(doc.tfv, lang.id, settings.tabSize) ?: EditorOps.tab(doc.tfv, settings.tabSize, false) }
        BarKey("⇤", palette) { doc.tfv = EditorOps.tab(doc.tfv, settings.tabSize, true) }
        symbols.drop(1).forEach { (s, back) ->
            BarKey(s, palette) { doc.tfv = EditorOps.insert(doc.tfv, s, back ?: 0) }
        }
    }
    }
}

private fun moveCaret(doc: TabDoc, delta: Int) {
    EditorActions.setCaret(doc, (doc.tfv.selection.end + delta).coerceIn(0, doc.tfv.text.length))
}

private fun moveCaretLine(doc: TabDoc, delta: Int) {
    val t = doc.tfv.text
    val pos = doc.tfv.selection.end.coerceIn(0, t.length)
    val lineStart = t.lastIndexOf('\n', pos - 1) + 1
    val col = pos - lineStart
    val target = if (delta < 0) {
        if (lineStart == 0) return
        val ps = t.lastIndexOf('\n', lineStart - 2) + 1
        ps + minOf(col, lineStart - 1 - ps)
    } else {
        val e = t.indexOf('\n', pos)
        if (e < 0) return
        val ne = t.indexOf('\n', e + 1).let { if (it < 0) t.length else it }
        e + 1 + minOf(col, ne - (e + 1))
    }
    EditorActions.setCaret(doc, target)
}

@Composable
private fun BarKey(label: String, palette: EditorPalette, enabled: Boolean = true, active: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier
            .height(38.dp)
            .widthIn(min = 36.dp)
            .background(if (active) palette.fg.copy(alpha = 0.22f) else androidx.compose.ui.graphics.Color.Transparent, androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (enabled) palette.fg else palette.gutterFg.copy(alpha = 0.4f),
            fontFamily = if (label.length > 2) FontFamily.SansSerif else FontFamily.Monospace,
            fontSize = if (label.length > 2) 13.sp else 17.sp,
            fontWeight = if (active) androidx.compose.ui.text.font.FontWeight.Bold else null,
            overflow = TextOverflow.Clip,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
    }
}

@Composable
fun EditorStatusBar(
    doc: TabDoc,
    settings: EditorSettings,
    palette: EditorPalette,
    langLabel: String,
    modifier: Modifier = Modifier
) {
    val t = doc.tfv.text
    val cursor = doc.tfv.selection.start.coerceIn(0, t.length)
    val line = remember(cursor, t) { EditorOps.lineOfOffset(t, cursor) }
    val col = remember(cursor, t) { cursor - (t.lastIndexOf('\n', cursor - 1) + 1) + 1 }
    val lines = remember(t) { t.count { it == '\n' } + 1 }
    val selLen = doc.tfv.selection.length
    Row(
        modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.primary)
            .padding(horizontal = 10.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val c = MaterialTheme.colorScheme.onPrimary
        Text("Ln $line, Col $col" + if (selLen > 0) " ($selLen sel)" else "", color = c, fontSize = 11.sp, maxLines = 1)
        Text("$lines lines", color = c, fontSize = 11.sp, maxLines = 1)
        Text("Spaces: ${settings.tabSize}", color = c, fontSize = 11.sp, maxLines = 1)
        Text("UTF-8", color = c, fontSize = 11.sp, maxLines = 1)
        Text(langLabel, color = c, fontSize = 11.sp, maxLines = 1)
        if (doc.readOnly) Text("READ-ONLY", color = c, fontSize = 11.sp, maxLines = 1)
    }
}

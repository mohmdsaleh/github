package com.gituploader.app.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.focus.focusRequester
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.filled.Preview
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import com.gituploader.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gituploader.app.data.GitHubContentItem
import com.gituploader.app.ui.AppUiState
import com.gituploader.app.ui.MainViewModel
import com.gituploader.app.ui.RepoTab
import com.gituploader.app.ui.components.DiffView
import com.gituploader.app.ui.components.MarkdownView
import com.gituploader.app.ui.components.openUrl
import com.gituploader.app.ui.editor.CodeEditor
import com.gituploader.app.ui.editor.DocKind
import com.gituploader.app.ui.editor.EditorPalette
import com.gituploader.app.ui.editor.EditorShortcut
import com.gituploader.app.ui.editor.EditorStatusBar
import com.gituploader.app.ui.editor.ExplorerPanel
import com.gituploader.app.ui.editor.FileIcon
import com.gituploader.app.ui.editor.SymbolBar
import com.gituploader.app.ui.editor.TabDoc
import com.gituploader.app.ui.editor.effectiveTree
import com.gituploader.app.util.DiffUtil
import com.gituploader.app.util.Folding
import com.gituploader.app.util.Outline
import com.gituploader.app.util.Snippets
import com.gituploader.app.util.WorkflowLint
import com.gituploader.app.util.EditorOps
import com.gituploader.app.util.Syntax
import com.gituploader.app.util.formatFileSize
import kotlinx.coroutines.launch
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

@OptIn(ExperimentalSerializationApi::class)
private val prettyJson = Json { prettyPrint = true; prettyPrintIndent = "  " }

private fun formatJson(text: String): String? = try {
    prettyJson.encodeToString(JsonElement.serializer(), Json.parseToJsonElement(text))
} catch (_: Exception) {
    null
}

@Composable
fun EditorTab(
    state: AppUiState,
    vm: MainViewModel,
    palette: EditorPalette,
    onQuickOpen: () -> Unit,
    onPalette: () -> Unit,
    onSettings: () -> Unit,
    onUploadFiles: (String) -> Unit,
    onUploadFolder: (String) -> Unit,
    zen: Boolean,
    onToggleZen: () -> Unit
) {
    val ws = vm.workspace
    val doc = ws.activeDoc
    val repo = state.selectedRepo ?: return
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var menuOpen by remember { mutableStateOf(false) }
    var closeCandidate by remember { mutableStateOf<TabDoc?>(null) }
    var showCommit by remember { mutableStateOf(false) }
    var showGoto by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var showProblems by remember { mutableStateOf(false) }
    var showHunks by remember { mutableStateOf(false) }
    var showChangeAll by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<TabDoc?>(null) }
    var matchCount by remember { mutableStateOf(0) }
    var showSymbols by remember { mutableStateOf(false) }
    var showSnippets by remember { mutableStateOf(false) }
    var showCompare by remember { mutableStateOf(false) }
    var showGist by remember { mutableStateOf(false) }

    val dirtyPaths = ws.docs.filter { it.dirty }.map { it.path }.toSet()
    // Autosave: unsaved edits are written to private storage shortly after you stop typing (survives crashes / process death).
    LaunchedEffect(doc?.text) { if (doc?.dirty == true) { kotlinx.coroutines.delay(1500); vm.persistDrafts() } }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = drawerState.currentValue == DrawerValue.Open,
        drawerContent = {
            ModalDrawerSheet(Modifier.width(310.dp)) {
                LaunchedEffect(state.selectedBranch) { vm.loadExplorer() }
                val eff = effectiveTree(state.explorer.entries, ws.pending, ws.docs)
                ExplorerPanel(
                    repoName = repo.name,
                    explorer = state.explorer.copy(entries = eff.entries),
                    status = eff.status,
                    dirtyPaths = dirtyPaths,
                    onOpenFile = { vm.openDoc(it); scope.launch { drawerState.close() } },
                    onToggleDir = { vm.toggleExpand(it) },
                    onNewFile = { vm.newFile(it); scope.launch { drawerState.close() } },
                    onNewFolder = { vm.createFolder(it) },
                    onRefresh = { vm.loadExplorer(force = true) },
                    onCollapseAll = { vm.collapseAll() },
                    onRename = { e -> vm.requestMoveItems(listOf(e.toItem())) },
                    onDelete = { e -> vm.deleteItems(listOf(e.toItem())) },
                    onDownload = { e -> vm.downloadItems(listOf(e.toItem())) },
                    onCopyPath = { clipboard.setText(AnnotatedString(it)) },
                    onHistory = { vm.showHistoryFor(it); scope.launch { drawerState.close() } },
                    onSearchIn = { vm.searchInFolder(it); scope.launch { drawerState.close() } },
                    onUploadFiles = onUploadFiles,
                    onUploadFolder = onUploadFolder,
                    onClose = { scope.launch { drawerState.close() } }
                )
            }
        }
    ) {
        Column(Modifier.fillMaxSize().background(palette.bg)) {
            // ---- Toolbar ----
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { scope.launch { drawerState.open() } }) { Icon(Icons.Default.Menu, "Explorer") }
                Text(
                    text = doc?.path?.let { if (it.length > 44) "…" + it.takeLast(43) else it } ?: "No file open",
                    modifier = Modifier.weight(1f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                IconButton(onClick = onQuickOpen) { Icon(Icons.Default.Search, "Quick open") }
                if (doc != null && doc.isText) {
                    if (Syntax.isMarkdown(doc.path) || EditorOps.isWebPreviewable(doc.path)) {
                        IconButton(onClick = { doc.preview = !doc.preview }) {
                            Icon(if (doc.preview) Icons.Default.Edit else Icons.Default.Preview, "Toggle preview")
                        }
                    }
                    IconButton(onClick = onToggleZen) { Icon(if (zen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen, if (zen) "Exit full screen" else "Full screen") }
                    IconButton(onClick = { ws.find.open = !ws.find.open }) { Icon(Icons.Default.Search, "Find & replace", tint = if (ws.find.open) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) }
                    IconButton(onClick = { showCommit = true }, enabled = doc.dirty) { Icon(Icons.Default.Check, "Commit this file") }
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, "More") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        EditorMenu(
                            doc = doc, state = state, vm = vm, repoFullName = repo.fullName,
                            onDismiss = { menuOpen = false }, onGoto = { showGoto = true }, onSettings = onSettings,
                            onPalette = onPalette, onZen = onToggleZen, zen = zen,
                            onDelete = { confirmDelete = doc }, onCommit = { showCommit = true },
                            onCopy = { clipboard.setText(AnnotatedString(it)) },
                            onOpenUrl = { openUrl(context, it) },
                            onSymbols = { showSymbols = true }, onSnippets = { showSnippets = true }, onCompare = { showCompare = true }, onGist = { showGist = true }, onRename = { showRename = true }, onChangeAll = { showChangeAll = true }, onHunks = { showHunks = true }
                        )
                    }
                }
            }
            val typing = com.gituploader.app.ui.components.rememberImeVisible()
            if (zen && !typing) {
                // Full-screen mode has no app bar, so keep a slim bar with the way out.
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(doc?.name ?: "", Modifier.weight(1f), fontSize = 12.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (doc != null && doc.isText) {
                        IconButton(onClick = { ws.find.open = !ws.find.open }, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.Search, "Find", Modifier.size(18.dp)) }
                        IconButton(onClick = { showCommit = true }, enabled = doc.dirty, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.Check, "Commit", Modifier.size(18.dp)) }
                    }
                    IconButton(onClick = onToggleZen, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.FullscreenExit, "Exit full screen", Modifier.size(18.dp)) }
                }
            }
            if (!typing) {
                TabStrip(vm, palette, onClose = { d -> if (d.dirty) closeCandidate = d else vm.closeDoc(d) })
                HorizontalDivider()
            }

            if (doc == null) {
                Welcome(palette, onQuickOpen, onExplorer = { scope.launch { drawerState.open() } }, onNew = { vm.loadExplorer(); scope.launch { drawerState.open() } }, onPalette = onPalette)
            } else {
                if (doc.isText && ws.find.open) {
                    EditorFindBar(doc, ws.find, matchCount, palette)
                }
                if (!typing && state.settings.showProblems && doc.isText && doc.path.startsWith(".github/workflows/") && (doc.path.endsWith(".yml") || doc.path.endsWith(".yaml"))) {
                    val warnings = remember(doc.text) { WorkflowLint.check(doc.text) }
                    val sig = warnings.joinToString("|")
                    if (doc.dismissedLint != sig) Surface(color = if (warnings.isEmpty()) androidx.compose.ui.graphics.Color(0x3322AA44) else androidx.compose.ui.graphics.Color(0x33D29922)) {
                        Row(Modifier.fillMaxWidth().padding(start = 10.dp), verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                                Text(if (warnings.isEmpty()) "✓ Workflow check passed" else "⚠ ${warnings.size} workflow issue(s)", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                warnings.take(4).forEach { Text("• $it", fontSize = 11.sp) }
                            }
                            IconButton(onClick = { doc.dismissedLint = sig }, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.Close, "Close", Modifier.size(16.dp)) }
                        }
                    }
                }
                if (!typing && state.settings.showProblems && doc.isText && !doc.path.startsWith(".github/workflows/")) {
                    val problems = remember(doc.text, doc.path) { com.gituploader.app.util.SyntaxLint.check(doc.path, doc.text) }
                    val sig = problems.joinToString("|") { "${it.line}:${it.message}" }
                    if (problems.isNotEmpty() && doc.dismissedLint != sig) {
                        Surface(color = androidx.compose.ui.graphics.Color(0x33F85149), modifier = Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("⚠ Line ${problems[0].line}: ${problems[0].message}" + (if (problems.size > 1) "  (+${problems.size - 1})" else ""), fontSize = 12.sp,
                                    modifier = Modifier.weight(1f).clickable { if (problems.size > 1) showProblems = true else doc.reveal = EditorOps.offsetOfLine(doc.text, problems[0].line) }.padding(horizontal = 10.dp, vertical = 6.dp),
                                    maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                IconButton(onClick = { doc.dismissedLint = sig }, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.Close, "Close", Modifier.size(16.dp)) }
                            }
                        }
                    }
                }
                if (!typing && doc.isText && !doc.path.startsWith(".github/workflows/")) {
                    val caretLine = EditorOps.lineOfOffset(doc.text, doc.tfv.selection.start)
                    val lang = remember(doc.path) { Syntax.languageFor(doc.path).id }
                    val crumbs = remember(caretLine, doc.text.length, doc.path) { if (doc.text.length < 300_000) com.gituploader.app.util.Breadcrumbs.at(doc.text, lang, caretLine) else emptyList() }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(doc.path.split('/').takeLast(2).joinToString(" › "), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        crumbs.forEach { c ->
                            Text(" › ", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(c.name, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.clickable { doc.reveal = EditorOps.offsetOfLine(doc.text, c.line) })
                        }
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (doc.kind) {
                        DocKind.LOADING -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        DocKind.TEXT -> {
                            if (doc.preview && EditorOps.isWebPreviewable(doc.path)) {
                                WebPreview(doc.text)
                            } else if (doc.preview && Syntax.isMarkdown(doc.path)) {
                                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState()).padding(14.dp)) {
                                    MarkdownView(doc.text, palette = palette)
                                }
                            } else androidx.compose.runtime.key(doc) {
                                com.gituploader.app.ui.components.Ltr { CodeEditor(doc, state.settings, palette, ws.find, onShortcut = { sc ->
                                    when (sc) {
                                        EditorShortcut.SAVE -> if (doc.dirty) showCommit = true
                                        EditorShortcut.FIND -> ws.find.open = true
                                        EditorShortcut.QUICK_OPEN -> onQuickOpen()
                                        EditorShortcut.PALETTE -> onPalette()
                                        EditorShortcut.BACK -> vm.navigateBack()
                                    }
                                }, onMatchCount = { matchCount = it }, onFontSize = { n -> vm.updateSettings { it.copy(fontSize = n) } }) }
                            }
                        }
                        DocKind.IMAGE -> ImageDoc(doc)
                        DocKind.BINARY -> InfoDoc("Binary file (${formatFileSize(doc.size)}) cannot be shown as text.") { vm.downloadItems(listOf(doc.toItem())) }
                        DocKind.TOO_LARGE -> InfoDoc("This file is ${formatFileSize(doc.size)} — too large for the editor.") { vm.downloadItems(listOf(doc.toItem())) }
                    }
                }
                ws.split?.let { sp ->
                    if (sp.isText && sp !== doc && sp in ws.docs) {
                        HorizontalDivider(thickness = 3.dp, color = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f).fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                FileIcon(sp.name); Spacer(Modifier.width(6.dp))
                                Text(sp.path + if (sp.dirty) " ●" else "", Modifier.weight(1f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                TextButton(onClick = { val a = ws.activeDoc; ws.activate(sp); ws.split = a }) { Text("Swap") }
                                IconButton(onClick = { ws.split = null }, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.Close, "Close split", Modifier.size(16.dp)) }
                            }
                            androidx.compose.runtime.key(sp) {
                                com.gituploader.app.ui.components.Ltr { CodeEditor(sp, state.settings, palette, ws.find, onShortcut = {}, onMatchCount = {}) }
                            }
                        }
                    }
                }
                if (doc.isText && !doc.preview) {
                    if (state.settings.symbolBar && !doc.readOnly) com.gituploader.app.ui.components.Ltr { SymbolBar(doc, state.settings, palette, onMessage = { vm.notify(it) }) }
                    if (!typing) EditorStatusBar(doc, state.settings, palette, Syntax.languageFor(doc.path).label)
                }
            }
        }
    }

    closeCandidate?.let { d ->
        AlertDialog(
            onDismissRequest = { closeCandidate = null },
            title = { Text("Unsaved changes") },
            text = { Text("${d.name} has changes that are not committed. Close it and lose them?") },
            confirmButton = { TextButton(onClick = { vm.closeDoc(d); closeCandidate = null }) { Text("Discard", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { closeCandidate = null }) { Text("Keep") } }
        )
    }
    confirmDelete?.let { d ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete ${d.name}?") },
            text = { Text(if (d.isNew) "The new file has not been committed; it will just be discarded." else "The deletion is staged. It is committed together with your other changes from the Changes tab.") },
            confirmButton = { TextButton(onClick = { vm.deleteDocFile(d); confirmDelete = null }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } }
        )
    }
    if (showCommit && doc != null) {
        QuickCommitDialog(doc, state.selectedBranch, onDismiss = { showCommit = false }) { msg ->
            showCommit = false
            vm.commitChanges(com.gituploader.app.ui.ChangeSelection(setOf(doc.path), emptySet(), emptySet(), emptySet()), msg, null)
        }
    }
    if (showGist && doc != null) {
        NewGistDialog(doc.name, doc.text, onDismiss = { showGist = false }) { d, n, c, p -> showGist = false; vm.createGist(d, n, c, p) }
    }
    if (showSymbols && doc != null) {
        val lang = Syntax.languageFor(doc.path)
        val symbols = remember(doc.text, doc.path) { Outline.symbols(doc.text, lang.id) }
        var q by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSymbols = false },
            title = { Text("Go to symbol") },
            text = {
                Column {
                    OutlinedTextField(q, { q = it }, singleLine = true, placeholder = { Text("Filter…") }, modifier = Modifier.fillMaxWidth())
                    val shown = symbols.filter { q.isBlank() || it.name.contains(q, ignoreCase = true) }
                    if (shown.isEmpty()) Text("No symbols found in this file.", Modifier.padding(8.dp), style = MaterialTheme.typography.bodySmall)
                    androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 380.dp)) {
                        items(shown, key = { "${it.line}:${it.name}" }) { sy ->
                            Row(
                                Modifier.fillMaxWidth().clickable { showSymbols = false; doc.reveal = EditorOps.offsetOfLine(doc.text, sy.line) }.padding(start = (sy.depth * 14).dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(sy.kind, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(54.dp), maxLines = 1)
                                Text(sy.name, Modifier.weight(1f), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${sy.line}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSymbols = false }) { Text("Close") } }
        )
    }
    if (showSnippets && doc != null) {
        val lang = Syntax.languageFor(doc.path)
        AlertDialog(
            onDismissRequest = { showSnippets = false },
            title = { Text("Insert snippet (${lang.label})") },
            text = {
                Column {
                    Text("Tip: type the trigger word and press Tab (or ⇥ in the symbol bar) to expand it.", style = MaterialTheme.typography.labelSmall)
                    androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 400.dp)) {
                        items(Snippets.forLanguage(lang.id), key = { it.trigger }) { sn ->
                            Column(Modifier.fillMaxWidth().clickable {
                                showSnippets = false
                                doc.tfv = if (sn.trigger == "date") EditorOps.insert(doc.tfv, java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date()))
                                else Snippets.insertAt(doc.tfv, sn.body, state.settings.tabSize)
                            }.padding(vertical = 8.dp)) {
                                Row { Text(sn.title, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f)); Text(sn.trigger, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, color = MaterialTheme.colorScheme.primary) }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSnippets = false }) { Text("Close") } }
        )
    }
    if (showCompare && doc != null) {
        var ref by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCompare = false },
            title = { Text("Compare ${doc.name} with…") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(ref, { ref = it }, singleLine = true, label = { Text("Branch, tag or commit SHA") }, modifier = Modifier.fillMaxWidth())
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.branches.forEach { b -> androidx.compose.material3.AssistChip(onClick = { ref = b.name }, label = { Text(b.name) }) }
                    }
                }
            },
            confirmButton = { Button(onClick = { showCompare = false; vm.compareFile(doc.path, ref) }, enabled = ref.isNotBlank()) { Text("Compare") } },
            dismissButton = { TextButton(onClick = { showCompare = false }) { Text("Cancel") } }
        )
    }
    state.fileCompare?.let { fc ->
        val current = doc
        AlertDialog(
            onDismissRequest = { vm.closeFileCompare() },
            title = { Text("${fc.path.substringAfterLast('/')} — ${fc.ref.take(12)} → current") },
            text = {
                if (fc.loading || fc.remote == null) Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)); Text("Loading…") }
                else {
                    val diff = remember(fc.remote, current?.text) { DiffUtil.diff(fc.remote, current?.text.orEmpty()) }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("+${diff.added}  −${diff.removed} (red = in ${fc.ref.take(12)}, green = in your version)", style = MaterialTheme.typography.labelMedium)
                        if (diff.lines.isEmpty()) Text("Identical.") else DiffView(diff.lines.take(500), maxHeight = 340)
                    }
                }
            },
            confirmButton = {
                if (current != null && fc.remote != null && !current.readOnly) TextButton(onClick = { current.replaceAll(fc.remote); vm.closeFileCompare() }) { Text("Use that version") }
            },
            dismissButton = { TextButton(onClick = { vm.closeFileCompare() }) { Text("Close") } }
        )
    }
    state.importChoices?.let { choices ->
        AlertDialog(
            onDismissRequest = { vm.dismissImportChoices() },
            title = { Text("Which one?") },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) { choices.forEach { fq -> TextButton(onClick = { doc?.let { d -> vm.applyImport(d, fq) } ?: vm.dismissImportChoices() }) { Text(fq, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) } } } },
            confirmButton = { TextButton(onClick = { vm.dismissImportChoices() }) { Text("Cancel") } }
        )
    }
    state.definitionHits?.let { hits ->
        AlertDialog(
            onDismissRequest = { vm.dismissDefinitions() },
            title = { Text("Definitions") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    hits.forEach { h ->
                        TextButton(onClick = { vm.openDefinition(doc, h) }) { Text("${h.path}:${h.line + 1}", maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { vm.dismissDefinitions() }) { Text("Close") } }
        )
    }
    if (showHunks && doc != null) {
        val hunks = remember(doc.text, doc.original) { com.gituploader.app.util.Hunks.compute(doc.original, doc.text) }
        AlertDialog(
            onDismissRequest = { showHunks = false },
            title = { Text("${hunks.size} changed block(s)") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (hunks.isEmpty()) Text("No differences from the committed version.")
                    hunks.take(40).forEach { h ->
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Line ${h.newStart + 1}", fontWeight = FontWeight.SemiBold, fontSize = 12.sp, modifier = Modifier.weight(1f).clickable { showHunks = false; doc.reveal = EditorOps.offsetOfLine(doc.text, h.newStart) })
                                TextButton(onClick = { doc.replaceAll(com.gituploader.app.util.Hunks.revert(doc.text, h)) }, enabled = !doc.readOnly) { Text("Revert this block") }
                            }
                            com.gituploader.app.util.Hunks.rows(h).take(12).forEach { r ->
                                Row(Modifier.fillMaxWidth()) {
                                    Text(r.left ?: "", Modifier.weight(1f).background(if (r.left != null) androidx.compose.ui.graphics.Color(0x33F85149) else androidx.compose.ui.graphics.Color.Transparent).padding(horizontal = 3.dp), fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontSize = 10.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                    Spacer(Modifier.width(2.dp))
                                    Text(r.right ?: "", Modifier.weight(1f).background(if (r.right != null) androidx.compose.ui.graphics.Color(0x3322AA44) else androidx.compose.ui.graphics.Color.Transparent).padding(horizontal = 3.dp), fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontSize = 10.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                }
                            }
                            if (h.oldLines.size > 12 || h.newLines.size > 12) Text("…", fontSize = 10.sp)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showHunks = false }) { Text("Close") } }
        )
    }
    if (showProblems && doc != null) {
        val problems = remember(doc.text, doc.path) { com.gituploader.app.util.SyntaxLint.check(doc.path, doc.text) }
        AlertDialog(
            onDismissRequest = { showProblems = false },
            title = { Text("Problems (${problems.size})") },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) { problems.forEach { p -> TextButton(onClick = { showProblems = false; doc.reveal = EditorOps.offsetOfLine(doc.text, p.line) }) { Text("Line ${p.line}: ${p.message}", fontSize = 12.sp) } } } },
            confirmButton = { TextButton(onClick = { showProblems = false }) { Text("Close") } }
        )
    }
    if (showChangeAll && doc != null) {
        val target = remember { if (doc.tfv.selection.collapsed) com.gituploader.app.util.Occurrences.wordAt(doc.text, doc.tfv.selection.start) else doc.text.substring(doc.tfv.selection.min, doc.tfv.selection.max) }
        var repl by remember { mutableStateOf(target) }
        val count = remember { if (doc.tfv.selection.collapsed) com.gituploader.app.util.Occurrences.wholeWord(doc.text, target, 10_000).size else com.gituploader.app.util.Occurrences.exact(doc.text, target, 10_000).size }
        AlertDialog(
            onDismissRequest = { showChangeAll = false },
            title = { Text("Change all $count occurrence(s)") },
            text = { OutlinedTextField(repl, { repl = it }, label = { Text("Replace \"${target.take(30)}\" with") }, singleLine = true) },
            confirmButton = { Button(onClick = { showChangeAll = false; val (t, n) = com.gituploader.app.util.Occurrences.replaceAll(doc.tfv, repl); doc.replaceAll(t); vm.showMessage("Changed $n occurrence(s)") }, enabled = target.isNotEmpty() && repl != target) { Text("Change all") } },
            dismissButton = { TextButton(onClick = { showChangeAll = false }) { Text("Cancel") } }
        )
    }
    if (showRename && doc != null) {
        val oldName = remember { com.gituploader.app.util.Definitions.wordAt(doc.text, doc.tfv.selection.start) }
        var newName by remember { mutableStateOf(oldName) }
        AlertDialog(
            onDismissRequest = { showRename = false },
            title = { Text(if (oldName.isEmpty()) "Rename symbol" else "Rename '$oldName'") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(newName, { newName = it }, singleLine = true, label = { Text("New name") })
                    Text("Every whole-word match in the project is listed first so you can review it. It is a text search, not type-aware: check strings and comments.", style = MaterialTheme.typography.labelSmall)
                }
            },
            confirmButton = { Button(onClick = { showRename = false; vm.renameSymbol(doc, newName.trim()) }, enabled = oldName.isNotEmpty() && newName.isNotBlank() && newName != oldName) { Text("Review matches") } },
            dismissButton = { TextButton(onClick = { showRename = false }) { Text("Cancel") } }
        )
    }
    if (showGoto && doc != null) {
        var line by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showGoto = false },
            title = { Text("Go to line") },
            text = { OutlinedTextField(line, { line = it.filter(Char::isDigit) }, singleLine = true, label = { Text("Line number") }) },
            confirmButton = {
                Button(onClick = {
                    showGoto = false
                    line.toIntOrNull()?.let { doc.reveal = EditorOps.offsetOfLine(doc.text, it) }
                }, enabled = line.isNotEmpty()) { Text("Go") }
            },
            dismissButton = { TextButton(onClick = { showGoto = false }) { Text("Cancel") } }
        )
    }
}

private fun com.gituploader.app.ui.TreeFile.toItem() =
    GitHubContentItem(name = path.substringAfterLast('/'), path = path, sha = sha, size = size, type = if (isDir) "dir" else "file")

private fun TabDoc.toItem() = GitHubContentItem(name = name, path = path, sha = sha.orEmpty(), size = size, type = "file")

@Composable
private fun EditorMenu(
    doc: TabDoc?, state: AppUiState, vm: MainViewModel, repoFullName: String,
    onDismiss: () -> Unit, onGoto: () -> Unit, onSettings: () -> Unit, onPalette: () -> Unit,
    onZen: () -> Unit, zen: Boolean, onDelete: () -> Unit, onCommit: () -> Unit,
    onCopy: (String) -> Unit, onOpenUrl: (String) -> Unit,
    onSymbols: () -> Unit, onSnippets: () -> Unit, onCompare: () -> Unit, onGist: () -> Unit,
    onRename: () -> Unit = {},
    onChangeAll: () -> Unit = {},
    onHunks: () -> Unit = {}
) {
    @Composable fun Item(label: String, enabled: Boolean = true, action: () -> Unit) {
        DropdownMenuItem(text = { Text(label) }, enabled = enabled, onClick = { onDismiss(); action() })
    }
    Item("Command palette…", action = onPalette)
    Item(if (zen) "Exit full screen" else "Full screen (hide bars)", action = onZen)
    Item("Settings & themes…", action = onSettings)
    if (doc == null) return
    HorizontalDivider()
    if (doc.isText) {
        val t = doc.tfv
        Item("Go to line…", action = onGoto)
        Item("Go to symbol…", action = onSymbols)
        Item("Go to definition") { vm.goToDefinition(doc) }
        Item("Find usages") { vm.findUsages(doc) }
        if (!doc.readOnly && (doc.path.endsWith(".kt") || doc.path.endsWith(".java"))) Item("Add import for name…") { vm.suggestImports(doc) }
        if (!doc.readOnly) Item("Rename symbol…") { onRename() }
        Item("Fold all blocks") { doc.folds = Folding.regions(doc.text, Syntax.languageFor(doc.path).id).map { it.startLine }.toSet() }
        Item("Unfold all") { doc.folds = emptySet() }
        Item("Changes in this file (side by side)", enabled = !doc.isNew && doc.dirty, action = onHunks)
        Item(if (EditorOps.lineOfOffset(doc.text, doc.tfv.selection.start) in doc.bookmarks) "Remove bookmark" else "Add bookmark here") {
            val ln = EditorOps.lineOfOffset(doc.text, doc.tfv.selection.start)
            doc.bookmarks = if (ln in doc.bookmarks) doc.bookmarks - ln else doc.bookmarks + ln
        }
        Item("Next bookmark", enabled = doc.bookmarks.isNotEmpty()) {
            val ln = EditorOps.lineOfOffset(doc.text, doc.tfv.selection.start)
            (doc.bookmarks.sorted().firstOrNull { it > ln } ?: doc.bookmarks.minOrNull())?.let { doc.reveal = EditorOps.offsetOfLine(doc.text, it) }
        }
        Item("Previous bookmark", enabled = doc.bookmarks.isNotEmpty()) {
            val ln = EditorOps.lineOfOffset(doc.text, doc.tfv.selection.start)
            (doc.bookmarks.sorted().lastOrNull { it < ln } ?: doc.bookmarks.maxOrNull())?.let { doc.reveal = EditorOps.offsetOfLine(doc.text, it) }
        }
        Item(if (state.settings.showProblems) "Hide errors & warnings" else "Show errors & warnings") { vm.updateSettings { it.copy(showProblems = !it.showProblems) }; doc.dismissedLint = null }
        Item("Go back (previous position)") { vm.navigateBack() }
        Item(if (state.settings.minimap) "Hide minimap" else "Show minimap") { vm.updateSettings { it.copy(minimap = !it.minimap) } }
        Item(if (state.settings.indentGuides) "Hide indent guides" else "Show indent guides") { vm.updateSettings { it.copy(indentGuides = !it.indentGuides) } }
        Item(if (state.settings.bracketColors) "Plain brackets" else "Colorize bracket pairs") { vm.updateSettings { it.copy(bracketColors = !it.bracketColors) } }
        Item("Toggle word wrap") { vm.updateSettings { it.copy(wrap = !it.wrap) } }
        Item("Font size +") { vm.updateSettings { it.copy(fontSize = (it.fontSize + 1).coerceAtMost(28)) } }
        Item("Font size −") { vm.updateSettings { it.copy(fontSize = (it.fontSize - 1).coerceAtLeast(8)) } }
        Item(if (doc.readOnly) "Make editable" else "Make read-only") { doc.readOnly = !doc.readOnly }
        if (!doc.readOnly) {
            HorizontalDivider()
            val comment = when (Syntax.languageFor(doc.path).id) {
                "python", "ruby", "shell", "yaml", "config" -> "#"; "sql", "lua" -> "--"; "xml", "markdown", "json", "plain" -> ""; else -> "//"
            }
            if (comment.isNotEmpty()) Item("Toggle line comment") { doc.tfv = EditorOps.toggleComment(t, comment) }
            Item("Insert snippet…", action = onSnippets)
            Item("Select line") { com.gituploader.app.ui.editor.EditorActions.selectLine(doc) }
            Item("Expand selection") { com.gituploader.app.ui.editor.EditorActions.expandSelection(doc) }
            Item("Select block (function)") { if (!com.gituploader.app.ui.editor.EditorActions.selectBlock(doc)) vm.notify("The caret is not inside a block.") }
            Item("Fold / unfold block") { if (!com.gituploader.app.ui.editor.EditorActions.toggleFold(doc)) vm.notify("Nothing to fold here.") }
            Item("Fold all") { com.gituploader.app.ui.editor.EditorActions.foldAll(doc) }
            Item("Unfold all") { com.gituploader.app.ui.editor.EditorActions.unfoldAll(doc) }
            Item("Delete block (function)") { if (!com.gituploader.app.ui.editor.EditorActions.deleteBlock(doc)) vm.notify("The caret is not inside a block.") }
            Item("Duplicate line") { doc.tfv = EditorOps.duplicateLine(t) }
            Item("Delete line") { doc.tfv = EditorOps.deleteLine(t) }
            Item("Move line up") { doc.tfv = EditorOps.moveLine(t, true) }
            Item("Move line down") { doc.tfv = EditorOps.moveLine(t, false) }
            Item("Indent") { doc.tfv = EditorOps.indentLines(t, " ".repeat(state.settings.tabSize), false) }
            Item("Outdent") { doc.tfv = EditorOps.indentLines(t, " ".repeat(state.settings.tabSize), true) }
            HorizontalDivider()
            Item("Select next occurrence") { doc.tfv = com.gituploader.app.util.Occurrences.selectNext(doc.tfv) }
            Item("Change all occurrences…", action = onChangeAll)
            Item("Join lines") { doc.tfv = com.gituploader.app.util.SurroundOps.joinLines(t) }
            Item("Surround selection with ( )", enabled = !t.selection.collapsed) { doc.tfv = com.gituploader.app.util.SurroundOps.surround(t, '(') }
            Item("Surround selection with { }", enabled = !t.selection.collapsed) { doc.tfv = com.gituploader.app.util.SurroundOps.surround(t, '{') }
            Item("Surround selection with \" \"", enabled = !t.selection.collapsed) { doc.tfv = com.gituploader.app.util.SurroundOps.surround(t, '"') }
            Item("Remove surrounding pair") { doc.tfv = com.gituploader.app.util.SurroundOps.unsurround(t) }
            Item("UPPERCASE") { doc.tfv = com.gituploader.app.util.CaseOps.applyToSelection(t, com.gituploader.app.util.CaseOps::upper) }
            Item("lowercase") { doc.tfv = com.gituploader.app.util.CaseOps.applyToSelection(t, com.gituploader.app.util.CaseOps::lower) }
            Item("Title Case") { doc.tfv = com.gituploader.app.util.CaseOps.applyToSelection(t, com.gituploader.app.util.CaseOps::title) }
            Item("camelCase") { doc.tfv = com.gituploader.app.util.CaseOps.applyToSelection(t, com.gituploader.app.util.CaseOps::camel) }
            Item("PascalCase") { doc.tfv = com.gituploader.app.util.CaseOps.applyToSelection(t, com.gituploader.app.util.CaseOps::pascal) }
            Item("snake_case") { doc.tfv = com.gituploader.app.util.CaseOps.applyToSelection(t, com.gituploader.app.util.CaseOps::snake) }
            Item("kebab-case") { doc.tfv = com.gituploader.app.util.CaseOps.applyToSelection(t, com.gituploader.app.util.CaseOps::kebab) }
            Item("CONSTANT_CASE") { doc.tfv = com.gituploader.app.util.CaseOps.applyToSelection(t, com.gituploader.app.util.CaseOps::constant) }
            HorizontalDivider()
            val ext = doc.path.substringAfterLast('.', "").lowercase()
            if (ext == "json") {
                Item("Format JSON") { com.gituploader.app.util.Formatter.json(doc.text)?.let { doc.replaceAll(it) } ?: vm.showMessage("This JSON has errors; fix them first.") }
                Item("Minify JSON") { com.gituploader.app.util.Formatter.minifyJson(doc.text)?.let { doc.replaceAll(it) } ?: vm.showMessage("This JSON has errors; fix them first.") }
            }
            Item("Tidy whitespace") { doc.replaceAll(com.gituploader.app.util.Formatter.tidy(doc.text)) }
            Item("Sort lines (A→Z)") { doc.replaceAll(EditorOps.sortLines(doc.text, t.selection)) }
            Item("Sort lines (Z→A), unique") { doc.replaceAll(EditorOps.sortLines(doc.text, t.selection, descending = true, unique = true)) }
            Item("Tabs → spaces") { doc.replaceAll(EditorOps.tabsToSpaces(doc.text, state.settings.tabSize)) }
            Item("Ensure final newline") { doc.replaceAll(EditorOps.ensureFinalNewline(doc.text)) }
            Item("Trim trailing whitespace") { doc.replaceAll(doc.text.lines().joinToString("\n") { it.trimEnd() }) }
        }
        Item("Copy all text") { onCopy(doc.text) }
        Item("Create gist from this file…", action = onGist)
        HorizontalDivider()
        if (doc.dirty) {
            Item("Commit this file…", action = onCommit)
            Item("Discard changes") { vm.discardDoc(doc) }
        }
        if (!doc.isNew) Item("Reload from GitHub") { vm.reloadDoc(doc) }
        if (!doc.isNew) Item("Compare with branch / commit…", action = onCompare)
    }
    if (!doc.isNew) {
        Item("Blame (who changed each line)") { vm.openBlame(doc.path) }
        Item("Download") { vm.downloadItems(listOf(doc.toItem())) }
        Item("History") { vm.showHistoryFor(doc.path) }
        Item("Rename / Move…") { vm.requestMoveItems(listOf(doc.toItem())) }
        Item("Open on GitHub") { onOpenUrl("https://github.com/$repoFullName/blob/${state.selectedBranch}/${doc.path}") }
    }
    Item("Copy path") { onCopy(doc.path) }
    HorizontalDivider()
    if (doc.isText) {
        if (vm.workspace.split === doc) Item("Close split view") { vm.workspace.split = null }
        else Item("Split view: show this file in the lower pane") { vm.workspace.split = doc }
    }
    Item("Close tab") { vm.closeDoc(doc) }
    Item("Close all tabs") { vm.workspace.clear() }
    Item(if (doc.isNew) "Discard new file" else "Delete file…", action = onDelete)
}

@Composable
private fun TabStrip(vm: MainViewModel, palette: EditorPalette, onClose: (TabDoc) -> Unit) {
    val ws = vm.workspace
    if (ws.docs.isEmpty()) return
    LazyRow(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant)) {
        items(ws.docs.toList(), key = { it.path }) { d ->
            val selected = ws.activeDoc === d
            Row(
                Modifier
                    .background(if (selected) palette.bg else MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { ws.activate(d) }
                    .padding(start = 10.dp, end = 4.dp)
                    .height(38.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FileIcon(d.name)
                Spacer(Modifier.width(6.dp))
                Text(
                    d.name, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 140.dp),
                    color = if (selected) palette.fg else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (d.isNew) FontWeight.Medium else FontWeight.Normal
                )
                if (d.dirty) Text(" ●", fontSize = 12.sp, color = androidx.compose.ui.graphics.Color(0xFFE2C08D))
                IconButton(onClick = { onClose(d) }, modifier = Modifier.size(28.dp)) { Icon(Icons.Default.Close, "Close tab", Modifier.size(15.dp)) }
            }
        }
    }
}

@Composable
private fun Welcome(palette: EditorPalette, onQuickOpen: () -> Unit, onExplorer: () -> Unit, onNew: () -> Unit, onPalette: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(30.dp))
        Text("GitUploader Editor", color = palette.fg, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("Edit any file in your repository, then commit everything together from the Changes tab.", color = palette.gutterFg, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        Button(onClick = onExplorer, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Folder, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Open Explorer") }
        OutlinedButton(onClick = onQuickOpen, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Search, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Quick open a file") }
        OutlinedButton(onClick = onNew, modifier = Modifier.fillMaxWidth()) { Icon(Icons.AutoMirrored.Filled.NoteAdd, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("New file") }
        OutlinedButton(onClick = onPalette, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Settings, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Command palette") }
        Text(
            "Hardware keyboard: Ctrl+S commit • Ctrl+F find • Ctrl+P quick open • Ctrl+Shift+P commands • Ctrl+/ comment • Ctrl+Z / Ctrl+Y undo / redo • Tab indent",
            color = palette.gutterFg, fontSize = 11.sp
        )
    }
}

@Composable
private fun InfoDoc(text: String, onDownload: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(14.dp))
        Button(onClick = onDownload) { Icon(Icons.Default.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Download") }
    }
}

@Composable
private fun ImageDoc(doc: TabDoc) {
    val bmp = remember(doc.sha) { doc.imageBytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState()).padding(12.dp)) {
        if (bmp != null) {
            Image(bmp, doc.name, contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth())
            Text("${bmp.width} × ${bmp.height} • ${formatFileSize(doc.size)}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
        } else Text("This image format cannot be previewed.")
    }
}

/** Small single-purpose text box: far shorter than an OutlinedTextField, so the find bar leaves room for the code. */
@Composable
private fun CompactField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, isError: Boolean = false, maxLines: Int = 3) {
    val border = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline
    androidx.compose.foundation.text.BasicTextField(
        value = value, onValueChange = onChange, maxLines = maxLines,
        textStyle = androidx.compose.ui.text.TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
        modifier = modifier,
        decorationBox = { inner ->
            Box(
                Modifier.fillMaxWidth().heightIn(min = 38.dp)
                    .background(MaterialTheme.colorScheme.surface, androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                    .border(1.dp, border, androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.isEmpty()) Text(placeholder, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                inner()
            }
        }
    )
}

@Composable
private fun FindToggle(label: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(34.dp)
            .background(if (on) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent, androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant) }
}

@Composable
private fun EditorFindBar(doc: TabDoc, find: com.gituploader.app.ui.editor.FindState, count: Int, palette: EditorPalette) {
    val result = find.compile()
    val invalid = result?.isFailure == true
    var showReplace by remember { mutableStateOf(find.replacement.isNotEmpty()) }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun step(delta: Int) { if (count > 0) find.current = (find.current + delta + count) % count }
    Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(onClick = { showReplace = !showReplace }, modifier = Modifier.size(34.dp)) {
                    Icon(if (showReplace) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowRight, "Toggle replace", Modifier.size(20.dp))
                }
                CompactField(find.query, { find.query = it; find.current = 0 }, "Find", Modifier.weight(1f).focusRequester(focus), isError = invalid)
                Text(
                    when { invalid -> "bad regex"; find.query.isEmpty() -> ""; count == 0 -> "0/0"; else -> "${find.current + 1}/$count" },
                    fontSize = 11.sp, modifier = Modifier.padding(horizontal = 4.dp)
                )
                IconButton(onClick = { step(-1) }, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.KeyboardArrowUp, "Previous", Modifier.size(22.dp)) }
                IconButton(onClick = { step(1) }, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.KeyboardArrowDown, "Next", Modifier.size(22.dp)) }
                FindToggle("Aa", find.caseSensitive) { find.caseSensitive = !find.caseSensitive }
                FindToggle(".*", find.useRegex) { find.useRegex = !find.useRegex }
                IconButton(onClick = { find.open = false }, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.Close, "Close", Modifier.size(20.dp)) }
            }
            if (showReplace && !doc.readOnly) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(start = 36.dp)) {
                    CompactField(find.replacement, { find.replacement = it }, "Replace with", Modifier.weight(1f))
                    OutlinedButton(
                        onClick = {
                            val rx = result?.getOrNull() ?: return@OutlinedButton
                            val m = rx.findAll(doc.text).filter { it.value.isNotEmpty() }.toList().getOrNull(find.current) ?: return@OutlinedButton
                            val adapted = com.gituploader.app.util.SearchEngine.adaptReplacement(doc.text, find.replacement, find.useRegex)
                            val rep = if (find.useRegex) rx.replaceFirst(m.value, adapted) else adapted
                            doc.replaceAll(doc.text.replaceRange(m.range, rep))
                            // the next match slides into the current slot; make sure the index stays valid
                            if (find.current >= count - 1) find.current = 0
                        },
                        enabled = count > 0, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) { Text("Replace", fontSize = 12.sp) }
                    Button(
                        onClick = {
                            val rx = result?.getOrNull() ?: return@Button
                            val adapted = com.gituploader.app.util.SearchEngine.adaptReplacement(doc.text, find.replacement, find.useRegex)
                            doc.replaceAll(rx.replace(doc.text, if (find.useRegex) adapted else Regex.escapeReplacement(adapted)))
                        },
                        enabled = count > 0, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) { Text("All", fontSize = 12.sp) }
                }
            }
        }
    }
}

@Composable
private fun QuickCommitDialog(doc: TabDoc, branch: String, onDismiss: () -> Unit, onCommit: (String) -> Unit) {
    var msg by remember { mutableStateOf(if (doc.isNew) "Add ${doc.name}" else "Update ${doc.name}") }
    var showDiff by remember { mutableStateOf(true) }
    val diff = remember(doc.original, doc.text) { DiffUtil.diff(doc.original, doc.text) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Commit ${doc.name}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Branch: $branch  •  +${diff.added}  −${diff.removed}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                OutlinedTextField(msg, { msg = it }, label = { Text("Commit message") }, minLines = 1, maxLines = 4, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = { showDiff = !showDiff }) { Text(if (showDiff) "Hide changes" else "Review changes") }
                if (showDiff) DiffView(diff.lines.take(400), maxHeight = 260)
            }
        },
        confirmButton = { Button(onClick = { onCommit(msg) }, enabled = msg.isNotBlank()) { Text("Commit") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}


/** Renders HTML/SVG in a sandboxed WebView: JavaScript, file and content access are all disabled. */
@Composable
private fun WebPreview(html: String) {
    androidx.compose.ui.viewinterop.AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            android.webkit.WebView(ctx).apply {
                settings.javaScriptEnabled = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                settings.loadWithOverviewMode = true
                settings.useWideViewPort = true
            }
        },
        update = { it.loadDataWithBaseURL(null, html, "text/html", "utf-8", null) }
    )
}

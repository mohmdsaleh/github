package com.gituploader.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import com.gituploader.app.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gituploader.app.ui.editor.EditorPalette
import com.gituploader.app.ui.editor.EditorThemes
import com.gituploader.app.util.Syntax

private sealed interface Md {
    data class Heading(val level: Int, val text: String) : Md
    data class Para(val text: String) : Md
    data class Code(val lang: String, val code: String) : Md
    data class Item(val indent: Int, val marker: String, val text: String, val checked: Boolean?) : Md
    data class Quote(val text: String) : Md
    data class Table(val rows: List<List<String>>) : Md
    data object Rule : Md
}

private val tableSep = Regex("^\\s*\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?\\s*$")
private val itemRe = Regex("^(\\s*)([-*+]|\\d+[.)])\\s+(.*)$")
private val htmlTag = Regex("<[^>]+>")

private fun parseMarkdown(src: String): List<Md> {
    val lines = src.replace("\r\n", "\n").split('\n')
    val out = ArrayList<Md>()
    val para = StringBuilder()
    fun flush() { if (para.isNotBlank()) out += Md.Para(para.toString().trim()); para.clear() }
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val t = line.trim()
        when {
            t.startsWith("```") || t.startsWith("~~~") -> {
                flush()
                val fence = t.take(3)
                val lang = t.drop(3).trim()
                val code = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trim().startsWith(fence)) { code.append(lines[i]).append('\n'); i++ }
                out += Md.Code(lang, code.toString().trimEnd('\n'))
            }
            t.isEmpty() -> flush()
            Regex("^#{1,6}\\s+.*").matches(t) -> {
                flush()
                val lvl = t.takeWhile { it == '#' }.length
                out += Md.Heading(lvl, t.drop(lvl).trim().trimEnd('#').trim())
            }
            Regex("^([-*_])(\\s*\\1){2,}$").matches(t) -> { flush(); out += Md.Rule }
            t.startsWith("|") && i + 1 < lines.size && tableSep.matches(lines[i + 1]) -> {
                flush()
                val rows = ArrayList<List<String>>()
                fun cells(l: String) = l.trim().trim('|').split('|').map { it.trim() }
                rows += cells(line)
                i += 2
                while (i < lines.size && lines[i].trim().startsWith("|")) { rows += cells(lines[i]); i++ }
                i--
                out += Md.Table(rows)
            }
            t.startsWith(">") -> {
                flush()
                val q = StringBuilder()
                while (i < lines.size && lines[i].trim().startsWith(">")) { q.append(lines[i].trim().removePrefix(">").trim()).append(' '); i++ }
                i--
                out += Md.Quote(q.toString().trim())
            }
            itemRe.matches(line) -> {
                flush()
                val m = itemRe.find(line)!!
                var body = m.groupValues[3]
                var checked: Boolean? = null
                if (body.startsWith("[ ] ")) { checked = false; body = body.drop(4) }
                else if (body.startsWith("[x] ", true)) { checked = true; body = body.drop(4) }
                out += Md.Item(m.groupValues[1].length / 2, m.groupValues[2], body, checked)
            }
            t.startsWith("<") && htmlTag.containsMatchIn(t) -> {
                flush()
                val stripped = htmlTag.replace(t, "").trim()
                if (stripped.isNotEmpty()) out += Md.Para(stripped)
            }
            else -> { if (para.isNotEmpty()) para.append(if (line.endsWith("  ")) "\n" else " "); para.append(t) }
        }
        i++
    }
    flush()
    return out
}

private val inlineRe = Regex(
    "(`+)(.+?)\\1|\\*\\*(.+?)\\*\\*|__(.+?)__|~~(.+?)~~|!\\[([^\\]]*)]\\(([^)\\s]+)[^)]*\\)|\\[([^\\]]+)]\\(([^)\\s]+)[^)]*\\)|(https?://[^\\s<>)\\]]+)|\\*([^*\\n]+)\\*|(?<![A-Za-z0-9])_([^_\\n]+)_(?![A-Za-z0-9])"
)

private fun inline(text: String, linkColor: androidx.compose.ui.graphics.Color, codeBg: androidx.compose.ui.graphics.Color): AnnotatedString = buildAnnotatedString {
    var pos = 0
    val linkStyles = TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline))
    for (m in inlineRe.findAll(text)) {
        if (m.range.first > pos) append(text.substring(pos, m.range.first))
        val g = m.groups
        when {
            g[2] != null -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg)) { append(g[2]!!.value) }
            g[3] != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(g[3]!!.value) }
            g[4] != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(g[4]!!.value) }
            g[5] != null -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { append(g[5]!!.value) }
            g[7] != null -> withLink(LinkAnnotation.Url(g[7]!!.value, linkStyles)) { append("🖼 " + g[6]!!.value.ifBlank { "image" }) }
            g[9] != null -> withLink(LinkAnnotation.Url(g[9]!!.value, linkStyles)) { append(g[8]!!.value) }
            g[10] != null -> withLink(LinkAnnotation.Url(g[10]!!.value, linkStyles)) { append(g[10]!!.value) }
            g[11] != null -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(g[11]!!.value) }
            g[12] != null -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(g[12]!!.value) }
        }
        pos = m.range.last + 1
    }
    if (pos < text.length) append(text.substring(pos))
}

/** Small, dependency-free Markdown renderer (GitHub flavoured subset). Links open in the browser. */
@Composable
fun MarkdownView(text: String, modifier: Modifier = Modifier, palette: EditorPalette? = null) {
    val dark = isSystemInDarkTheme()
    val pal = palette ?: if (dark) EditorThemes.darkPlus else EditorThemes.lightPlus
    val blocks = remember(text) { parseMarkdown(text) }
    val link = MaterialTheme.colorScheme.primary
    val codeBg = MaterialTheme.colorScheme.surfaceVariant
    SelectionContainer {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            blocks.forEach { b ->
                when (b) {
                    is Md.Heading -> {
                        Text(
                            inline(b.text, link, codeBg),
                            style = when (b.level) {
                                1 -> MaterialTheme.typography.headlineSmall
                                2 -> MaterialTheme.typography.titleLarge
                                3 -> MaterialTheme.typography.titleMedium
                                else -> MaterialTheme.typography.titleSmall
                            },
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = if (b.level <= 2) 8.dp else 4.dp)
                        )
                        if (b.level <= 2) HorizontalDivider()
                    }
                    is Md.Para -> Text(inline(b.text, link, codeBg), style = MaterialTheme.typography.bodyMedium)
                    is Md.Code -> {
                        val lang = remember(b.lang) { Syntax.languageFor("x." + b.lang.lowercase().let { if (it == "kotlin") "kt" else if (it == "javascript") "js" else if (it == "typescript") "ts" else if (it == "python") "py" else if (it == "bash" || it == "shell") "sh" else if (it == "yaml") "yml" else it }) }
                        val annotated = remember(b.code, lang) {
                            buildAnnotatedString {
                                append(b.code)
                                Syntax.tokenize(b.code, lang).forEach { s -> addStyle(pal.styleFor(s.tok), s.start, minOf(s.end, b.code.length)) }
                            }
                        }
                        Box(
                            Modifier.fillMaxWidth().background(pal.bg, RoundedCornerShape(8.dp)).horizontalScroll(rememberScrollState()).padding(10.dp)
                        ) {
                            Text(annotated, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = pal.fg, softWrap = false)
                        }
                    }
                    is Md.Item -> Row(Modifier.padding(start = (b.indent * 16).dp)) {
                        val bullet = when (b.checked) { true -> "☑"; false -> "☐"; null -> if (b.marker.first().isDigit()) b.marker else "•" }
                        Text("$bullet ", style = MaterialTheme.typography.bodyMedium)
                        Text(inline(b.text, link, codeBg), style = MaterialTheme.typography.bodyMedium)
                    }
                    is Md.Quote -> Row(Modifier.fillMaxWidth()) {
                        Box(Modifier.width(3.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outline))
                        Text(
                            inline(b.text, link, codeBg),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 10.dp)
                        )
                    }
                    is Md.Table -> Column(Modifier.horizontalScroll(rememberScrollState())) {
                        b.rows.forEachIndexed { r, row ->
                            Row(Modifier.background(if (r == 0) codeBg else androidx.compose.ui.graphics.Color.Transparent)) {
                                row.forEach { cell ->
                                    Text(
                                        inline(cell, link, codeBg),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = if (r == 0) FontWeight.Bold else FontWeight.Normal,
                                        modifier = Modifier.width(130.dp).padding(6.dp)
                                    )
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                    Md.Rule -> HorizontalDivider()
                }
            }
        }
    }
}

package com.gituploader.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import com.gituploader.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import com.gituploader.app.data.EditorSettings
import com.gituploader.app.ui.editor.EditorThemes
import com.gituploader.app.ui.editor.FileIcon
import com.gituploader.app.util.Fuzzy

class PaletteCommand(val title: String, val hint: String = "", val action: () -> Unit)

/** Ctrl+P: type part of a path (fuzzy). "file:42" jumps to a line. */
@Composable
fun QuickOpenDialog(
    paths: List<String>,
    openTabs: List<String>,
    loading: Boolean,
    onOpen: (path: String, line: Int?) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val lineSuffix = query.substringAfterLast(':', "").toIntOrNull()
    val q = if (lineSuffix != null) query.substringBeforeLast(':') else query
    val results = remember(q, paths, openTabs) { if (q.isBlank()) (openTabs + paths.filter { it !in openTabs }).take(60) else Fuzzy.filter(q, paths) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Quick open") },
        text = {
            Column {
                OutlinedTextField(
                    query, { query = it }, singleLine = true,
                    placeholder = { Text("file name…  (add :42 for a line)") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { results.firstOrNull()?.let { onOpen(it, lineSuffix) } }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus)
                )
                if (loading && paths.isEmpty()) Text("Indexing repository…", Modifier.padding(8.dp), style = MaterialTheme.typography.labelMedium)
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(results, key = { it }) { p ->
                        Row(Modifier.fillMaxWidth().clickable { onOpen(p, lineSuffix) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            FileIcon(p.substringAfterLast('/'))
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(p.substringAfterLast('/'), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (p.contains('/')) Text(p.substringBeforeLast('/'), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

/** Ctrl+Shift+P */
@Composable
fun CommandPaletteDialog(commands: List<PaletteCommand>, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val shown = remember(query, commands) {
        val terms = query.lowercase().split(' ').filter { it.isNotBlank() }
        commands.filter { c -> terms.all { c.title.lowercase().contains(it) || c.hint.lowercase().contains(it) } }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Command palette") },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, singleLine = true, placeholder = { Text("Type a command…") }, modifier = Modifier.fillMaxWidth().focusRequester(focus))
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(shown, key = { it.title }) { c ->
                        Column(Modifier.fillMaxWidth().clickable { onDismiss(); c.action() }.padding(vertical = 9.dp, horizontal = 4.dp)) {
                            Text(c.title, fontWeight = FontWeight.Medium)
                            if (c.hint.isNotEmpty()) Text(c.hint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun SettingsDialog(settings: EditorSettings, onChange: ((EditorSettings) -> EditorSettings) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Editor settings") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Color theme", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                val themes = listOf("auto" to "Automatic (follows system)") + EditorThemes.all.map { it.id to it.name }
                themes.forEach { (id, name) ->
                    Row(Modifier.fillMaxWidth().clickable { onChange { it.copy(theme = id) } }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(settings.theme == id, { onChange { it.copy(theme = id) } })
                        Text(name, Modifier.weight(1f))
                        EditorThemes.all.firstOrNull { it.id == id }?.let { p ->
                            Row(Modifier.background(p.bg, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 3.dp)) {
                                Text("fun ", color = p.keyword, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                                Text("f", color = p.function, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                                Text("(\"s\")", color = p.string, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                            }
                        }
                    }
                }
                HorizontalDivider()
                Text("Font size: ${settings.fontSize}", style = MaterialTheme.typography.labelLarge)
                Slider(settings.fontSize.toFloat(), { v -> onChange { it.copy(fontSize = v.toInt()) } }, valueRange = 8f..28f, steps = 19)
                Text("Tab size", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(2, 4, 8).forEach { n -> FilterChip(settings.tabSize == n, { onChange { it.copy(tabSize = n) } }, label = { Text("$n") }) }
                }
                HorizontalDivider()
                SwitchRow("Word wrap", settings.wrap) { v -> onChange { it.copy(wrap = v) } }
                SwitchRow("Line numbers", settings.lineNumbers) { v -> onChange { it.copy(lineNumbers = v) } }
                SwitchRow("Auto-close brackets & quotes", settings.autoPair) { v -> onChange { it.copy(autoPair = v) } }
                SwitchRow("Symbol bar above the keyboard", settings.symbolBar) { v -> onChange { it.copy(symbolBar = v) } }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}

@Composable
private fun SwitchRow(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, Modifier.weight(1f))
        Switch(value, onChange)
    }
}

package com.gituploader.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import com.gituploader.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gituploader.app.ui.AppUiState
import com.gituploader.app.ui.ChangeSelection
import com.gituploader.app.util.formatFileSize
import com.gituploader.app.ui.MainViewModel
import com.gituploader.app.ui.components.DiffView
import com.gituploader.app.ui.components.EmptyState
import com.gituploader.app.ui.components.SmallBadge
import com.gituploader.app.ui.components.StatusColors
import com.gituploader.app.ui.editor.FileIcon
import com.gituploader.app.ui.editor.TabDoc
import com.gituploader.app.util.DiffUtil
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private class PendingCommit(val sel: ChangeSelection, val message: String, val branch: String?, val openPr: Boolean)

/** VS Code style "Source Control": every edited/new/moved/deleted file, review, commit them together. */
@Composable
fun ChangesTab(state: AppUiState, vm: MainViewModel) {
    val ws = vm.workspace
    val pend = ws.pending
    val dirty = ws.docs.filter { it.dirty }
    val deletes = pend.deletes.entries.sortedBy { it.key }.map { it.key to it.value }
    val moves = pend.moves.entries.sortedBy { it.key }.map { it.key to it.value }
    val adds = pend.adds.entries.sortedBy { it.key }.map { it.key to it.value.size }
    var message by remember { mutableStateOf("") }
    var unchecked by remember { mutableStateOf(setOf<String>()) }
    var expanded by remember { mutableStateOf(setOf<String>()) }
    var newBranch by remember { mutableStateOf(false) }
    var branchName by remember { mutableStateOf("update-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())) }
    var openPr by remember { mutableStateOf(true) }
    var pending by remember { mutableStateOf<PendingCommit?>(null) }
    var discardAll by remember { mutableStateOf(false) }
    // keys: doc paths, "d:path", "m:newPath", "a:path"
    val selection = ChangeSelection(
        docs = dirty.map { it.path }.filter { it !in unchecked }.toSet(),
        deletes = deletes.map { it.first }.filter { "d:$it" !in unchecked }.toSet(),
        moves = moves.map { it.first }.filter { "m:$it" !in unchecked }.toSet(),
        adds = adds.map { it.first }.filter { "a:$it" !in unchecked }.toSet()
    )
    val selectedCount = selection.docs.size + selection.deletes.size + selection.moves.size + selection.adds.size
    val totalCount = dirty.size + deletes.size + moves.size + adds.size
    val busy = state.changes.committing
    val existingPaths = remember(state.explorer.entries) { state.explorer.entries.filter { !it.isDir }.map { it.path }.toHashSet() }

    if (totalCount == 0 && !busy) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            EmptyState("No changes.\nEdit, create, upload, move or delete files — they are all collected here, then committed together in ONE commit.")
            if (state.stashCount > 0) OutlinedButton(onClick = { vm.popStash() }) { Text("Pop stash (${state.stashCount})") }
        }
    } else {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Commit to ${if (newBranch) "new branch" else state.selectedBranch}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        if (message.isBlank()) TextButton(onClick = { message = vm.suggestCommitMessage() }) { Text("✨ Suggest a message") }
                        OutlinedTextField(
                            message, { message = it }, label = { Text("Commit message") }, minLines = 2, maxLines = 5,
                            modifier = Modifier.fillMaxWidth(), enabled = !busy
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(newBranch, { newBranch = it }, enabled = !busy)
                            Spacer(Modifier.width(8.dp))
                            Text("Create a new branch for this commit", style = MaterialTheme.typography.bodyMedium)
                        }
                        if (newBranch) {
                            OutlinedTextField(branchName, { branchName = it.replace(' ', '-') }, label = { Text("New branch name") }, singleLine = true, modifier = Modifier.fillMaxWidth(), enabled = !busy)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(openPr, { openPr = it })
                                Text("Then open a pull request into ${state.selectedBranch}", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        if (busy) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(state.changes.progress ?: "Working…", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                                TextButton(onClick = { vm.cancelCommit() }) { Text("Cancel", color = MaterialTheme.colorScheme.error) }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    val p = PendingCommit(selection, message, if (newBranch) branchName else null, openPr)
                                    pending = p
                                    vm.commitChanges(p.sel, p.message, p.branch, openPr = p.openPr)
                                },
                                enabled = !busy && selectedCount > 0 && message.isNotBlank() && (!newBranch || branchName.isNotBlank()),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Check, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Commit $selectedCount change(s)")
                            }
                            TextButton(onClick = { discardAll = true }, enabled = !busy) { Text("Discard all", color = MaterialTheme.colorScheme.error) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { vm.stashChanges() }, enabled = !busy) { Text("Stash all") }
                            if (adds.isNotEmpty()) OutlinedButton(onClick = { vm.dropUnchangedAdds() }, enabled = !busy) { Text("Remove unchanged") }
                            if (state.stashCount > 0) OutlinedButton(onClick = { vm.popStash() }, enabled = !busy) { Text("Pop stash (${state.stashCount})") }
                        }
                    }
                }
            }
            if (deletes.isNotEmpty() || moves.isNotEmpty() || adds.isNotEmpty()) item {
                Text("File operations (${deletes.size + moves.size + adds.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
            items(moves, key = { "m:" + it.first }) { (to, m) ->
                OpRow("R", StatusColors.warning, "m:$to" !in unchecked, { c -> unchecked = if (c) unchecked - "m:$to" else unchecked + "m:$to" },
                    title = to.substringAfterLast('/'), subtitle = "${m.from}  →  $to", onUndo = { vm.unstageMove(to) })
            }
            items(deletes, key = { "d:" + it.first }) { (p, _) ->
                OpRow("D", StatusColors.failure, "d:$p" !in unchecked, { c -> unchecked = if (c) unchecked - "d:$p" else unchecked + "d:$p" },
                    title = p.substringAfterLast('/'), subtitle = "$p — deleted", onUndo = { vm.unstageDelete(p) })
            }
            items(adds, key = { "a:" + it.first }) { (p, size) ->
                val exists = p in existingPaths
                OpRow(if (exists) "M" else "A", if (exists) StatusColors.warning else StatusColors.success, "a:$p" !in unchecked, { c -> unchecked = if (c) unchecked - "a:$p" else unchecked + "a:$p" },
                    title = p.substringAfterLast('/'), subtitle = "$p — ${formatFileSize(size.toLong())}", onUndo = { vm.unstageAdd(p) })
            }
            if (dirty.isNotEmpty()) item {
                Text("Edited files (${dirty.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
            items(dirty, key = { it.path }) { doc ->
                ChangeRow(
                    doc = doc,
                    checked = doc.path !in unchecked,
                    expanded = doc.path in expanded,
                    onChecked = { c -> unchecked = if (c) unchecked - doc.path else unchecked + doc.path },
                    onToggle = { expanded = if (doc.path in expanded) expanded - doc.path else expanded + doc.path },
                    onOpen = { vm.openDoc(doc.path) },
                    onDiscard = { vm.discardDoc(doc) }
                )
            }
        }
    }

    state.changes.conflicts?.let { conflicts ->
        AlertDialog(
            onDismissRequest = { vm.dismissConflicts() },
            title = { Text("Changed on GitHub") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("These files were modified (or already exist) on '${state.selectedBranch}' since you opened them. Committing now would overwrite the newer version:")
                    conflicts.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium) }
                    Text("Tip: commit to a new branch and open a pull request instead, or reload the file from GitHub and re-apply your edit.", style = MaterialTheme.typography.labelSmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pending?.let { vm.commitChanges(it.sel, it.message, it.branch, overwrite = true, openPr = it.openPr) } ?: vm.dismissConflicts()
                }) { Text("Overwrite", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { vm.dismissConflicts() }) { Text("Cancel") } }
        )
    }
    state.changes.secrets?.let { found ->
        AlertDialog(
            onDismissRequest = { vm.dismissConflicts() },
            title = { Text("Possible secrets found") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("These files look like they contain credentials. Anything pushed to GitHub should be treated as leaked:")
                    found.take(12).forEach { Text("• ${it.path}:${it.line} — ${it.kind} (${it.preview})", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium) }
                    if (found.size > 12) Text("…and ${found.size - 12} more", style = MaterialTheme.typography.labelSmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pending?.let { vm.commitChanges(it.sel, it.message, it.branch, openPr = it.openPr, ignoreSecrets = true) } ?: vm.dismissConflicts()
                }) { Text("Commit anyway", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { vm.dismissConflicts() }) { Text("Review files") } }
        )
    }
    state.changes.preflight?.let { warns ->
        AlertDialog(
            onDismissRequest = { vm.dismissConflicts() },
            title = { Text("Project check") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("This commit may break the build:")
                    warns.take(10).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium) }
                    if (warns.size > 10) Text("…and ${warns.size - 10} more", style = MaterialTheme.typography.labelSmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pending?.let { vm.commitChanges(it.sel, it.message, it.branch, openPr = it.openPr, ignoreSecrets = true, ignorePreflight = true) } ?: vm.dismissConflicts()
                }) { Text("Commit anyway", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                Row {
                    if (warns.any { it.contains("is not listed") }) TextButton(onClick = { vm.dismissConflicts(); vm.fixSettingsIncludes() }) { Text("Fix settings.gradle") }
                    TextButton(onClick = { vm.dismissConflicts() }) { Text("Review files") }
                }
            }
        )
    }
    if (discardAll) {
        AlertDialog(
            onDismissRequest = { discardAll = false },
            title = { Text("Discard all changes?") },
            text = { Text("$totalCount change(s) will be reverted: edits go back to the committed version, new files are removed, moves and deletions are undone.") },
            confirmButton = { TextButton(onClick = { discardAll = false; vm.unstageAll(); dirty.toList().forEach { vm.discardDoc(it) } }) { Text("Discard", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { discardAll = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun OpRow(letter: String, color: androidx.compose.ui.graphics.Color, checked: Boolean, onChecked: (Boolean) -> Unit, title: String, subtitle: String, onUndo: () -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.fillMaxWidth().padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked, onChecked)
            FileIcon(title)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            SmallBadge(letter, color)
            TextButton(onClick = onUndo) { Text("Undo") }
        }
    }
}

@Composable
private fun ChangeRow(
    doc: TabDoc, checked: Boolean, expanded: Boolean,
    onChecked: (Boolean) -> Unit, onToggle: () -> Unit, onOpen: () -> Unit, onDiscard: () -> Unit
) {
    val diff = remember(doc.original, doc.text, expanded) { if (expanded || doc.text.length < 100_000) DiffUtil.diff(doc.original, doc.text) else null }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column {
            Row(Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked, onChecked)
                FileIcon(doc.name)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(doc.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (doc.path.contains('/')) Text(doc.path.substringBeforeLast('/'), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                SmallBadge(if (doc.isNew) "A" else "M", if (doc.isNew) StatusColors.success else StatusColors.warning)
                diff?.let {
                    Spacer(Modifier.width(6.dp))
                    Text("+${it.added}", color = StatusColors.success, style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.width(4.dp))
                    Text("−${it.removed}", color = StatusColors.failure, style = MaterialTheme.typography.labelMedium)
                }
                Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
            }
            if (expanded && diff != null) {
                DiffView(diff.lines.take(300), maxHeight = 320)
                Row {
                    TextButton(onClick = onOpen) { Text("Open") }
                    TextButton(onClick = onDiscard) { Text(if (doc.isNew) "Delete" else "Discard", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }
}

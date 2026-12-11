package com.gituploader.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import com.gituploader.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gituploader.app.ui.BlameState
import com.gituploader.app.ui.ConflictFileState
import com.gituploader.app.ui.ConflictState
import com.gituploader.app.ui.MainViewModel
import com.gituploader.app.ui.PrDetailState
import com.gituploader.app.ui.components.DiffLineRow
import com.gituploader.app.ui.components.EmptyState
import com.gituploader.app.ui.components.MarkdownView
import com.gituploader.app.ui.components.SmallBadge
import com.gituploader.app.ui.components.StatusColors
import com.gituploader.app.util.DiffType
import com.gituploader.app.util.Merge3
import com.gituploader.app.util.TimeUtil

/** Changed files of a pull request. Tap any diff line to comment on it; comments can be batched into one review. */
@Composable
fun ReviewFilesSection(detail: PrDetailState, vm: MainViewModel) {
    var expanded by remember { mutableStateOf(setOf<String>()) }
    var target by remember { mutableStateOf<Triple<String, Int, String>?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        detail.files.forEach { f ->
            val open = f.filename in expanded
            Card(Modifier.fillMaxWidth().clickable { expanded = if (open) expanded - f.filename else expanded + f.filename }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(f.filename, Modifier.weight(1f), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    val n = detail.reviewComments.count { it.path == f.filename } + detail.pendingComments.count { it.path == f.filename }
                    if (n > 0) { SmallBadge("💬 $n"); Spacer(Modifier.width(6.dp)) }
                    Text("+${f.additions}", color = StatusColors.success, fontSize = 12.sp)
                    Spacer(Modifier.width(4.dp))
                    Text("−${f.deletions}", color = StatusColors.failure, fontSize = 12.sp)
                }
            }
            if (open) {
                val lines = f.patch?.let { parsePatch(it) }
                if (lines == null) Text("Diff not available.", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodySmall)
                else {
                    Text("Tap a line to comment on it", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    lines.take(600).forEach { l ->
                        val side = if (l.type == DiffType.DEL) "LEFT" else "RIGHT"
                        val no = if (l.type == DiffType.DEL) l.oldNo else l.newNo
                        Row(
                            Modifier.fillMaxWidth().clickable(enabled = no != null && l.type != DiffType.HUNK) { target = Triple(f.filename, no!!, side) },
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(no?.toString() ?: "", Modifier.width(34.dp), fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Box(Modifier.weight(1f)) { DiffLineRow(l) }
                        }
                        if (no != null) {
                            detail.reviewComments.filter { it.path == f.filename && (it.line ?: it.originalLine) == no && (it.side ?: "RIGHT") == side }.forEach { rc ->
                                InlineCommentCard(rc.user?.login ?: "?", TimeUtil.relative(rc.createdAt), rc.body, pending = false, onRemove = null)
                            }
                            detail.pendingComments.forEachIndexed { i, pc ->
                                if (pc.path == f.filename && pc.line == no && pc.side == side) InlineCommentCard("you", "pending", pc.body, pending = true) { vm.removePendingReviewComment(i) }
                            }
                        }
                    }
                    if (lines.size > 600) Text("… ${lines.size - 600} more lines — open on GitHub for the full diff", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
    target?.let { (path, line, side) ->
        var text by remember(path, line) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { target = null },
            title = { Text("Comment on line $line") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("$path • ${if (side == "LEFT") "old file" else "new file"}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    OutlinedTextField(text, { text = it }, label = { Text("Comment (Markdown)") }, minLines = 3, maxLines = 8, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Row {
                    TextButton(onClick = { vm.addPendingReviewComment(path, line, side, text); target = null }, enabled = text.isNotBlank()) { Text("Add to review") }
                    Button(onClick = { vm.postReviewCommentNow(detail.number, path, line, side, text); target = null }, enabled = text.isNotBlank()) { Text("Comment now") }
                }
            },
            dismissButton = { TextButton(onClick = { target = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun InlineCommentCard(user: String, time: String, body: String, pending: Boolean, onRemove: (() -> Unit)?) {
    Card(
        Modifier.fillMaxWidth().padding(start = 34.dp, top = 2.dp, bottom = 2.dp),
        colors = CardDefaults.cardColors(containerColor = if (pending) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(user, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                Spacer(Modifier.width(6.dp))
                Text(time, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                onRemove?.let { TextButton(onClick = it) { Text("Remove") } }
            }
            MarkdownView(body)
        }
    }
}

@Composable
fun SubmitReviewDialog(pendingCount: Int, onDismiss: () -> Unit, onSubmit: (event: String, body: String) -> Unit) {
    var event by remember { mutableStateOf("COMMENT") }
    var body by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Submit review") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("$pendingCount line comment(s) will be sent with this review.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(body, { body = it }, label = { Text("Summary (optional)") }, minLines = 3, maxLines = 8, modifier = Modifier.fillMaxWidth())
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("COMMENT" to "Comment", "APPROVE" to "Approve", "REQUEST_CHANGES" to "Request changes").forEach { (k, l) ->
                        FilterChip(event == k, { event = k }, label = { Text(l) })
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { onSubmit(event, body) }, enabled = event != "COMMENT" || body.isNotBlank() || pendingCount > 0) { Text("Submit") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

// ------------------------------------------------------------------------------------------
// Merge conflicts
// ------------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConflictResolverScreen(state: ConflictState, vm: MainViewModel) {
    BackHandler { vm.closeConflicts() }
    val remaining = state.files.count { !it.resolved }
    Scaffold(topBar = {
        TopAppBar(
            navigationIcon = { IconButton(onClick = { vm.closeConflicts() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            title = { Text("Resolve conflicts", fontWeight = FontWeight.Bold) }
        )
    }, bottomBar = {
        if (!state.loading) Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (remaining == 0) "All conflicts resolved" else "$remaining file(s) left", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            Button(onClick = { vm.finishConflictResolution() }, enabled = remaining == 0 && !state.finishing) { Text("Complete merge") }
        }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (state.loading || state.finishing) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.progress?.let { Text(it, Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium) }
            if (!state.loading) LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Merging '${state.baseBranch}' into '${state.headBranch}'", fontWeight = FontWeight.Bold)
                            Text("A merge commit with both parents is created on '${state.headBranch}'. ${state.autoMerged} file(s) merged automatically; the files below need your decision.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                itemsIndexed(state.files, key = { _, f -> f.path }) { fi, f -> ConflictFileCard(fi, f, state, vm) }
            }
        }
    }
}

@Composable
private fun ConflictFileCard(fi: Int, f: ConflictFileState, state: ConflictState, vm: MainViewModel) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(f.path, Modifier.weight(1f), fontFamily = FontFamily.Monospace, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                SmallBadge(if (f.resolved) "resolved" else "conflict", if (f.resolved) StatusColors.success else StatusColors.failure)
            }
            if (f.binary) {
                Text(
                    "This file cannot be merged line by line (binary, or deleted on one side). Pick the version to keep.",
                    style = MaterialTheme.typography.bodySmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(f.whole == Merge3.Choice.OURS, { vm.resolveWholeFile(fi, Merge3.Choice.OURS) }, label = { Text(if (f.headMissing) "Keep deleted (${state.headBranch})" else "Keep ${state.headBranch}") })
                    FilterChip(f.whole == Merge3.Choice.THEIRS, { vm.resolveWholeFile(fi, Merge3.Choice.THEIRS) }, label = { Text(if (f.baseMissing) "Delete (${state.baseBranch})" else "Take ${state.baseBranch}") })
                }
            } else {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.resolveAllChunks(fi, Merge3.Choice.OURS) }) { Text("All ${state.headBranch}") }
                    OutlinedButton(onClick = { vm.resolveAllChunks(fi, Merge3.Choice.THEIRS) }) { Text("All ${state.baseBranch}") }
                }
                f.chunks.forEachIndexed { ci, chunk ->
                    if (chunk is Merge3.Chunk.Conflict) {
                        val choice = f.choices[ci]
                        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)).padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Conflict ${f.chunks.take(ci).count { it is Merge3.Chunk.Conflict } + 1}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            SideBlock("${state.headBranch} (your branch)", chunk.ours, StatusColors.success, choice == Merge3.Choice.OURS || choice == Merge3.Choice.BOTH)
                            SideBlock("${state.baseBranch} (base)", chunk.theirs, StatusColors.warning, choice == Merge3.Choice.THEIRS || choice == Merge3.Choice.BOTH)
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(choice == Merge3.Choice.OURS, { vm.resolveChunk(fi, ci, Merge3.Choice.OURS) }, label = { Text("Keep yours") })
                                FilterChip(choice == Merge3.Choice.THEIRS, { vm.resolveChunk(fi, ci, Merge3.Choice.THEIRS) }, label = { Text("Take base") })
                                FilterChip(choice == Merge3.Choice.BOTH, { vm.resolveChunk(fi, ci, Merge3.Choice.BOTH) }, label = { Text("Keep both") })
                                FilterChip(choice == Merge3.Choice.BASE, { vm.resolveChunk(fi, ci, Merge3.Choice.BASE) }, label = { Text("Original") })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SideBlock(title: String, lines: List<String>, color: Color, selected: Boolean) {
    Column(Modifier.fillMaxWidth().background(color.copy(alpha = if (selected) 0.30f else 0.12f), RoundedCornerShape(6.dp)).padding(6.dp)) {
        Text(title, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = color)
        Text(if (lines.isEmpty()) "(nothing — lines removed)" else lines.joinToString("\n"), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
    }
}

// ------------------------------------------------------------------------------------------
// Blame
// ------------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlameScreen(state: BlameState, vm: MainViewModel) {
    BackHandler { vm.closeBlame() }
    Scaffold(topBar = {
        TopAppBar(
            navigationIcon = { IconButton(onClick = { vm.closeBlame() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            title = { Column { Text("Blame", fontWeight = FontWeight.Bold); Text(state.path, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (state.loading) { LinearProgressIndicator(Modifier.fillMaxWidth()); return@Column }
            if (state.ranges.isEmpty()) { EmptyState("No blame information (empty or untracked file)."); return@Column }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                itemsIndexed(state.ranges, key = { i, _ -> i }) { _, r ->
                    Column(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).clickable { vm.openCommit(r.commit.sha) }.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SmallBadge(r.commit.sha.take(7))
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(r.commit.message.ifBlank { "(no message)" }, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(listOfNotNull(r.commit.author, TimeUtil.relative(r.commit.date).ifEmpty { null }).joinToString(" • "), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        for (ln in r.start..r.end) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
                                Text("$ln", Modifier.width(38.dp), fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(state.lines.getOrNull(ln - 1).orEmpty(), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

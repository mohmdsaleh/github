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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.CallMerge
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gituploader.app.data.CommitFile
import com.gituploader.app.data.GitHubBranch
import com.gituploader.app.data.IssueComment
import com.gituploader.app.data.IssueItem
import com.gituploader.app.data.LabelRef
import com.gituploader.app.data.PullSummary
import com.gituploader.app.data.RepoDetail
import com.gituploader.app.ui.AppUiState
import com.gituploader.app.ui.CompareState
import com.gituploader.app.ui.IssueDetailState
import com.gituploader.app.ui.MainViewModel
import com.gituploader.app.ui.PrDetailState
import com.gituploader.app.ui.PrDraft
import com.gituploader.app.ui.components.DiffLineRow
import com.gituploader.app.ui.components.EmptyState
import com.gituploader.app.ui.components.InitialAvatar
import com.gituploader.app.ui.components.MarkdownView
import com.gituploader.app.ui.components.SectionTitle
import com.gituploader.app.ui.components.SmallBadge
import com.gituploader.app.ui.components.StatusColors
import com.gituploader.app.ui.components.openUrl
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import com.gituploader.app.util.TimeUtil
import com.gituploader.app.util.formatFileSize

private val Purple = Color(0xFF8250DF)

private val subTabs = listOf("Commits", "Pull requests", "Issues", "Branches", "Releases", "About", "Manage", "Insights")

@Composable
fun GitHubTab(state: AppUiState, vm: MainViewModel) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            subTabs.forEachIndexed { i, label ->
                FilterChip(selected = state.githubSub == i, onClick = { vm.setGithubSub(i) }, label = { Text(label) })
            }
        }
        when (state.githubSub) {
            0 -> CommitsTabContent(state, vm)
            1 -> PullsList(state, vm)
            2 -> IssuesList(state, vm)
            3 -> BranchesList(state, vm)
            4 -> ReleasesList(state, vm)
            5 -> AboutPanel(state, vm)
            6 -> ManagePanel(state, vm)
            else -> InsightsPanel(state, vm)
        }
    }
}

// ------------------------------------------------------------------------------------------
// Shared bits
// ------------------------------------------------------------------------------------------

@Composable
private fun LabelChips(labels: List<LabelRef>) {
    if (labels.isEmpty()) return
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        labels.forEach { l ->
            val c = runCatching { Color(0xFF000000 or l.color.toLong(16)) }.getOrDefault(Color.Gray)
            SmallBadge(l.name, c)
        }
    }
}

@Composable
private fun CommentCard(user: String, time: String?, association: String?, body: String, tag: String? = null) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                InitialAvatar(user, 26)
                Spacer(Modifier.width(8.dp))
                Text(user.ifBlank { "ghost" }, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(6.dp))
                Text(TimeUtil.relative(time), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                tag?.let { SmallBadge(it) }
                if (association != null && association != "NONE") { Spacer(Modifier.width(4.dp)); SmallBadge(association.lowercase(), StatusColors.neutral) }
            }
            if (body.isNotBlank()) MarkdownView(body) else Text("(no description)", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun CommentBox(busy: Boolean, onSend: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(text, { text = it }, label = { Text("Write a comment (Markdown)") }, minLines = 3, maxLines = 8, modifier = Modifier.fillMaxWidth())
        Button(onClick = { onSend(text); text = "" }, enabled = text.isNotBlank() && !busy) { Text("Comment") }
    }
}

@Composable
fun ChangedFilesSection(files: List<CommitFile>) {
    var expanded by remember { mutableStateOf(setOf<String>()) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        files.forEach { f ->
            val open = f.filename in expanded
            Card(Modifier.fillMaxWidth().clickable { expanded = if (open) expanded - f.filename else expanded + f.filename }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(f.filename, Modifier.weight(1f), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    SmallBadge(f.status, when (f.status) { "added" -> StatusColors.success; "removed" -> StatusColors.failure; else -> StatusColors.warning })
                    Spacer(Modifier.width(6.dp))
                    Text("+${f.additions}", color = StatusColors.success, fontSize = 12.sp)
                    Spacer(Modifier.width(4.dp))
                    Text("−${f.deletions}", color = StatusColors.failure, fontSize = 12.sp)
                }
            }
            if (open) {
                val lines = f.patch?.let { parsePatch(it) }
                if (lines == null) Text("Diff not available.", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodySmall)
                else {
                    lines.take(500).forEach { DiffLineRow(it) }
                    if (lines.size > 500) Text("… ${lines.size - 500} more lines — open on GitHub for the full diff", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------
// Pull requests
// ------------------------------------------------------------------------------------------

@Composable
private fun PullIcon(p: PullSummary) {
    val (color, glyph) = when {
        p.isMerged -> Purple to "⑂"
        p.state == "closed" -> StatusColors.failure to "✕"
        p.draft -> StatusColors.neutral to "◌"
        else -> StatusColors.success to "↗"
    }
    Box(Modifier.size(30.dp).background(color.copy(alpha = 0.18f), RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
        Text(glyph, color = color, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun PullsList(state: AppUiState, vm: MainViewModel) {
    val p = state.pulls
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("open" to "Open", "closed" to "Closed", "all" to "All").forEach { (k, l) ->
                FilterChip(p.filter == k, { vm.setPullFilter(k) }, label = { Text(l) })
            }
            Spacer(Modifier.weight(1f))
            Button(onClick = { vm.startPullRequest() }) { Icon(Icons.Default.Add, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("New") }
        }
        if (p.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (p.items.isEmpty() && !p.loading) EmptyState(if (p.loaded) "No ${if (p.filter == "all") "" else p.filter + " "}pull requests." else "Loading…")
        else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(p.items, key = { it.number }) { pr ->
                Card(Modifier.fillMaxWidth().clickable { vm.openPull(pr.number) }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                        PullIcon(pr)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(pr.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("#${pr.number} by ${pr.user?.login ?: "?"} • ${pr.head.ref} → ${pr.base.ref} • ${TimeUtil.relative(pr.updatedAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            LabelChips(pr.labels)
                        }
                        if (pr.draft) SmallBadge("draft", StatusColors.neutral)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PullDetailScreen(detail: PrDetailState, vm: MainViewModel) {
    val context = LocalContext.current
    BackHandler { vm.closePull() }
    val pr = detail.pull
    var section by remember { mutableStateOf(0) }
    var method by remember { mutableStateOf("squash") }
    var confirmMerge by remember { mutableStateOf(false) }
    var showReview by remember { mutableStateOf(false) }
    Scaffold(topBar = {
        TopAppBar(
            navigationIcon = { IconButton(onClick = { vm.closePull() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            title = { Text("Pull request #${detail.number}", fontWeight = FontWeight.Bold) },
            actions = {
                IconButton(onClick = { vm.openPull(detail.number) }) { Icon(Icons.Default.Refresh, "Refresh") }
                pr?.htmlUrl?.let { u -> IconButton(onClick = { openUrl(context, u) }) { Icon(Icons.AutoMirrored.Filled.OpenInNew, "Open on GitHub") } }
            }
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (detail.loading || detail.busy != null) LinearProgressIndicator(Modifier.fillMaxWidth())
            detail.busy?.let { Text(it, Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.labelMedium) }
            if (pr == null) { if (!detail.loading) EmptyState("Could not load this pull request."); return@Column }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                val (label, color) = when { pr.isMerged -> "Merged" to Purple; pr.state == "closed" -> "Closed" to StatusColors.failure; pr.draft -> "Draft" to StatusColors.neutral; else -> "Open" to StatusColors.success }
                                SmallBadge(label, color)
                                Text("${pr.user?.login ?: "?"} • ${TimeUtil.relative(pr.createdAt)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(pr.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                SmallBadge(pr.head.ref); Text("→"); SmallBadge(pr.base.ref, StatusColors.neutral)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("${pr.commits} commits", style = MaterialTheme.typography.labelMedium)
                                Text("${pr.changedFiles} files", style = MaterialTheme.typography.labelMedium)
                                Text("+${pr.additions}", color = StatusColors.success, style = MaterialTheme.typography.labelMedium)
                                Text("−${pr.deletions}", color = StatusColors.failure, style = MaterialTheme.typography.labelMedium)
                            }
                            LabelChips(pr.labels)
                        }
                    }
                }
                if (pr.state == "open" && !pr.isMerged) item {
                    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            val note = when {
                                pr.draft -> "This pull request is a draft."
                                pr.mergeable == false -> "This branch has conflicts that must be resolved on GitHub before merging."
                                pr.mergeableState == "blocked" -> "Merging is blocked (required reviews or checks)."
                                pr.mergeableState == "behind" -> "The branch is behind the base branch."
                                pr.mergeableState == "unstable" -> "Some checks are failing or pending."
                                pr.mergeable == true -> "No conflicts with the base branch. Ready to merge."
                                else -> "Checking mergeability…"
                            }
                            Text(note, style = MaterialTheme.typography.bodySmall, color = if (pr.mergeable == false) StatusColors.failure else MaterialTheme.colorScheme.onSurface)
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("merge" to "Merge commit", "squash" to "Squash & merge", "rebase" to "Rebase & merge").forEach { (k, l) ->
                                    FilterChip(method == k, { method = k }, label = { Text(l) })
                                }
                            }
                            if (pr.mergeable == false) Button(onClick = { vm.startConflictResolution() }) { Text("Resolve conflicts here") }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { confirmMerge = true }, enabled = !pr.draft && pr.mergeable != false && detail.busy == null, colors = ButtonDefaults.buttonColors(containerColor = StatusColors.success)) {
                                    Icon(Icons.AutoMirrored.Filled.CallMerge, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Merge")
                                }
                                OutlinedButton(onClick = { vm.setPullOpen(pr.number, false) }, enabled = detail.busy == null) { Text("Close") }
                            }
                        }
                    }
                } else if (pr.state == "closed" && !pr.isMerged) item {
                    OutlinedButton(onClick = { vm.setPullOpen(pr.number, true) }, enabled = detail.busy == null) { Text("Reopen pull request") }
                }
                if (pr.state == "open") item {
                    OutlinedButton(onClick = { showReview = true }) { Text("Review" + if (detail.pendingComments.isNotEmpty()) " (${detail.pendingComments.size} pending)" else "") }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(section == 0, { section = 0 }, label = { Text("Conversation") })
                        FilterChip(section == 1, { section = 1 }, label = { Text("Files (${detail.files.size})") })
                        FilterChip(section == 2, { section = 2 }, label = { Text("Commits (${detail.commits.size})") })
                    }
                }
                when (section) {
                    0 -> {
                        item { CommentCard(pr.user?.login ?: "?", pr.createdAt, null, pr.body.orEmpty(), tag = "author") }
                        val timeline = (detail.comments.map { Triple(it.createdAt.orEmpty(), it.user?.login ?: "?", it) } ).sortedBy { it.first }
                        val reviews = detail.reviews.filter { !it.body.isNullOrBlank() || it.state == "APPROVED" || it.state == "CHANGES_REQUESTED" }
                        items(reviews, key = { "rv${it.id}" }) { r ->
                            CommentCard(r.user?.login ?: "?", r.submittedAt, null, r.body.orEmpty(), tag = r.state.lowercase().replace('_', ' '))
                        }
                        items(detail.reviewComments.filter { it.inReplyTo == null }, key = { "rc${it.id}" }) { rc ->
                            CommentCard(rc.user?.login ?: "?", rc.createdAt, null, rc.body, tag = "${rc.path.substringAfterLast('/')}:${rc.line ?: rc.originalLine ?: 0}")
                        }
                        items(timeline, key = { "c${it.third.id}" }) { (_, user, c) -> CommentCard(user, c.createdAt, c.authorAssociation, c.body) }
                        item { CommentBox(detail.busy != null) { vm.commentOnPull(pr.number, it) } }
                    }
                    1 -> item { ReviewFilesSection(detail, vm) }
                    else -> items(detail.commits, key = { it.sha }) { c -> CommitCard(c, onClick = { vm.openCommit(c.sha, c) }) }
                }
            }
        }
    }
    if (showReview && pr != null) {
        SubmitReviewDialog(detail.pendingComments.size, onDismiss = { showReview = false }) { ev, body -> showReview = false; vm.submitReview(pr.number, ev, body) }
    }
    if (confirmMerge && pr != null) {
        var title by remember { mutableStateOf(if (method == "merge") "Merge pull request #${pr.number} from ${pr.head.label}" else "${pr.title} (#${pr.number})") }
        AlertDialog(
            onDismissRequest = { confirmMerge = false },
            title = { Text("Merge #${pr.number}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${pr.head.ref} → ${pr.base.ref} using \"$method\".")
                    if (method != "rebase") OutlinedTextField(title, { title = it }, label = { Text("Commit title") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { Button(onClick = { confirmMerge = false; vm.mergePull(pr.number, method, title.takeIf { method != "rebase" }) }) { Text("Confirm merge") } },
            dismissButton = { TextButton(onClick = { confirmMerge = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun CreatePullRequestDialog(
    draft: PrDraft,
    branches: List<String>,
    onDismiss: () -> Unit,
    onCreate: (head: String, base: String, title: String, body: String, draft: Boolean) -> Unit
) {
    var head by remember { mutableStateOf(draft.head) }
    var base by remember { mutableStateOf(draft.base) }
    var title by remember { mutableStateOf(draft.title.ifBlank { head }) }
    var body by remember { mutableStateOf(draft.body) }
    var isDraft by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Open a pull request") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BranchPicker("Compare (head)", head, branches) { head = it }
                BranchPicker("Into (base)", base, branches) { base = it }
                OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(body, { body = it }, label = { Text("Description (Markdown)") }, minLines = 3, maxLines = 8, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) { Switch(isDraft, { isDraft = it }); Spacer(Modifier.width(8.dp)); Text("Create as draft") }
                if (head == base) Text("Head and base must be different branches.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
            }
        },
        confirmButton = { Button(onClick = { onCreate(head, base, title, body, isDraft) }, enabled = title.isNotBlank() && head != base) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun BranchPicker(label: String, value: String, branches: List<String>, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box {
            OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text(value, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                (if (value in branches) branches else listOf(value) + branches).forEach { b ->
                    androidx.compose.material3.DropdownMenuItem(text = { Text(b) }, onClick = { open = false; onPick(b) })
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------
// Issues
// ------------------------------------------------------------------------------------------

@Composable
private fun IssuesList(state: AppUiState, vm: MainViewModel) {
    val s = state.issues
    var showNew by remember { mutableStateOf(false) }
    val shown = remember(s.items, s.query) { if (s.query.isBlank()) s.items else s.items.filter { it.title.contains(s.query, true) || it.number.toString() == s.query.trim('#') } }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("open" to "Open", "closed" to "Closed", "all" to "All").forEach { (k, l) -> FilterChip(s.filter == k, { vm.setIssueFilter(k) }, label = { Text(l) }) }
            Spacer(Modifier.weight(1f))
            Button(onClick = { showNew = true }) { Icon(Icons.Default.Add, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("New") }
        }
        OutlinedTextField(
            s.query, { vm.setIssueQuery(it) }, placeholder = { Text("Filter issues…") }, singleLine = true,
            leadingIcon = { Icon(Icons.Default.Search, null) }, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
        )
        if (s.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (shown.isEmpty() && !s.loading) EmptyState(if (s.loaded) "No issues." else "Loading…")
        else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, key = { it.number }) { i ->
                Card(Modifier.fillMaxWidth().clickable { vm.openIssue(i.number) }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                        Box(Modifier.size(30.dp).background((if (i.state == "open") StatusColors.success else Purple).copy(alpha = 0.18f), RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
                            Text(if (i.state == "open") "◎" else "✓", color = if (i.state == "open") StatusColors.success else Purple, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(i.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("#${i.number} by ${i.user?.login ?: "?"} • ${TimeUtil.relative(i.updatedAt)}" + if (i.comments > 0) " • 💬 ${i.comments}" else "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            LabelChips(i.labels)
                        }
                    }
                }
            }
        }
    }
    if (showNew) {
        var title by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        var labels by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNew = false },
            title = { Text("New issue") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(body, { body = it }, label = { Text("Description (Markdown)") }, minLines = 4, maxLines = 10, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(labels, { labels = it }, label = { Text("Labels (comma separated)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { Button(onClick = { showNew = false; vm.createIssue(title, body, labels.split(',').map { it.trim() }.filter { it.isNotEmpty() }) }, enabled = title.isNotBlank()) { Text("Create") } },
            dismissButton = { TextButton(onClick = { showNew = false }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IssueDetailScreen(detail: IssueDetailState, vm: MainViewModel) {
    val context = LocalContext.current
    BackHandler { vm.closeIssue() }
    val issue = detail.issue
    Scaffold(topBar = {
        TopAppBar(
            navigationIcon = { IconButton(onClick = { vm.closeIssue() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            title = { Text("Issue #${detail.number}", fontWeight = FontWeight.Bold) },
            actions = { issue?.htmlUrl?.let { u -> IconButton(onClick = { openUrl(context, u) }) { Icon(Icons.AutoMirrored.Filled.OpenInNew, "Open on GitHub") } } }
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (detail.loading || detail.busy != null) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (issue == null) { if (!detail.loading) EmptyState("Could not load this issue."); return@Column }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            SmallBadge(if (issue.state == "open") "Open" else "Closed", if (issue.state == "open") StatusColors.success else Purple)
                            Text("#${issue.number} • ${issue.user?.login ?: "?"} • ${TimeUtil.relative(issue.createdAt)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(issue.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        LabelChips(issue.labels)
                        if (issue.assignees.isNotEmpty()) Text("Assigned to " + issue.assignees.joinToString { "@" + it.login }, style = MaterialTheme.typography.labelMedium)
                    }
                }
                item { CommentCard(issue.user?.login ?: "?", issue.createdAt, null, issue.body.orEmpty(), tag = "author") }
                items(detail.comments, key = { it.id }) { c -> CommentCard(c.user?.login ?: "?", c.createdAt, c.authorAssociation, c.body) }
                item { CommentBox(detail.busy != null) { vm.commentOnIssue(issue.number, it) } }
                item {
                    if (issue.state == "open") OutlinedButton(onClick = { vm.setIssueOpen(issue.number, false) }, enabled = detail.busy == null) { Text("Close issue") }
                    else OutlinedButton(onClick = { vm.setIssueOpen(issue.number, true) }, enabled = detail.busy == null) { Text("Reopen issue") }
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------
// Branches & compare
// ------------------------------------------------------------------------------------------

@Composable
private fun BranchesList(state: AppUiState, vm: MainViewModel) {
    val repo = state.selectedRepo ?: return
    var renameTarget by remember { mutableStateOf<String?>(null) }
    var defaultTarget by remember { mutableStateOf<String?>(null) }
    renameTarget?.let { old ->
        TextInputDialog("Rename branch", "New name", old, "Rename", { renameTarget = null; vm.renameBranch(old, it) }, { renameTarget = null })
    }
    defaultTarget?.let { b ->
        AlertDialog(
            onDismissRequest = { defaultTarget = null },
            title = { Text("Make '$b' the default branch?") },
            text = { Text("New pull requests and clones will target '$b'. Open pull requests are not changed.") },
            confirmButton = { TextButton(onClick = { defaultTarget = null; vm.setDefaultBranch(b) }) { Text("Make default") } },
            dismissButton = { TextButton(onClick = { defaultTarget = null }) { Text("Cancel") } }
        )
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("${state.branches.size} branch(es)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(state.branches, key = { it.name }) { b ->
            val isDefault = b.name == repo.defaultBranch
            val current = b.name == state.selectedBranch
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = if (current) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(b.name, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (isDefault) SmallBadge("default")
                        if (b.protected) SmallBadge("protected", StatusColors.warning)
                        if (current) SmallBadge("checked out", StatusColors.success)
                        Spacer(Modifier.weight(1f))
                        Text(b.commit.sha.take(7), fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (!current) AssistChip(onClick = { vm.switchBranch(b.name) }, label = { Text("Switch") })
                        AssistChip(onClick = { renameTarget = b.name }, label = { Text("Rename") })
                        if (!isDefault) AssistChip(onClick = { defaultTarget = b.name }, label = { Text("Make default") })
                        if (!isDefault) {
                            AssistChip(onClick = { vm.compareBranches(repo.defaultBranch, b.name) }, label = { Text("Compare with ${repo.defaultBranch}") })
                            AssistChip(onClick = { vm.startPullRequest(b.name) }, label = { Text("Open PR") })
                            if (!current) AssistChip(onClick = { vm.deleteBranch(b.name) }, label = { Text("Delete", color = MaterialTheme.colorScheme.error) })
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompareScreen(cmp: CompareState, vm: MainViewModel) {
    BackHandler { vm.closeCompare() }
    val r = cmp.result
    Scaffold(topBar = {
        TopAppBar(
            navigationIcon = { IconButton(onClick = { vm.closeCompare() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            title = { Text("${cmp.base} ← ${cmp.head}", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 16.sp) }
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (cmp.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (r == null) { if (!cmp.loading) EmptyState("Could not compare these branches."); return@Column }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("${cmp.head} is ${r.aheadBy} commit(s) ahead and ${r.behindBy} behind ${cmp.base}", fontWeight = FontWeight.SemiBold)
                            Text("${r.files.size} file(s) changed • status: ${r.status}", style = MaterialTheme.typography.labelMedium)
                            if (r.aheadBy > 0) Button(onClick = { vm.closeCompare(); vm.startPullRequest(cmp.head) }) { Text("Open pull request") }
                        }
                    }
                }
                item { SectionTitle("Commits (${r.commits.size})") }
                items(r.commits, key = { "c" + it.sha }) { c -> CommitCard(c, onClick = { vm.openCommit(c.sha, c) }) }
                item { SectionTitle("Files changed") }
                item { ChangedFilesSection(r.files) }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------
// Releases & tags
// ------------------------------------------------------------------------------------------

@Composable
private fun ReleasesList(state: AppUiState, vm: MainViewModel) {
    val r = state.releases
    val context = LocalContext.current
    var showNew by remember { mutableStateOf(false) }
    var deleteRel by remember { mutableStateOf<com.gituploader.app.data.ReleaseItem?>(null) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${r.releases.size} release(s) • ${r.tags.size} tag(s)", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
            Button(onClick = { showNew = true }) { Icon(Icons.Default.Add, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("New release") }
        }
        if (r.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(r.releases, key = { "rel${it.id}" }) { rel ->
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(rel.name?.ifBlank { null } ?: rel.tagName, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f, fill = false))
                            SmallBadge(rel.tagName)
                            if (rel.draft) SmallBadge("draft", StatusColors.neutral)
                            if (rel.prerelease) SmallBadge("pre-release", StatusColors.warning)
                        }
                        Text("${rel.author?.login ?: ""} • ${TimeUtil.relative(rel.publishedAt ?: rel.createdAt)} • ${rel.target ?: ""}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!rel.body.isNullOrBlank()) MarkdownView(rel.body.take(1500))
                        rel.assets.forEach { a ->
                            Row(Modifier.fillMaxWidth().clickable { a.url?.let { openUrl(context, it) } }, verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Download, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(6.dp))
                                Text(a.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp)
                                Text("${formatFileSize(a.size)} • ↓${a.downloadCount}", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        Row {
                            rel.htmlUrl?.let { u -> TextButton(onClick = { openUrl(context, u) }) { Text("Open on GitHub") } }
                            TextButton(onClick = { deleteRel = rel }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
            if (r.tags.isNotEmpty()) item { SectionTitle("Tags") }
            items(r.tags, key = { "tag${it.name}" }) { t ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    SmallBadge(t.name)
                    Spacer(Modifier.width(8.dp))
                    Text(t.commit.sha.take(7), fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    IconButton(onClick = { vm.deleteTag(t.name) }, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.Delete, "Delete tag", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp)) }
                }
            }
            if (r.releases.isEmpty() && r.tags.isEmpty() && !r.loading) item { EmptyState("No releases yet.", Modifier.fillMaxWidth().height(160.dp)) }
        }
    }
    deleteRel?.let { rel ->
        AlertDialog(
            onDismissRequest = { deleteRel = null }, title = { Text("Delete release ${rel.tagName}?") },
            text = { Text("The release is removed. The git tag stays unless you delete it from the Tags list.") },
            confirmButton = { TextButton(onClick = { vm.deleteRelease(rel.id, rel.tagName); deleteRel = null }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleteRel = null }) { Text("Cancel") } }
        )
    }
    if (showNew) {
        var tag by remember { mutableStateOf("") }
        var name by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        var target by remember { mutableStateOf(state.selectedBranch) }
        var draft by remember { mutableStateOf(false) }
        var pre by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showNew = false },
            title = { Text("New release") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(tag, { tag = it.trim() }, label = { Text("Tag (e.g. v1.0.0)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(target, { target = it }, label = { Text("Target branch / commit") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(name, { name = it }, label = { Text("Release title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(body, { body = it }, label = { Text("Notes (Markdown)") }, minLines = 3, maxLines = 8, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) { Switch(draft, { draft = it }); Spacer(Modifier.width(8.dp)); Text("Draft") }
                    Row(verticalAlignment = Alignment.CenterVertically) { Switch(pre, { pre = it }); Spacer(Modifier.width(8.dp)); Text("Pre-release") }
                }
            },
            confirmButton = { Button(onClick = { showNew = false; vm.createRelease(tag, target, name, body, draft, pre) }, enabled = tag.isNotBlank()) { Text("Publish") } },
            dismissButton = { TextButton(onClick = { showNew = false }) { Text("Cancel") } }
        )
    }
}

// ------------------------------------------------------------------------------------------
// About / settings
// ------------------------------------------------------------------------------------------

private val languageColors = listOf(Color(0xFF3178C6), Color(0xFFF1E05A), Color(0xFFA97BFF), Color(0xFFE76F00), Color(0xFF3FB950), Color(0xFFE34C26), Color(0xFF00ADD8), Color(0xFFDEA584), Color(0xFF8B949E))

@Composable
private fun AboutPanel(state: AppUiState, vm: MainViewModel) {
    val a = state.about
    val repo = state.selectedRepo ?: return
    val context = LocalContext.current
    var showEdit by remember { mutableStateOf(false) }
    if (a.loading && a.detail == null) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return }
    val d = a.detail
    if (d == null) { EmptyState("Could not load repository information."); return }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(d.fullName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f, fill = false))
                        SmallBadge(if (d.private) "Private" else "Public", if (d.private) StatusColors.warning else StatusColors.success)
                        if (d.archived) SmallBadge("archived", StatusColors.neutral)
                        if (d.fork) SmallBadge("fork", StatusColors.neutral)
                    }
                    d.parent?.let { Text("forked from ${it.fullName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Text(d.description?.ifBlank { null } ?: "No description", style = MaterialTheme.typography.bodyMedium)
                    d.homepage?.takeIf { it.isNotBlank() }?.let { Text(it, color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable { openUrl(context, if (it.startsWith("http")) it else "https://$it") }) }
                    if (d.topics.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) { d.topics.forEach { SmallBadge(it) } }
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        Text("★ ${d.stars}", fontWeight = FontWeight.Medium); Text("⑂ ${d.forks}", fontWeight = FontWeight.Medium)
                        Text("👁 ${d.watchers}", fontWeight = FontWeight.Medium); Text("◎ ${d.openIssues} open", fontWeight = FontWeight.Medium)
                    }
                    Text(
                        listOfNotNull(d.license?.name, formatFileSize(d.size * 1024), "default: ${d.defaultBranch}", d.pushedAt?.let { "pushed ${TimeUtil.relative(it)}" }).joinToString(" • "),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.toggleStar() }) {
                            Icon(if (a.starred == true) Icons.Default.Star else Icons.Default.StarBorder, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp)); Text(if (a.starred == true) "Starred" else "Star")
                        }
                        OutlinedButton(onClick = { vm.forkRepository() }) { Text("Fork") }
                        if (d.permissions?.admin == true || d.permissions?.push == true) OutlinedButton(onClick = { showEdit = true }) { Icon(Icons.Default.Edit, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Edit") }
                        OutlinedButton(onClick = { vm.downloadRepoZip() }) { Icon(Icons.Default.Download, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("ZIP") }
                        OutlinedButton(onClick = { openUrl(context, d.htmlUrl ?: "https://github.com/${repo.fullName}") }) { Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("GitHub") }
                    }
                    val clip = LocalClipboardManager.current
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip(onClick = { clip.setText(AnnotatedString("https://github.com/${d.fullName}.git")) }, label = { Text("Copy clone URL (HTTPS)") }, leadingIcon = { Icon(Icons.Default.ContentCopy, null, Modifier.size(16.dp)) })
                        AssistChip(onClick = { clip.setText(AnnotatedString("git@github.com:${d.fullName}.git")) }, label = { Text("Copy SSH URL") })
                    }
                }
            }
        }
        if (a.languages.isNotEmpty()) item {
            val total = a.languages.values.sum().coerceAtLeast(1)
            val sorted = a.languages.entries.sortedByDescending { it.value }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionTitle("Languages")
                Row(Modifier.fillMaxWidth().height(10.dp).background(Color.Transparent, RoundedCornerShape(5.dp))) {
                    sorted.forEachIndexed { i, e -> Box(Modifier.weight(e.value.toFloat() / total).fillMaxSize().background(languageColors[i.coerceAtMost(languageColors.lastIndex)])) }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    sorted.take(8).forEachIndexed { i, e ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(9.dp).background(languageColors[i.coerceAtMost(languageColors.lastIndex)], RoundedCornerShape(50)))
                            Spacer(Modifier.width(4.dp))
                            Text("${e.key} ${"%.1f".format(e.value * 100.0 / total)}%", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        if (a.contributors.isNotEmpty()) item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionTitle("Contributors")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    a.contributors.forEach { c -> Column(horizontalAlignment = Alignment.CenterHorizontally) { InitialAvatar(c.login, 36); Text(c.login, fontSize = 11.sp, maxLines = 1); Text("${c.contributions}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                }
            }
        }
        item { SectionTitle("README") }
        item {
            if (a.readme.isNullOrBlank()) Text("This repository has no README.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) { Box(Modifier.padding(14.dp)) { MarkdownView(a.readme) } }
        }
    }
    if (showEdit) EditRepoDialog(d, state.branches.map { it.name }, onDismiss = { showEdit = false }) { desc, home, priv, arch, def, topics ->
        showEdit = false
        vm.updateRepoInfo(desc, home, priv, arch, def, topics)
    }
}

@Composable
private fun EditRepoDialog(
    d: RepoDetail, branches: List<String>, onDismiss: () -> Unit,
    onSave: (desc: String, home: String, priv: Boolean, arch: Boolean, def: String, topics: List<String>) -> Unit
) {
    var desc by remember { mutableStateOf(d.description.orEmpty()) }
    var home by remember { mutableStateOf(d.homepage.orEmpty()) }
    var priv by remember { mutableStateOf(d.private) }
    var arch by remember { mutableStateOf(d.archived) }
    var def by remember { mutableStateOf(d.defaultBranch) }
    var topics by remember { mutableStateOf(d.topics.joinToString(", ")) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Repository settings") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(desc, { desc = it }, label = { Text("Description") }, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(home, { home = it }, label = { Text("Website") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(topics, { topics = it }, label = { Text("Topics (comma separated)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                BranchPicker("Default branch", def, branches) { def = it }
                Row(verticalAlignment = Alignment.CenterVertically) { Switch(priv, { priv = it }); Spacer(Modifier.width(8.dp)); Text("Private repository") }
                Row(verticalAlignment = Alignment.CenterVertically) { Switch(arch, { arch = it }); Spacer(Modifier.width(8.dp)); Text("Archived (read-only)") }
            }
        },
        confirmButton = { Button(onClick = { onSave(desc, home, priv, arch, def, topics.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}


// ------------------------------------------------------------------------------------------
// Insights
// ------------------------------------------------------------------------------------------

@Composable
private fun InsightsPanel(state: AppUiState, vm: MainViewModel) {
    androidx.compose.runtime.LaunchedEffect(state.selectedRepo?.fullName) { vm.loadInsights() }
    val ins = state.insights
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (ins.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (ins.computing) {
            Text("GitHub is still computing contributor statistics for this repository.", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { vm.loadInsights(force = true) }) { Text("Refresh") }
        }
        if (ins.languages.isNotEmpty()) {
            Text("Languages", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            val total = ins.languages.values.sum().coerceAtLeast(1)
            Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp))) {
                ins.languages.entries.sortedByDescending { it.value }.forEachIndexed { i, e ->
                    Box(Modifier.weight(e.value.toFloat().coerceAtLeast(1f)).fillMaxHeight().background(insightColor(i)))
                }
            }
            ins.languages.entries.sortedByDescending { it.value }.forEachIndexed { i, e ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(insightColor(i)))
                    Spacer(Modifier.width(8.dp))
                    Text(e.key, Modifier.weight(1f))
                    Text("%.1f%%".format(e.value * 100.0 / total), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        if (ins.weekly.isNotEmpty()) {
            Text("Commits per week (last year)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            val max = (ins.weekly.maxOrNull() ?: 1).coerceAtLeast(1)
            Row(Modifier.fillMaxWidth().height(70.dp), horizontalArrangement = Arrangement.spacedBy(1.dp), verticalAlignment = Alignment.Bottom) {
                ins.weekly.forEach { n ->
                    Box(Modifier.weight(1f).fillMaxHeight(((n.toFloat() / max).coerceAtLeast(0.03f))).background(StatusColors.success))
                }
            }
            Text("${ins.weekly.sum()} commits in the last ${ins.weekly.size} weeks", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (ins.contributors.isNotEmpty()) {
            Text("Top contributors", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            val max = ins.contributors.first().second.coerceAtLeast(1)
            ins.contributors.forEach { (login, n) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InitialAvatar(login, 24)
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(login, fontWeight = FontWeight.Medium)
                        Box(Modifier.fillMaxWidth(n.toFloat() / max).height(5.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.primary))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("$n", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        if (ins.loaded && ins.languages.isEmpty() && ins.weekly.isEmpty() && ins.contributors.isEmpty() && !ins.computing) {
            Text("No statistics available for this repository yet.")
        }
    }
}

private fun insightColor(i: Int) = listOf(
    Color(0xFF3178C6), Color(0xFFF1E05A), Color(0xFFE34C26), Color(0xFF3572A5), Color(0xFF89E051),
    Color(0xFFB07219), Color(0xFF563D7C), Color(0xFFDA5B0B), Color(0xFF00ADD8), Color(0xFF9E9E9E)
)[i % 10]

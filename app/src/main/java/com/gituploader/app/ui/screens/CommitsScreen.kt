package com.gituploader.app.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import com.gituploader.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gituploader.app.data.CommitFile
import com.gituploader.app.data.GitHubCommitSummary
import com.gituploader.app.data.WorkflowRun
import com.gituploader.app.ui.AppUiState
import com.gituploader.app.ui.CommitDetailState
import com.gituploader.app.ui.MainViewModel
import com.gituploader.app.ui.components.DiffLineRow
import com.gituploader.app.ui.components.EmptyState
import com.gituploader.app.ui.components.InitialAvatar
import com.gituploader.app.ui.components.SectionTitle
import com.gituploader.app.ui.components.SmallBadge
import com.gituploader.app.ui.components.StatusColors
import com.gituploader.app.ui.components.StatusIcon
import com.gituploader.app.ui.components.openUrl
import com.gituploader.app.ui.components.shareText
import com.gituploader.app.util.DiffLine
import com.gituploader.app.util.DiffType
import com.gituploader.app.util.TimeUtil

@Composable
fun CommitsTabContent(state: AppUiState, viewModel: MainViewModel) {
    val commits = state.commits
    Column(Modifier.fillMaxSize()) {
        commits.pathFilter?.let { path ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SmallBadge("History of /$path")
                IconButton(onClick = { viewModel.showHistoryFor(null) }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Clear, "Show all commits", Modifier.size(16.dp))
                }
            }
        }
        when {
            commits.loading && commits.items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            commits.items.isEmpty() -> EmptyState(
                if (commits.loaded) "No commits found on this branch." else "Loading commits…"
            )
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(commits.items, key = { _, c -> c.sha }) { index, c ->
                    CommitCard(c, onClick = { viewModel.openCommit(c.sha, c) }, badges = state.branches.filter { b -> b.commit.sha == c.sha }.map { b -> b.name })
                    if (index == commits.items.lastIndex && commits.hasMore) {
                        LaunchedEffect(commits.page, commits.items.size) { viewModel.loadCommits(reset = false) }
                    }
                }
                if (commits.loadingMore) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CommitCard(c: GitHubCommitSummary, onClick: () -> Unit, badges: List<String> = emptyList()) {
    val authorName = c.author?.login?.takeIf { it.isNotBlank() } ?: c.commit.author?.name ?: "Unknown"
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            InitialAvatar(authorName)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    c.commit.message.lines().firstOrNull().orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "$authorName • ${TimeUtil.relative(c.commit.author?.date)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val tags = badges + if (c.parents.size > 1) listOf("merge") else emptyList()
                if (tags.isNotEmpty()) Row(Modifier.padding(top = 4.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    tags.forEach { SmallBadge(it, if (it == "merge") StatusColors.neutral else MaterialTheme.colorScheme.secondary) }
                }
            }
            Spacer(Modifier.width(8.dp))
            SmallBadge(c.sha.take(7))
        }
    }
}

/** Parses a GitHub unified-diff "patch" into displayable, numbered lines. */
fun parsePatch(patch: String): List<DiffLine> = com.gituploader.app.util.DiffUtil.parsePatch(patch)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommitDetailScreen(
    detail: CommitDetailState,
    onClose: () -> Unit,
    onOpenCommit: (String) -> Unit,
    onOpenFile: (String) -> Unit,
    onOpenRun: (WorkflowRun) -> Unit,
    onShowHistory: (String) -> Unit,
    onRevert: (String) -> Unit = {},
    onCherryPick: (String) -> Unit = {},
    onRestore: (path: String, ref: String) -> Unit = { _, _ -> },
    onBlame: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    BackHandler(onBack = onClose)

    val commit = detail.commit
    val message = commit?.commit?.message ?: detail.summary?.commit?.message.orEmpty()
    val subject = message.lines().firstOrNull().orEmpty()
    val body = message.lines().drop(1).joinToString("\n").trim()
    val htmlUrl = commit?.htmlUrl ?: detail.summary?.htmlUrl
    var expanded by remember(detail.sha) { mutableStateOf(setOf<String>()) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text("Commit ${detail.sha.take(7)}", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = { clipboard.setText(AnnotatedString(detail.sha)) }) {
                        Icon(Icons.Default.ContentCopy, "Copy full SHA")
                    }
                    IconButton(onClick = {
                        shareText(context, "Commit ${detail.sha.take(7)}", (htmlUrl ?: detail.sha) + "\n\n" + message)
                    }) { Icon(Icons.Default.Share, "Share") }
                    htmlUrl?.let { url ->
                        IconButton(onClick = { openUrl(context, url) }) { Icon(Icons.AutoMirrored.Filled.OpenInNew, "Open on GitHub") }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SelectionContainer {
                            Text(subject, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        if (body.isNotEmpty()) {
                            SelectionContainer { Text(body, style = MaterialTheme.typography.bodyMedium) }
                        }
                        val author = commit?.commit?.author ?: detail.summary?.commit?.author
                        val login = commit?.author?.login ?: detail.summary?.author?.login
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            InitialAvatar(login?.takeIf { it.isNotBlank() } ?: author?.name ?: "?")
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    (author?.name ?: login ?: "Unknown") + (login?.takeIf { it.isNotBlank() }?.let { "  @$it" } ?: ""),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    "${TimeUtil.dateTime(author?.date)} (${TimeUtil.relative(author?.date)})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        val committer = commit?.commit?.committer
                        if (committer?.name != null && committer.name != author?.name && committer.name != "GitHub") {
                            Text(
                                "Committed by ${committer.name}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            detail.sha,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val parents = commit?.parents ?: detail.summary?.parents.orEmpty()
                        if (parents.isNotEmpty()) {
                            Row(
                                Modifier.horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("Parent", style = MaterialTheme.typography.labelMedium)
                                parents.forEach { p ->
                                    AssistChip(onClick = { onOpenCommit(p.sha) }, label = { Text(p.sha.take(7)) })
                                }
                            }
                        }
                        commit?.stats?.let { st ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("${commit.files.size} file(s)", style = MaterialTheme.typography.labelLarge)
                                Text("+${st.additions}", color = StatusColors.success, fontWeight = FontWeight.Bold)
                                Text("−${st.deletions}", color = StatusColors.failure, fontWeight = FontWeight.Bold)
                            }
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            androidx.compose.material3.OutlinedButton(onClick = { onRevert(detail.sha) }, enabled = commit != null) { Text("Revert this commit") }
                            androidx.compose.material3.OutlinedButton(onClick = { onCherryPick(detail.sha) }, enabled = commit != null) { Text("Cherry-pick here") }
                        }
                        Text("Both actions only STAGE the change; review it in the Changes tab and commit when ready.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            if (detail.loading) {
                item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            }

            if (detail.runs.isNotEmpty()) {
                item { SectionTitle("Workflow runs for this commit") }
                items(detail.runs, key = { "run:${it.id}" }) { run ->
                    Card(
                        Modifier.fillMaxWidth().clickable { onOpenRun(run) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            StatusIcon(run.status, run.conclusion)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(run.name ?: "Workflow", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "#${run.runNumber} • ${run.conclusion ?: run.status} • ${TimeUtil.relative(run.createdAt)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text("Details ›", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            commit?.let { full ->
                item { SectionTitle("Changed files (${full.files.size})") }
                full.files.forEach { file ->
                    val isOpen = file.filename in expanded || (full.files.size == 1)
                    item(key = "file:${file.filename}") {
                        FileChangeHeader(
                            file = file,
                            open = isOpen,
                            onToggle = {
                                expanded = if (file.filename in expanded) expanded - file.filename else expanded + file.filename
                            },
                            onOpenFile = { onOpenFile(file.filename) },
                            onHistory = { onShowHistory(file.filename) },
                            onRestoreThis = { onRestore(file.filename, detail.sha) },
                            onRestorePrevious = commit.parents.firstOrNull()?.sha?.takeIf { file.status != "added" }?.let { p -> { onRestore(file.previousFilename ?: file.filename, p) } }
                        )
                    }
                    if (isOpen) {
                        val lines = file.patch?.let { parsePatch(it) }
                        if (lines == null) {
                            item(key = "nopatch:${file.filename}") {
                                Text(
                                    "Diff not available (binary, renamed without changes or too large).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 8.dp, bottom = 6.dp)
                                )
                            }
                        } else {
                            itemsIndexed(lines, key = { i, _ -> "diff:${file.filename}:$i" }) { _, l -> DiffLineRow(l) }
                        }
                    }
                }
                if (full.stats != null && full.stats.total > 0 && full.files.size >= 300) {
                    item { Text("GitHub lists at most 300 files per commit.", style = MaterialTheme.typography.labelSmall) }
                }
            }
        }
    }
}

@Composable
private fun FileChangeHeader(
    file: CommitFile,
    open: Boolean,
    onToggle: () -> Unit,
    onOpenFile: () -> Unit,
    onHistory: () -> Unit,
    onRestoreThis: () -> Unit,
    onRestorePrevious: (() -> Unit)?
) {
    val (statusLabel, statusColor) = when (file.status) {
        "added" -> "added" to StatusColors.success
        "removed" -> "removed" to StatusColors.failure
        "renamed" -> "renamed" to StatusColors.warning
        else -> file.status to MaterialTheme.colorScheme.primary
    }
    Card(
        Modifier.fillMaxWidth().clickable(onClick = onToggle),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        file.filename,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium
                    )
                    file.previousFilename?.let {
                        Text("from $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                SmallBadge(statusLabel, statusColor)
                Spacer(Modifier.width(6.dp))
                Text("+${file.additions}", color = StatusColors.success, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.width(4.dp))
                Text("−${file.deletions}", color = StatusColors.failure, style = MaterialTheme.typography.labelMedium)
            }
            if (open) {
                Row {
                    if (file.status != "removed") {
                        TextButton(onClick = onOpenFile) { Text("Open current version") }
                    }
                    TextButton(onClick = onHistory) { Text("File history") }
                }
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    if (file.status != "removed") TextButton(onClick = onRestoreThis) { Text("Restore this version") }
                    onRestorePrevious?.let { TextButton(onClick = it) { Text("Restore previous version") } }
                }
            }
        }
    }
}

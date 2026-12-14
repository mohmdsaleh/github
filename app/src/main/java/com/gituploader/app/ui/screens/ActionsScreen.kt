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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.material3.Surface
import com.gituploader.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gituploader.app.data.CheckAnnotation
import com.gituploader.app.data.WorkflowArtifact
import com.gituploader.app.data.WorkflowJob
import com.gituploader.app.data.WorkflowRun
import com.gituploader.app.ui.BuildCompareState
import androidx.compose.foundation.verticalScroll
import com.gituploader.app.ui.ActionsState
import com.gituploader.app.ui.AppUiState
import com.gituploader.app.ui.MainViewModel
import com.gituploader.app.ui.RunDetailState
import com.gituploader.app.ui.components.EmptyState
import com.gituploader.app.ui.components.SectionTitle
import com.gituploader.app.ui.components.SmallBadge
import com.gituploader.app.ui.components.StatusColors
import com.gituploader.app.ui.components.StatusIcon
import com.gituploader.app.ui.components.StatusPill
import com.gituploader.app.ui.components.openUrl
import com.gituploader.app.util.LogLevel
import com.gituploader.app.util.LogLine
import com.gituploader.app.util.LogParser
import com.gituploader.app.util.TimeUtil
import com.gituploader.app.util.formatFileSize
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val failingConclusions = setOf("failure", "timed_out", "cancelled", "startup_failure", "action_required")

/** Polls GitHub every few seconds while something is still running. */
@Composable
fun ActionsAutoRefresh(state: AppUiState, vm: MainViewModel) {
    val detail = state.actions.detail
    val active = if (detail != null) detail.run.status != "completed" else state.actions.runs.any { it.status != "completed" }
    LaunchedEffect(active, detail?.run?.id) {
        while (active) {
            delay(8000)
            vm.refreshActionsSilently()
        }
    }
}

private val statusFilters = listOf(
    "all" to "All",
    "failure" to "Failed",
    "success" to "Success",
    "in_progress" to "Running",
    "queued" to "Queued",
    "cancelled" to "Cancelled"
)

@Composable
fun ActionsTabContent(state: AppUiState, vm: MainViewModel) {
    val actions = state.actions
    var showDispatch by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            statusFilters.forEach { (key, label) ->
                FilterChip(selected = actions.statusFilter == key, onClick = { vm.setRunStatusFilter(key) }, label = { Text(label) })
            }
            FilterChip(
                selected = actions.onlyCurrentBranch,
                onClick = { vm.toggleRunBranchFilter() },
                label = { Text("Branch: ${state.selectedBranch}") }
            )
            OutlinedButton(onClick = { showDispatch = true; vm.loadWorkflows() }) {
                Icon(Icons.Default.PlayArrow, null, Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Run workflow")
            }
        }
        actions.buildInstall?.let { bi ->
            Surface(color = if (bi.failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), shape = MaterialTheme.shapes.small) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!bi.finished) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text(if (bi.failed) "⚠" else "✓")
                    Spacer(Modifier.width(8.dp))
                    Text(bi.message, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { vm.dismissBuildInstall() }) { Text(if (bi.finished) "OK" else "Cancel") }
                }
            }
        }
        if (actions.loading) LinearProgressIndicator(Modifier.fillMaxWidth())

        when {
            actions.loading && actions.runs.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            actions.runs.isEmpty() -> EmptyState(
                if (actions.loaded) "No workflow runs found${if (actions.statusFilter != "all") " for this filter" else ""}."
                else "Loading…"
            )
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(actions.runs, key = { it.id }) { run ->
                    RunCard(run, onClick = { vm.openRun(run) }, onRerun = { vm.openRun(run); vm.rerunWorkflow(run.id) })
                }
            }
        }
    }

    if (showDispatch) {
        DispatchDialog(
            actions = actions,
            defaultBranch = state.selectedBranch,
            onDismiss = { showDispatch = false },
            onRun = { wf, ref -> showDispatch = false; vm.dispatchWorkflow(wf, ref) },
            onBuildInstall = { wf, ref -> showDispatch = false; vm.buildAndInstall(wf, ref) }
        )
    }
}

@Composable
private fun RunCard(run: WorkflowRun, onClick: () -> Unit, onRerun: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            StatusIcon(run.status, run.conclusion)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    run.displayTitle ?: run.name ?: "Workflow #${run.runNumber}",
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    buildString {
                        append(run.name ?: "Workflow").append(" #").append(run.runNumber)
                        run.headBranch?.let { append(" • ").append(it) }
                        run.event?.let { append(" • ").append(it) }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    buildString {
                        run.actor?.login?.takeIf { it.isNotBlank() }?.let { append(it).append(" • ") }
                        append(TimeUtil.relative(run.createdAt))
                        val dur = TimeUtil.duration(run.runStartedAt ?: run.createdAt, if (run.status == "completed") run.updatedAt else null)
                        if (dur.isNotEmpty()) append(" • ").append(dur)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onRerun) {
                Icon(Icons.Default.Replay, "Re-run workflow", tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun DispatchDialog(
    actions: ActionsState,
    defaultBranch: String,
    onDismiss: () -> Unit,
    onRun: (com.gituploader.app.data.WorkflowDef, String) -> Unit,
    onBuildInstall: (com.gituploader.app.data.WorkflowDef, String) -> Unit = { _, _ -> }
) {
    var selectedId by remember { mutableStateOf<Long?>(null) }
    var ref by remember { mutableStateOf(defaultBranch) }
    val usable = actions.workflows.filter { it.state == "active" }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Run workflow") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (actions.workflows.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Loading workflows…")
                    }
                } else {
                    usable.forEach { wf ->
                        Row(
                            Modifier.fillMaxWidth().clickable { selectedId = wf.id },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = selectedId == wf.id, onClick = { selectedId = wf.id })
                            Column {
                                Text(wf.name, fontWeight = FontWeight.Medium)
                                Text(wf.path, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = ref,
                    onValueChange = { ref = it },
                    label = { Text("Branch or tag") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "The workflow must declare the workflow_dispatch trigger.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { usable.firstOrNull { it.id == selectedId }?.let { onRun(it, ref.trim()) } },
                enabled = selectedId != null && ref.isNotBlank()
            ) { Text("Run") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { usable.firstOrNull { it.id == selectedId }?.let { onBuildInstall(it, ref.trim()) } }, enabled = selectedId != null && ref.isNotBlank()) { Text("Build & install") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

// ---------------------------------------------------------------------------------------------
// Run details
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RunDetailScreen(
    detail: RunDetailState,
    downloadingArtifactId: Long?,
    onClose: () -> Unit,
    onRefresh: () -> Unit,
    onOpenCommit: (String) -> Unit,
    onLoadJobLog: (Long) -> Unit,
    onCancel: () -> Unit,
    onRerunAll: () -> Unit,
    onRerunFailed: () -> Unit,
    onCompareGood: () -> Unit = {},
    onDelete: () -> Unit,
    onDownloadLogs: () -> Unit,
    onDownloadArtifact: (WorkflowArtifact) -> Unit,
    onInstallArtifact: (WorkflowArtifact) -> Unit = {},
    onSaveLog: (fileName: String, text: String) -> Unit
) {
    val context = LocalContext.current
    val run = detail.run
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var openLogJobId by remember { mutableStateOf<Long?>(null) }
    var expandedJobs by remember(run.id) { mutableStateOf(setOf<Long>()) }

    BackHandler(onBack = onClose)

    val openJob = detail.jobs?.firstOrNull { it.id == openLogJobId }
    if (openJob != null) {
        LogViewerScreen(
            title = openJob.name,
            log = detail.logs[openJob.id],
            loading = openJob.id in detail.loadingLogs,
            error = detail.logErrors[openJob.id],
            failed = openJob.conclusion in failingConclusions,
            onClose = { openLogJobId = null },
            onReload = { onLoadJobLog(openJob.id) },
            onSave = { text -> onSaveLog("${run.name ?: "run"}-${run.runNumber}-${openJob.name}.log".replace(' ', '_'), text) }
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = {
                    Column {
                        Text("Run #${run.runNumber}", fontWeight = FontWeight.Bold)
                        Text(
                            run.name ?: "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, "Refresh") }
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, "More") }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            if (run.status != "completed") {
                                DropdownMenuItem(
                                    text = { Text("Cancel run") },
                                    leadingIcon = { Icon(Icons.Default.Cancel, null) },
                                    onClick = { menuOpen = false; onCancel() }
                                )
                            } else {
                                DropdownMenuItem(
                                    text = { Text("Re-run all jobs") },
                                    leadingIcon = { Icon(Icons.Default.Replay, null) },
                                    onClick = { menuOpen = false; onRerunAll() }
                                )
                                if (run.conclusion != "success") {
                                    DropdownMenuItem(
                                        text = { Text("What changed since the last good build?") },
                                        leadingIcon = { Icon(Icons.Default.Replay, null) },
                                        onClick = { menuOpen = false; onCompareGood() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Re-run failed jobs") },
                                        leadingIcon = { Icon(Icons.Default.Replay, null) },
                                        onClick = { menuOpen = false; onRerunFailed() }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Download all logs (.zip)") },
                                    leadingIcon = { Icon(Icons.Default.Download, null) },
                                    onClick = { menuOpen = false; onDownloadLogs() }
                                )
                            }
                            run.htmlUrl?.let { url ->
                                DropdownMenuItem(
                                    text = { Text("Open on GitHub") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, null) },
                                    onClick = { menuOpen = false; openUrl(context, url) }
                                )
                            }
                            if (run.status == "completed") {
                                DropdownMenuItem(
                                    text = { Text("Delete run", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                    onClick = { menuOpen = false; confirmDelete = true }
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (detail.loading || detail.busy != null) LinearProgressIndicator(Modifier.fillMaxWidth())
            detail.busy?.let {
                Text(it, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp))
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item { RunHeader(run, onOpenCommit) }

                val jobs = detail.jobs
                if (jobs != null) {
                    // ---- Error summary for failed jobs ----
                    val failedJobs = jobs.filter { it.conclusion in failingConclusions }
                    if (failedJobs.isNotEmpty()) {
                        item { SectionTitle("What went wrong") }
                        items(failedJobs, key = { "err:${it.id}" }) { job ->
                            FailureSummary(
                                job = job,
                                annotations = detail.annotations[job.id],
                                log = detail.logs[job.id],
                                loading = job.id in detail.loadingLogs,
                                error = detail.logErrors[job.id],
                                onViewLog = { openLogJobId = job.id; if (job.id !in detail.logs) onLoadJobLog(job.id) },
                                onLoad = { onLoadJobLog(job.id) }
                            )
                        }
                    }

                    item { SectionTitle("Jobs (${jobs.size})") }
                    items(jobs, key = { "job:${it.id}" }) { job ->
                        JobCard(
                            job = job,
                            expanded = job.id in expandedJobs,
                            onToggle = {
                                expandedJobs = if (job.id in expandedJobs) expandedJobs - job.id else expandedJobs + job.id
                            },
                            onViewLog = {
                                openLogJobId = job.id
                                if (job.id !in detail.logs) onLoadJobLog(job.id)
                            }
                        )
                    }
                } else if (!detail.loading) {
                    item { Text("No job information available.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }

                val artifacts = detail.artifacts
                if (!artifacts.isNullOrEmpty()) {
                    item { SectionTitle("Artifacts (${artifacts.size})") }
                    items(artifacts, key = { "art:${it.id}" }) { artifact ->
                        ArtifactRow(artifact, downloading = downloadingArtifactId == artifact.id, onDownload = { onDownloadArtifact(artifact) }, onInstall = { onInstallArtifact(artifact) })
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this run?") },
            text = { Text("Run #${run.runNumber} and its logs will be permanently removed from GitHub.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun RunHeader(run: WorkflowRun, onOpenCommit: (String) -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusPill(run.status, run.conclusion)
                if (run.runAttempt > 1) SmallBadge("attempt ${run.runAttempt}", StatusColors.neutral)
            }
            Text(
                run.displayTitle ?: run.name ?: "Workflow run",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            run.headCommit?.message?.lines()?.firstOrNull()?.takeIf { it.isNotBlank() && it != run.displayTitle }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                run.headBranch?.let { SmallBadge(it) }
                run.event?.let { SmallBadge(it, StatusColors.neutral) }
                run.headSha?.let { sha ->
                    Box(Modifier.clickable { onOpenCommit(sha) }) { SmallBadge("commit ${sha.take(7)} ›") }
                }
            }
            val duration = TimeUtil.duration(run.runStartedAt ?: run.createdAt, if (run.status == "completed") run.updatedAt else null)
            Text(
                buildString {
                    run.actor?.login?.takeIf { it.isNotBlank() }?.let { append("by ").append(it).append(" • ") }
                    append("started ").append(TimeUtil.relative(run.runStartedAt ?: run.createdAt))
                    if (duration.isNotEmpty()) append(" • ").append(duration)
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun FailureSummary(
    job: WorkflowJob,
    annotations: List<CheckAnnotation>?,
    log: String?,
    loading: Boolean,
    error: String?,
    onViewLog: () -> Unit,
    onLoad: () -> Unit
) {
    val failedStep = job.steps.firstOrNull { it.conclusion == "failure" }
    val issues = remember(log) { log?.let { LogParser.issues(LogParser.parse(it), limit = 12) }.orEmpty() }
    val summary = remember(log) { log?.let { com.gituploader.app.util.LogSummary.summarize(LogParser.parse(it)) } }
    val errorAnnotations = annotations.orEmpty().filter { it.annotationLevel == "failure" || it.annotationLevel == "error" }
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = StatusColors.failure.copy(alpha = 0.10f))
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusIcon(job.status, job.conclusion, 20)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(job.name, fontWeight = FontWeight.Bold)
                    failedStep?.let {
                        Text(
                            "Failed at step ${it.number}: ${it.name}",
                            style = MaterialTheme.typography.labelMedium,
                            color = StatusColors.failure
                        )
                    }
                }
            }
            if (loading) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Reading logs…", style = MaterialTheme.typography.bodySmall)
                }
            }
            errorAnnotations.take(8).forEach { a ->
                Column {
                    Text(
                        listOfNotNull(a.path?.let { p -> if (a.startLine > 0) "$p:${a.startLine}" else p }, a.title).joinToString(" — "),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    SelectionContainer {
                        Text(a.message.orEmpty(), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    }
                }
            }
            summary?.let { sm ->
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.small) {
                    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("What went wrong", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                        Text(sm.headline, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                        sm.details.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                        sm.hints.forEach { Text("💡 $it", style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
            if (issues.isNotEmpty()) {
                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        issues.forEach { issue ->
                            Text(
                                issue.text,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            } else if (!loading && errorAnnotations.isEmpty()) {
                Text(
                    error ?: if (log != null) "No explicit error lines found. Open the full log." else "Logs not loaded yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onViewLog) { Text("Full log") }
                if (error != null || (log == null && !loading)) {
                    OutlinedButton(onClick = onLoad) { Text("Retry") }
                }
            }
        }
    }
}

@Composable
private fun JobCard(job: WorkflowJob, expanded: Boolean, onToggle: () -> Unit, onViewLog: () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusIcon(job.status, job.conclusion, 20)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(job.name, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(
                            job.runnerName,
                            TimeUtil.duration(job.startedAt, job.completedAt).ifEmpty { null }
                        ).joinToString(" • "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onViewLog) { Text("Logs") }
                Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
            }
            if (expanded) {
                HorizontalDivider()
                Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    job.steps.forEach { step ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StatusIcon(step.status, step.conclusion, 16)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "${step.number}. ${step.name}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (step.conclusion == "failure") StatusColors.failure else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (step.conclusion == "failure") FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                TimeUtil.duration(step.startedAt, step.completedAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (job.steps.isEmpty()) {
                        Text("No steps reported yet.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtifactRow(artifact: WorkflowArtifact, downloading: Boolean, onDownload: () -> Unit, onInstall: () -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(artifact.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    (if (artifact.expired) "Expired • " else "") + formatFileSize(artifact.sizeInBytes) +
                        (artifact.createdAt?.let { " • ${TimeUtil.relative(it)}" } ?: ""),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (artifact.expired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (artifact.name.contains("apk", ignoreCase = true) || artifact.name.contains("android", ignoreCase = true)) {
                OutlinedButton(onClick = onInstall, enabled = !artifact.expired && !downloading) { Text("Install") }
                Spacer(Modifier.width(6.dp))
            }
            Button(onClick = onDownload, enabled = !artifact.expired && !downloading) {
                if (downloading) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Icon(Icons.Default.Download, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Download")
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Log viewer
// ---------------------------------------------------------------------------------------------

private enum class LogFilter { ALL, ERRORS, WARNINGS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LogViewerScreen(
    title: String,
    log: String?,
    loading: Boolean,
    error: String?,
    failed: Boolean,
    onClose: () -> Unit,
    onReload: () -> Unit,
    onSave: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val lines: List<LogLine> = remember(log) { log?.let { LogParser.parse(it) }.orEmpty() }
    val hasErrors = remember(lines) { lines.any { it.level == LogLevel.ERROR } }
    var filter by remember(log) { mutableStateOf(if (failed && hasErrors) LogFilter.ERRORS else LogFilter.ALL) }
    var query by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }

    val visible = remember(lines, filter, query) {
        lines.filter { l ->
            val levelOk = when (filter) {
                LogFilter.ALL -> true
                LogFilter.ERRORS -> l.level == LogLevel.ERROR
                LogFilter.WARNINGS -> l.level == LogLevel.WARNING || l.level == LogLevel.ERROR
            }
            levelOk && (query.isEmpty() || l.text.contains(query, ignoreCase = true))
        }
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    BackHandler(onBack = onClose)

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold, fontSize = 17.sp) },
                actions = {
                    IconButton(onClick = { searchOpen = !searchOpen }) { Icon(Icons.Default.Search, "Search log") }
                    IconButton(onClick = { scope.launch { if (visible.isNotEmpty()) listState.scrollToItem(0) } }) {
                        Icon(Icons.Default.KeyboardArrowUp, "Top")
                    }
                    IconButton(onClick = { scope.launch { if (visible.isNotEmpty()) listState.scrollToItem(visible.lastIndex) } }) {
                        Icon(Icons.Default.KeyboardArrowDown, "Bottom")
                    }
                    IconButton(
                        onClick = { clipboard.setText(AnnotatedString(visible.joinToString("\n") { it.text }.takeLast(900_000))) },
                        enabled = visible.isNotEmpty()
                    ) { Icon(Icons.Default.ContentCopy, "Copy shown lines") }
                    IconButton(onClick = { log?.let(onSave) }, enabled = log != null) { Icon(Icons.Default.Save, "Save log to Downloads") }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(selected = filter == LogFilter.ALL, onClick = { filter = LogFilter.ALL }, label = { Text("All") })
                FilterChip(
                    selected = filter == LogFilter.ERRORS,
                    onClick = { filter = LogFilter.ERRORS },
                    label = { Text("Errors (${lines.count { it.level == LogLevel.ERROR }})") }
                )
                FilterChip(
                    selected = filter == LogFilter.WARNINGS,
                    onClick = { filter = LogFilter.WARNINGS },
                    label = { Text("Warnings+") }
                )
                Text("${visible.size} / ${lines.size} lines", style = MaterialTheme.typography.labelSmall)
            }
            if (searchOpen) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Filter lines containing…") },
                    singleLine = true,
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Clear, "Clear") }
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
                )
            }
            HorizontalDivider()
            when {
                loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                error != null -> Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(error, color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.size(12.dp))
                    OutlinedButton(onClick = onReload) { Text("Retry") }
                }
                log == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                visible.isEmpty() -> EmptyState("No lines match this filter.")
                else -> LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                    items(visible, key = { it.number }) { line -> LogLineRow(line, query) }
                }
            }
        }
    }
}

@Composable
private fun LogLineRow(line: LogLine, query: String) {
    val color = when (line.level) {
        LogLevel.ERROR -> StatusColors.failure
        LogLevel.WARNING -> StatusColors.warning
        LogLevel.GROUP -> MaterialTheme.colorScheme.primary
        LogLevel.DEBUG -> StatusColors.neutral
        LogLevel.NORMAL -> MaterialTheme.colorScheme.onSurface
    }
    val text = remember(line, query) {
        buildAnnotatedString {
            append(line.text)
            if (query.isNotEmpty()) {
                var i = line.text.indexOf(query, ignoreCase = true)
                while (i >= 0) {
                    addStyle(SpanStyle(background = Color(0x88D29922)), i, i + query.length)
                    i = line.text.indexOf(query, i + query.length, ignoreCase = true)
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth()) {
        Text(
            "${line.number}",
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(40.dp)
        )
        Text(
            text,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            color = color,
            fontWeight = if (line.level == LogLevel.GROUP) FontWeight.Bold else FontWeight.Normal
        )
    }
}


/** Commits and files between the last good build and the broken one. */
@Composable
fun BuildCompareDialog(state: BuildCompareState, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Since build #${state.good.runNumber} (last good)") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val r = state.result
                when {
                    state.error != null -> Text(state.error, color = MaterialTheme.colorScheme.error)
                    r == null -> Row { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)); Text("Comparing…") }
                    else -> {
                        Text("${r.totalCommits} commit(s), ${r.files.size} file(s) changed before build #${state.bad.runNumber}", fontWeight = FontWeight.SemiBold)
                        r.commits.take(15).forEach { Text("• ${it.commit.message.lineSequence().firstOrNull().orEmpty().take(90)}", style = MaterialTheme.typography.bodySmall) }
                        if (r.commits.size > 15) Text("…and ${r.commits.size - 15} more", style = MaterialTheme.typography.labelSmall)
                        HorizontalDivider()
                        r.files.take(25).forEach { Text("${it.filename}  +${it.additions} −${it.deletions}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace) }
                        if (r.files.size > 25) Text("…and ${r.files.size - 25} more files", style = MaterialTheme.typography.labelSmall)
                        Text("The break is most likely in one of these files.", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } }
    )
}

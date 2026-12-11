package com.gituploader.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import com.gituploader.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gituploader.app.data.RateLimitInfo
import com.gituploader.app.ui.ActivityEntry
import com.gituploader.app.ui.ActivityKind
import com.gituploader.app.ui.AppError
import com.gituploader.app.ui.components.EmptyState
import com.gituploader.app.ui.components.KeyValueRow
import com.gituploader.app.ui.components.SectionTitle
import com.gituploader.app.ui.components.StatusColors
import com.gituploader.app.ui.components.openUrl
import com.gituploader.app.ui.components.shareText
import com.gituploader.app.util.TimeUtil

/** Plain-text report with everything needed to diagnose (or report) a failure. */
fun AppError.asReport(): String = buildString {
    appendLine("GitUploader error report")
    appendLine("Time: ${TimeUtil.clock(timeMillis)} (${java.util.Date(timeMillis)})")
    appendLine("Action: $title")
    if (repo != null) appendLine("Repository: $repo" + (branch?.let { " @ $it" } ?: ""))
    appendLine("Message: $message")
    if (code != 0) appendLine("HTTP status: $code")
    if (method != null || url != null) appendLine("Request: ${method ?: ""} ${url ?: ""}")
    requestId?.let { appendLine("GitHub request id: $it") }
    grantedScopes?.let { appendLine("Token scopes: $it") }
    neededScopes?.let { appendLine("Scopes accepted by endpoint: $it") }
    rateLimitRemaining?.let { appendLine("Rate limit remaining: $it") }
    hint?.let { appendLine("Hint: $it") }
    documentationUrl?.let { appendLine("Docs: $it") }
    appendLine("Exception: $exceptionType")
    responseBody?.let { appendLine(); appendLine("Response body:"); appendLine(it) }
    stackTop?.let { appendLine(); appendLine("Stack:"); appendLine(it) }
}

@Composable
fun ErrorDetailsDialog(error: AppError, onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Error, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(error.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SelectionContainer {
                    Text(error.message, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                }
                error.hint?.let {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.Top) {
                            Icon(Icons.Default.Info, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                }
                HorizontalDivider()
                KeyValueRow("Time", TimeUtil.clock(error.timeMillis))
                if (error.code != 0) KeyValueRow("HTTP status", error.code.toString())
                error.method?.let { KeyValueRow("Method", it) }
                error.url?.let { KeyValueRow("URL", it, mono = true) }
                error.repo?.let { KeyValueRow("Repository", it + (error.branch?.let { b -> " @ $b" } ?: "")) }
                error.requestId?.let { KeyValueRow("Request id", it, mono = true) }
                error.grantedScopes?.let { KeyValueRow("Token scopes", it.ifBlank { "(none)" }) }
                error.neededScopes?.takeIf { it.isNotBlank() }?.let { KeyValueRow("Needed scopes", it) }
                error.rateLimitRemaining?.let { KeyValueRow("Rate limit left", it.toString()) }
                KeyValueRow("Exception", error.exceptionType.substringAfterLast('.'))
                error.responseBody?.let {
                    SectionTitle("Server response")
                    SelectionContainer {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                error.stackTop?.let {
                    SectionTitle("Stack trace (top)")
                    SelectionContainer {
                        Text(
                            it,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
        dismissButton = {
            Row {
                IconButton(onClick = { clipboard.setText(AnnotatedString(error.asReport())) }) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy report")
                }
                IconButton(onClick = { shareText(context, "GitUploader error report", error.asReport()) }) {
                    Icon(Icons.Default.Share, contentDescription = "Share report")
                }
                error.documentationUrl?.let { doc ->
                    IconButton(onClick = { openUrl(context, doc) }) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open GitHub docs")
                    }
                }
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivityLogScreen(
    entries: List<ActivityEntry>,
    rateLimit: RateLimitInfo?,
    onClose: () -> Unit,
    onClear: () -> Unit,
    onShowError: (AppError) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    BackHandler(onBack = onClose)
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                title = { Text("Activity & errors", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(
                        onClick = {
                            val text = entries.joinToString("\n\n") { e ->
                                e.error?.asReport()
                                    ?: "[${TimeUtil.clock(e.timeMillis)}] ${e.title}" +
                                    (e.detail?.let { "\n$it" } ?: "") + (e.commitSha?.let { "\ncommit $it" } ?: "")
                            }
                            clipboard.setText(AnnotatedString(text))
                        },
                        enabled = entries.isNotEmpty()
                    ) { Icon(Icons.Default.ContentCopy, "Copy all") }
                    IconButton(onClick = onClear, enabled = entries.isNotEmpty()) {
                        Icon(Icons.Default.DeleteSweep, "Clear")
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            rateLimit?.let { rl ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text("GitHub API rate limit", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${rl.remaining} / ${rl.limit} requests left • resets in ${TimeUtil.resetIn(rl.resetEpochSec)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (rl.remaining < 50) StatusColors.warning else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (entries.isEmpty()) {
                EmptyState("Nothing yet. Every commit, download and error will be listed here with full details.")
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(entries, key = { it.id }) { entry ->
                        ActivityRow(entry, onShowError = onShowError, onOpenUrl = { openUrl(context, it) })
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityRow(entry: ActivityEntry, onShowError: (AppError) -> Unit, onOpenUrl: (String) -> Unit) {
    val isError = entry.kind == ActivityKind.ERROR
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (entry.error != null) Modifier.clickable { onShowError(entry.error) } else Modifier),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            Icon(
                imageVector = when (entry.kind) {
                    ActivityKind.SUCCESS -> Icons.Default.CheckCircle
                    ActivityKind.ERROR -> Icons.Default.Error
                    ActivityKind.INFO -> Icons.Default.Info
                },
                contentDescription = null,
                tint = when (entry.kind) {
                    ActivityKind.SUCCESS -> StatusColors.success
                    ActivityKind.ERROR -> StatusColors.failure
                    ActivityKind.INFO -> StatusColors.neutral
                },
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(entry.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                entry.detail?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (isError) 4 else 6,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    buildString {
                        append(TimeUtil.clock(entry.timeMillis))
                        entry.repo?.let { append(" • ").append(it) }
                        entry.branch?.let { append("@").append(it) }
                        entry.commitSha?.let { append(" • ").append(it.take(7)) }
                        if (isError) append(" • tap for details")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            entry.url?.let { url ->
                IconButton(onClick = { onOpenUrl(url) }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, "Open on GitHub", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

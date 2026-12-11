package com.gituploader.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import com.gituploader.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gituploader.app.data.LineMatch
import com.gituploader.app.ui.AppUiState
import com.gituploader.app.ui.MainViewModel
import com.gituploader.app.ui.SearchMode
import com.gituploader.app.ui.components.EmptyState
import com.gituploader.app.ui.components.SmallBadge
import com.gituploader.app.ui.components.StatusColors
import com.gituploader.app.util.formatFileSize

@Composable
fun SearchTabContent(
    state: AppUiState,
    viewModel: MainViewModel,
    onOpenFile: (String, Int?) -> Unit
) {
    val search = state.search
    val opts = search.options
    var showFilters by remember { mutableStateOf(false) }
    var confirmReplace by remember { mutableStateOf(false) }
    val busy = search.searching || search.loadingSnapshot || search.applying

    // File-name search is "live": results update shortly after you stop typing.
    LaunchedEffect(opts.query, opts.scopePath, search.mode) {
        if (search.mode == SearchMode.FILES && opts.query.isNotBlank()) {
            delay(350)
            viewModel.runSearch()
        }
    }

    Column(Modifier.fillMaxSize()) {
        // ---- Query area ----
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = search.mode == SearchMode.CONTENT,
                    onClick = { viewModel.setSearchMode(SearchMode.CONTENT) },
                    label = { Text("In files") }
                )
                FilterChip(
                    selected = search.mode == SearchMode.FILES,
                    onClick = { viewModel.setSearchMode(SearchMode.FILES) },
                    label = { Text("File names") }
                )
            }

            OutlinedTextField(
                value = opts.query,
                onValueChange = { v -> viewModel.updateSearchOptions { it.copy(query = v) } },
                placeholder = { Text(if (search.mode == SearchMode.FILES) "Name or glob, e.g. *.xml" else "Search text") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = {
                    if (opts.query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.updateSearchOptions { it.copy(query = "") } }) {
                            Icon(Icons.Default.Clear, "Clear")
                        }
                    }
                },
                isError = search.queryError != null,
                supportingText = if (search.queryError != null) {
                    { Text(search.queryError) }
                } else null,
                singleLine = !opts.multiline,
                maxLines = if (opts.multiline) 6 else 1,
                minLines = if (opts.multiline) 3 else 1,
                keyboardOptions = KeyboardOptions(imeAction = if (opts.multiline) ImeAction.Default else ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { viewModel.runSearch() }),
                modifier = Modifier.fillMaxWidth()
            )

            if (search.mode == SearchMode.CONTENT) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = opts.caseSensitive,
                        onClick = { viewModel.updateSearchOptions { it.copy(caseSensitive = !it.caseSensitive) } },
                        label = { Text("Aa  Match case") }
                    )
                    FilterChip(
                        selected = opts.wholeWord,
                        onClick = { viewModel.updateSearchOptions { it.copy(wholeWord = !it.wholeWord) } },
                        label = { Text("Whole word") }
                    )
                    FilterChip(
                        selected = opts.useRegex,
                        onClick = { viewModel.updateSearchOptions { it.copy(useRegex = !it.useRegex) } },
                        label = { Text(".*  Regex") }
                    )
                    FilterChip(
                        selected = opts.multiline,
                        onClick = { viewModel.updateSearchOptions { it.copy(multiline = !it.multiline) } },
                        label = { Text("⏎  Multiline") }
                    )
                    if (opts.useRegex) FilterChip(
                        selected = opts.dotAll,
                        onClick = { viewModel.updateSearchOptions { it.copy(dotAll = !it.dotAll) } },
                        label = { Text(". = any (incl. newline)") }
                    )
                    androidx.compose.material3.AssistChip(onClick = { viewModel.findTodos() }, label = { Text("☑ TODO / FIXME") })
                    FilterChip(
                        selected = opts.replaceMode,
                        onClick = { viewModel.updateSearchOptions { it.copy(replaceMode = !it.replaceMode) } },
                        leadingIcon = { Icon(Icons.Default.FindReplace, null, Modifier.size(16.dp)) },
                        label = { Text("Replace") }
                    )
                    FilterChip(
                        selected = showFilters || opts.include.isNotBlank() || opts.exclude.isNotBlank(),
                        onClick = { showFilters = !showFilters },
                        leadingIcon = { Icon(Icons.Default.Tune, null, Modifier.size(16.dp)) },
                        label = { Text("Filters") }
                    )
                }

                if (opts.replaceMode) {
                    OutlinedTextField(
                        value = opts.replacement,
                        onValueChange = { v -> viewModel.updateSearchOptions { it.copy(replacement = v) } },
                        placeholder = { Text("Replace with (empty = delete matches)") },
                        supportingText = if (opts.useRegex) {
                            { Text("Use \$1, \$2 … for groups, \\n for a new line") }
                        } else null,
                        singleLine = !opts.multiline,
                        maxLines = if (opts.multiline) 6 else 1,
                        minLines = if (opts.multiline) 3 else 1,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (showFilters || opts.include.isNotBlank() || opts.exclude.isNotBlank()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = opts.include,
                            onValueChange = { v -> viewModel.updateSearchOptions { it.copy(include = v) } },
                            label = { Text("Include") },
                            placeholder = { Text("*.kt, *.xml") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = opts.exclude,
                            onValueChange = { v -> viewModel.updateSearchOptions { it.copy(exclude = v) } },
                            label = { Text("Exclude") },
                            placeholder = { Text("*.min.js") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (opts.scopePath.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SmallBadge("Only in /${opts.scopePath}")
                    IconButton(onClick = { viewModel.updateSearchOptions { it.copy(scopePath = "") } }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Clear, "Search whole repository", Modifier.size(16.dp))
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { viewModel.runSearch() },
                    enabled = !search.loadingSnapshot && !search.applying && opts.query.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Search, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (search.searching) "Searching…" else "Search")
                }
                if (busy && !search.applying) {
                    OutlinedButton(onClick = { viewModel.cancelSearch() }) { Text("Cancel") }
                }
            }
        }

        if (search.loadingSnapshot) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(
                    "Downloading repository to search it… ${search.loadedFiles} files",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
        if (search.applying) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(
                    search.applyProgress ?: "Committing…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }

        search.snapshot?.let { info ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Indexed ${info.textFiles} text files @ ${info.shortSha}" +
                        (if (info.skippedBinary + info.skippedLarge > 0)
                            " • skipped ${info.skippedBinary} binary, ${info.skippedLarge} large" else ""),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 2
                )
                IconButton(onClick = { viewModel.reloadSearchIndex() }, enabled = !busy, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Refresh, "Re-download index", Modifier.size(18.dp))
                }
            }
        }

        // ---- Results ----
        when {
            search.mode == SearchMode.FILES -> FileNameResults(state) { onOpenFile(it, null) }
            !search.hasSearched && !busy -> EmptyState(
                "Search every text file in '${state.selectedBranch}' — even regular expressions — " +
                    "and replace across many files in one commit."
            )
            search.hasSearched && search.results.isEmpty() && !busy -> EmptyState(
                "No matches found in ${search.searchedFiles} files."
            )
            else -> ContentResults(
                state = state,
                viewModel = viewModel,
                onOpenFile = onOpenFile,
                onReplaceClick = { confirmReplace = true }
            )
        }
    }

    if (confirmReplace) {
        val selectedCount = search.results.count { it.path in search.selectedForReplace }
        val occurrences = search.results.filter { it.path in search.selectedForReplace }.sumOf { it.totalMatches }
        var message by remember {
            mutableStateOf("Replace '${opts.query.take(30)}' with '${opts.replacement.take(30)}'")
        }
        AlertDialog(
            onDismissRequest = { confirmReplace = false },
            title = { Text("Replace in $selectedCount file(s)?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "About $occurrences occurrence(s) of \"${opts.query}\" will be replaced with " +
                            "\"${opts.replacement}\" on branch '${state.selectedBranch}' in a single commit.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = message,
                        onValueChange = { message = it },
                        label = { Text("Commit message") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { confirmReplace = false; viewModel.applyReplace(message) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Replace & commit") }
            },
            dismissButton = { TextButton(onClick = { confirmReplace = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun FileNameResults(state: AppUiState, onOpenFile: (String) -> Unit) {
    val search = state.search
    when {
        search.loadingSnapshot || search.searching -> Unit
        !search.hasSearched -> EmptyState("Type part of a file name or a glob pattern like *.xml and press Search.")
        search.fileHits.isEmpty() -> EmptyState("No files match.")
        else -> LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item {
                Text(
                    "${search.fileHits.size} file(s)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(search.fileHits, key = { it.path }) { hit ->
                Card(
                    Modifier.fillMaxWidth().clickable { onOpenFile(hit.path) },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Description, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(hit.path.substringAfterLast('/'), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                hit.path.substringBeforeLast('/', "/"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(formatFileSize(hit.size), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun ContentResults(
    state: AppUiState,
    viewModel: MainViewModel,
    onOpenFile: (String, Int?) -> Unit,
    onReplaceClick: () -> Unit
) {
    val search = state.search
    val opts = search.options
    if (search.results.isEmpty()) return
    val selectedCount = search.results.count { it.path in search.selectedForReplace }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "${search.totalMatches} match(es) in ${search.totalFiles} file(s)" +
                    if (search.truncated) " (first ${search.results.size} shown)" else "",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            if (opts.replaceMode) {
                TextButton(onClick = { viewModel.setAllReplaceSelected(selectedCount != search.results.size) }) {
                    Text(if (selectedCount == search.results.size) "None" else "All")
                }
            }
        }
        if (opts.replaceMode) {
            Button(
                onClick = onReplaceClick,
                enabled = selectedCount > 0 && !search.applying,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
            ) {
                Icon(Icons.Default.FindReplace, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Replace in $selectedCount file(s)…")
            }
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            search.results.forEach { fm ->
                item(key = "file:${fm.path}") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onOpenFile(fm.path, null) }
                            .padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (opts.replaceMode) {
                            Checkbox(
                                checked = fm.path in search.selectedForReplace,
                                onCheckedChange = { viewModel.toggleReplaceSelection(fm.path) },
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Icon(Icons.Default.Description, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            fm.path,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(6.dp))
                        SmallBadge("${fm.totalMatches}")
                    }
                }
                items(fm.lines, key = { "line:${fm.path}:${it.lineNumber}" }) { line ->
                    MatchLine(line, onClick = { onOpenFile(fm.path, line.lineNumber) })
                }
                if (fm.totalMatches > fm.lines.sumOf { it.matchCount }) {
                    item(key = "more:${fm.path}") {
                        Text(
                            "… more matches in this file",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 12.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MatchLine(line: LineMatch, onClick: () -> Unit) {
    val hi = Color(0x66D29922)
    val text = remember(line) {
        buildAnnotatedString {
            append(line.line)
            val s = line.start.coerceIn(0, line.line.length)
            val e = line.end.coerceIn(s, line.line.length)
            if (e > s) addStyle(SpanStyle(background = hi, fontWeight = FontWeight.Bold), s, e)
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 12.dp, top = 2.dp, bottom = 2.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                "${line.lineNumber}",
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(38.dp)
            )
            Text(
                text,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                maxLines = 8,
                overflow = TextOverflow.Ellipsis
            )
        }
        line.replaced?.let { replaced ->
            Row(verticalAlignment = Alignment.Top) {
                Text("→", fontSize = 11.sp, color = StatusColors.success, modifier = Modifier.width(38.dp))
                Text(
                    replaced,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = StatusColors.success,
                    maxLines = 8,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

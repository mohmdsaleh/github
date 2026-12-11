package com.gituploader.app.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Commit
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import com.gituploader.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gituploader.app.data.CommitBrief
import com.gituploader.app.data.GitHubRepo
import com.gituploader.app.ui.AppUiState
import com.gituploader.app.ui.components.SmallBadge
import com.gituploader.app.ui.components.StatusColors
import com.gituploader.app.ui.components.openUrl
import com.gituploader.app.util.TimeUtil
import com.gituploader.app.util.formatFileSize

private val repoSorts = listOf(
    "commit" to "Last commit",
    "name_asc" to "Name (A → Z)",
    "name_desc" to "Name (Z → A)",
    "stars" to "Most stars",
    "forks" to "Most forks",
    "created" to "Newest created",
    "size" to "Largest",
    "issues" to "Most open issues"
)

private val repoFilters = listOf(
    "all" to "All", "fav" to "★ Favorites", "public" to "Public", "private" to "Private", "forks" to "Forks", "archived" to "Archived"
)

fun languageColor(name: String?): Color = when (name) {
    null, "" -> Color(0xFF8B949E)
    "Kotlin" -> Color(0xFFA97BFF); "Java" -> Color(0xFFB07219); "JavaScript" -> Color(0xFFF1E05A)
    "TypeScript" -> Color(0xFF3178C6); "Python" -> Color(0xFF3572A5); "C++" -> Color(0xFFF34B7D)
    "C" -> Color(0xFF555555); "C#" -> Color(0xFF178600); "Go" -> Color(0xFF00ADD8); "Rust" -> Color(0xFFDEA584)
    "Swift" -> Color(0xFFF05138); "PHP" -> Color(0xFF4F5D95); "Dart" -> Color(0xFF00B4AB); "HTML" -> Color(0xFFE34C26)
    "CSS" -> Color(0xFF563D7C); "Shell" -> Color(0xFF89E051); "Ruby" -> Color(0xFF701516); "Vue" -> Color(0xFF41B883)
    else -> Color(0xFF000000 or (name.hashCode().toLong() and 0xFFFFFF)).copy(alpha = 1f)
}

/** Newest known activity of a repository: its last commit, else the last push. */
private fun activityDate(repo: GitHubRepo, commits: Map<String, CommitBrief>): String =
    commits[repo.fullName]?.date ?: repo.pushedAt ?: repo.updatedAt.orEmpty()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepoListScreen(
    state: AppUiState,
    onSelectRepo: (GitHubRepo) -> Unit,
    onCreateRepo: (name: String, description: String, isPrivate: Boolean, autoInit: Boolean) -> Unit,
    onDeleteRepo: (GitHubRepo) -> Unit,
    onSetVisibility: (GitHubRepo, Boolean) -> Unit = { _, _ -> },
    onRenameRepo: (GitHubRepo, String) -> Unit = { _, _ -> },
    onRefresh: () -> Unit,
    onOpenActivity: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenNotifications: () -> Unit,
    onScopeChange: (String) -> Unit,
    onSaveOffline: (GitHubRepo) -> Unit,
    onRemoveOffline: (String, String) -> Unit,
    onSortChange: (String) -> Unit,
    onFilterChange: (String) -> Unit,
    onToggleFavorite: (Long) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var searchQuery by remember { mutableStateOf("") }
    var languageFilter by remember { mutableStateOf<String?>(null) }
    var showSort by remember { mutableStateOf(false) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var repoToDelete by remember { mutableStateOf<GitHubRepo?>(null) }
    var repoVisibility by remember { mutableStateOf<GitHubRepo?>(null) }
    var repoRename by remember { mutableStateOf<GitHubRepo?>(null) }
    val sort = state.appSettings.repoSort
    val filter = state.appSettings.repoFilter
    val favorites = state.appSettings.favorites

    val languages = remember(state.repos) {
        state.repos.mapNotNull { it.language }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(8).map { it.key }
    }
    val filtered = remember(state.repos, searchQuery, filter, sort, languageFilter, favorites, state.repoCommits) {
        val q = searchQuery.trim().lowercase()
        val base = state.repos.filter { r ->
            val vis = when (filter) {
                "fav" -> r.id in favorites
                "public" -> !r.private
                "private" -> r.private
                "forks" -> r.fork
                "archived" -> r.archived
                else -> true
            }
            vis && (languageFilter == null || r.language == languageFilter) &&
                (q.isEmpty() || r.name.lowercase().contains(q) || r.fullName.lowercase().contains(q) || r.description?.lowercase()?.contains(q) == true)
        }
        val sorted = when (sort) {
            "name_asc" -> base.sortedBy { it.name.lowercase() }
            "name_desc" -> base.sortedByDescending { it.name.lowercase() }
            "stars" -> base.sortedByDescending { it.stargazersCount }
            "forks" -> base.sortedByDescending { it.forksCount }
            "created" -> base.sortedByDescending { it.createdAt.orEmpty() }
            "size" -> base.sortedByDescending { it.size }
            "issues" -> base.sortedByDescending { it.openIssuesCount }
            else -> base.sortedByDescending { activityDate(it, state.repoCommits) }
        }
        if (filter == "all" && favorites.isNotEmpty()) sorted.sortedBy { if (it.id in favorites) 0 else 1 } else sorted
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Repositories", fontWeight = FontWeight.Bold)
                        state.user?.let {
                            Text(
                                text = "@${it.login} • ${state.repos.size} repos",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onOpenNotifications) {
                        androidx.compose.material3.BadgedBox(badge = { if (state.notifications.unread > 0) androidx.compose.material3.Badge { Text("${state.notifications.unread}") } }) {
                            Icon(Icons.Default.Notifications, contentDescription = "Notifications")
                        }
                    }
                    IconButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, contentDescription = "Refresh") }
                    IconButton(onClick = onOpenActivity) {
                        androidx.compose.material3.BadgedBox(badge = { if (state.unreadErrors > 0) androidx.compose.material3.Badge { Text("${state.unreadErrors}") } }) {
                            Icon(Icons.Default.History, contentDescription = "Activity & errors")
                        }
                    }
                    IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, contentDescription = "Settings") }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreateDialog = true },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("New Repo") }
            )
        }
    ) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding)) {
            state.download?.let { androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth()); Text(it.label, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.labelMedium) }
            if (state.offlineSession) Text("Offline — showing saved repositories. Pull to refresh when you are back online.", Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium, color = StatusColors.warning)
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search repositories…") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            )
            if (state.orgs.isNotEmpty()) Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(selected = state.repoScope.isEmpty(), onClick = { onScopeChange("") }, label = { Text("👤 ${state.user?.login ?: "Me"}") })
                state.orgs.forEach { o -> FilterChip(selected = state.repoScope == o.login, onClick = { onScopeChange(o.login) }, label = { Text("🏢 ${o.login}") }) }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                repoFilters.forEach { (k, l) -> FilterChip(selected = filter == k, onClick = { onFilterChange(k) }, label = { Text(l) }) }
            }
            if (languages.isNotEmpty()) Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                languages.forEach { lang ->
                    FilterChip(
                        selected = languageFilter == lang,
                        onClick = { languageFilter = if (languageFilter == lang) null else lang },
                        leadingIcon = { Box(Modifier.size(9.dp).background(languageColor(lang), RoundedCornerShape(50))) },
                        label = { Text(lang) }
                    )
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${filtered.size} repositories", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                Box {
                    TextButton(onClick = { showSort = true }) {
                        Text("Sort: ${repoSorts.firstOrNull { it.first == sort }?.second ?: "Last commit"}", fontSize = 13.sp)
                        Icon(Icons.Default.ArrowDropDown, null)
                    }
                    DropdownMenu(expanded = showSort, onDismissRequest = { showSort = false }) {
                        repoSorts.forEach { (k, l) ->
                            DropdownMenuItem(
                                text = { Text(l, fontWeight = if (k == sort) FontWeight.Bold else FontWeight.Normal) },
                                trailingIcon = { if (k == sort) Icon(Icons.Default.Check, null, Modifier.size(18.dp)) },
                                onClick = { showSort = false; onSortChange(k) }
                            )
                        }
                    }
                }
            }

            PullToRefreshBox(isRefreshing = state.isLoading && state.repos.isNotEmpty(), onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
                if (state.isLoading && state.repos.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                } else if (filtered.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            if (state.repos.isEmpty()) "No repositories yet. Create one with the button below." else "No matching repositories.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(filtered, key = { it.id }) { repo ->
                            RepoCard(
                                repo = repo,
                                offline = state.offlineList.firstOrNull { it.repo.fullName == repo.fullName },
                                onSaveOffline = { onSaveOffline(repo) },
                                onRemoveOffline = { m -> onRemoveOffline(repo.fullName, m) },
                                commit = state.repoCommits[repo.fullName],
                                favorite = repo.id in favorites,
                                onClick = { onSelectRepo(repo) },
                                onToggleFavorite = { onToggleFavorite(repo.id) },
                                onOpenWeb = { openUrl(context, repo.htmlUrl ?: "https://github.com/${repo.fullName}") },
                                onCopyUrl = { clipboard.setText(AnnotatedString("https://github.com/${repo.fullName}.git")) },
                                onRequestDelete = { repoToDelete = repo },
                                onRequestVisibility = { repoVisibility = repo },
                                onRequestRename = { repoRename = repo }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var repoName by remember { mutableStateOf("") }
        var repoDesc by remember { mutableStateOf("") }
        var isPrivate by remember { mutableStateOf(false) }
        var autoInit by remember { mutableStateOf(true) }

        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create New Repository") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = repoName,
                        onValueChange = { repoName = it },
                        label = { Text("Repository Name") },
                        placeholder = { Text("my-awesome-project") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = repoDesc,
                        onValueChange = { repoDesc = it },
                        label = { Text("Description (optional)") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Private Repository")
                        Switch(checked = isPrivate, onCheckedChange = { isPrivate = it })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Initialize with README")
                        Switch(checked = autoInit, onCheckedChange = { autoInit = it })
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCreateDialog = false
                        onCreateRepo(repoName, repoDesc, isPrivate, autoInit)
                    },
                    enabled = repoName.isNotBlank()
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    repoVisibility?.let { repo ->
        com.gituploader.app.ui.screens.ConfirmByNameDialog(
            title = if (repo.private) "Make '${repo.name}' public?" else "Make '${repo.name}' private?",
            message = if (repo.private) "Everyone on the internet will be able to see the code and its history. Make sure it contains no secrets." else "Only you and its collaborators will be able to see it. Stars and watchers may be lost.",
            repoName = repo.name, confirmLabel = if (repo.private) "Make public" else "Make private",
            onConfirm = { repoVisibility = null; onSetVisibility(repo, !repo.private) }, onDismiss = { repoVisibility = null }
        )
    }
    repoRename?.let { repo ->
        com.gituploader.app.ui.screens.TextInputDialog("Rename repository", "New name", repo.name, "Rename", { repoRename = null; onRenameRepo(repo, it) }, { repoRename = null })
    }
    repoToDelete?.let { repo ->
        var confirmInput by remember(repo.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { repoToDelete = null },
            title = { Text("Delete Repository Permanently") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "This will permanently delete '${repo.fullName}' and all its contents. This action cannot be undone.",
                        color = MaterialTheme.colorScheme.error
                    )
                    Text(
                        text = "Type '${repo.name}' to confirm:",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = confirmInput,
                        onValueChange = { confirmInput = it },
                        placeholder = { Text(repo.name) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = repo
                        repoToDelete = null
                        onDeleteRepo(target)
                    },
                    enabled = confirmInput.trim() == repo.name,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete Forever")
                }
            },
            dismissButton = {
                TextButton(onClick = { repoToDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}
@Composable
private fun RepoCard(
    repo: GitHubRepo,
    offline: com.gituploader.app.data.OfflineMeta?,
    onSaveOffline: () -> Unit,
    onRemoveOffline: (String) -> Unit,
    commit: CommitBrief?,
    favorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenWeb: () -> Unit,
    onCopyUrl: () -> Unit,
    onRequestDelete: () -> Unit,
    onRequestVisibility: () -> Unit,
    onRequestRename: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (repo.private) Icons.Default.Lock else Icons.Default.Public, null, Modifier.size(18.dp),
                    tint = if (repo.private) StatusColors.warning else MaterialTheme.colorScheme.secondary
                )
                Spacer(Modifier.width(8.dp))
                // Name + badges take all remaining width, so the star and the menu always sit at the card's end.
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(repo.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (repo.fork) { Spacer(Modifier.width(6.dp)); SmallBadge("fork", StatusColors.neutral) }
                    if (repo.archived) { Spacer(Modifier.width(6.dp)); SmallBadge("archived", StatusColors.warning) }
                }
                IconButton(onClick = onToggleFavorite, modifier = Modifier.size(38.dp)) {
                    Icon(if (favorite) Icons.Default.Star else Icons.Default.StarBorder, if (favorite) "Remove favorite" else "Add favorite", tint = if (favorite) Color(0xFFE3B341) else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                }
                Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.size(38.dp)) { Icon(Icons.Default.MoreVert, "More", Modifier.size(20.dp)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Open on GitHub") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, null) }, onClick = { menu = false; onOpenWeb() })
                        DropdownMenuItem(text = { Text(if (offline != null) "Update offline copy" else "Save for offline use") }, leadingIcon = { Icon(Icons.Default.Download, null) }, onClick = { menu = false; onSaveOffline() })
                        if (offline != null) DropdownMenuItem(text = { Text("Remove offline copy") }, onClick = { menu = false; onRemoveOffline(offline.branch) })
                        DropdownMenuItem(text = { Text("Copy clone URL") }, leadingIcon = { Icon(Icons.Default.ContentCopy, null) }, onClick = { menu = false; onCopyUrl() })
                        DropdownMenuItem(text = { Text(if (repo.private) "Make public…" else "Make private…") }, leadingIcon = { Icon(if (repo.private) Icons.Default.Public else Icons.Default.Lock, null) }, onClick = { menu = false; onRequestVisibility() })
                        DropdownMenuItem(text = { Text("Rename…") }, leadingIcon = { Icon(Icons.Default.Edit, null) }, onClick = { menu = false; onRequestRename() })
                        DropdownMenuItem(text = { Text("Delete repository…", color = MaterialTheme.colorScheme.error) }, leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) }, onClick = { menu = false; onRequestDelete() })
                    }
                }
            }
            Column(Modifier.padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!repo.description.isNullOrBlank()) {
                    Text(repo.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                // last commit, like the GitHub repository header
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Commit, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(6.dp))
                    if (commit != null) {
                        Column {
                            Text(commit.message.ifBlank { "(no message)" }, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(commit.author, TimeUtil.relative(commit.date).ifEmpty { null }, commit.sha.take(7)).joinToString(" • "),
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Text(
                            "Updated " + TimeUtil.relative(repo.pushedAt ?: repo.updatedAt).ifEmpty { "recently" },
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!repo.language.isNullOrBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(languageColor(repo.language), RoundedCornerShape(50)))
                        Spacer(Modifier.width(4.dp))
                        Text(repo.language, style = MaterialTheme.typography.labelSmall)
                    }
                    if (repo.stargazersCount > 0) Text("★ ${repo.stargazersCount}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (repo.forksCount > 0) Text("⑂ ${repo.forksCount}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (repo.openIssuesCount > 0) Text("◎ ${repo.openIssuesCount}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(repo.defaultBranch, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    if (offline != null) Text("⬇ offline ${TimeUtil.relative(java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date(offline.savedAt)))}", style = MaterialTheme.typography.labelSmall, color = StatusColors.success)
                    if (repo.size > 0) Text(formatFileSize(repo.size * 1024), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

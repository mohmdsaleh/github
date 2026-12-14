package com.gituploader.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gituploader.app.data.GitHubContentItem
import com.gituploader.app.data.StagedUploadItem
import com.gituploader.app.ui.ActivityKind
import com.gituploader.app.ui.AppUiState
import com.gituploader.app.ui.MainViewModel
import com.gituploader.app.ui.components.EmptyState
import com.gituploader.app.ui.components.openUrl
import com.gituploader.app.util.formatFileSize
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.icons.filled.AccountTree as AccountTreeIcon
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Commit
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import com.gituploader.app.ui.RepoTab
import com.gituploader.app.data.CommitBrief
import com.gituploader.app.ui.editor.EditorThemes
import com.gituploader.app.util.TimeUtil
import com.gituploader.app.ui.editor.directoryListing
import com.gituploader.app.ui.editor.effectiveTree

private data class NavItem(val tab: Int, val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

private val navItems = listOf(
    NavItem(RepoTab.FILES, "Files", Icons.Default.Folder),
    NavItem(RepoTab.EDITOR, "Editor", Icons.Default.Code),
    NavItem(RepoTab.SEARCH, "Search", Icons.Default.Search),
    NavItem(RepoTab.CHANGES, "Changes", Icons.Default.Commit),
    NavItem(RepoTab.GITHUB, "GitHub", Icons.Default.AccountTree),
    NavItem(RepoTab.ACTIONS, "Actions", Icons.Default.PlayCircle)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepoBrowserScreen(
    state: AppUiState,
    viewModel: MainViewModel
) {
    val repo = state.selectedRepo ?: return
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val selectedTab = state.repoTab
    var showBranchMenu by remember { mutableStateOf(false) }
    var showOverflow by remember { mutableStateOf(false) }
    var showNewBranchDialog by remember { mutableStateOf(false) }
    var showDeleteBranchDialog by remember { mutableStateOf(false) }
    var showNewItemDialog by remember { mutableStateOf(false) }
    var showQuickOpen by remember { mutableStateOf(false) }
    var showPalette by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var zen by remember { mutableStateOf(false) }
    com.gituploader.app.ui.components.ImmersiveMode(zen)
    var itemsToDelete by remember { mutableStateOf<List<GitHubContentItem>?>(null) }

    val inSelectionMode = state.selectedPaths.isNotEmpty()
    val errorCount = state.unreadErrors
    val palette = EditorThemes.resolve(state.settings.theme, isSystemInDarkTheme())
    val dirtyCount = viewModel.workspace.changeCount
    val openTabs = viewModel.workspace.docs.size

    val effTree = effectiveTree(state.explorer.entries, viewModel.workspace.pending, viewModel.workspace.docs)
    val listing = if (state.explorer.loaded) directoryListing(state.currentPath, effTree) else state.contents

    val filesPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.stageFiles(uris)
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) viewModel.stageFolder(treeUri)
    }

    val zipPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> viewModel.stageZip(uri) }

    BackHandler {
        when {
            zen -> zen = false
            inSelectionMode -> viewModel.clearSelection()
            selectedTab != RepoTab.FILES -> viewModel.setRepoTab(RepoTab.FILES)
            !viewModel.navigateUp() -> viewModel.closeRepository()
        }
    }

    // ---- Full-screen detail views (they sit on top of the tabs) ----
    state.commitDetail?.let { detail ->
        CommitDetailScreen(
            detail = detail,
            onClose = { viewModel.closeCommit() },
            onOpenCommit = { viewModel.openCommit(it) },
            onRevert = { viewModel.stageRevert(it) },
            onCherryPick = { viewModel.stageCherryPick(it) },
            onRestore = { path, ref -> viewModel.stageRestore(path, ref) },
            onOpenFile = { viewModel.closeCommit(); viewModel.openDoc(it) },
            onOpenRun = { run ->
                viewModel.closeCommit()
                viewModel.setRepoTab(RepoTab.ACTIONS)
                viewModel.openRun(run)
            },
            onShowHistory = { path ->
                viewModel.closeCommit()
                viewModel.showHistoryFor(path)
            }
        )
        return
    }
    state.blame?.let { BlameScreen(it, viewModel); return }
    state.conflicts?.let { ConflictResolverScreen(it, viewModel); return }
    state.compare?.let { CompareScreen(it, viewModel); return }
    state.prDetail?.let { PullDetailScreen(it, viewModel); return }
    state.issueDetail?.let { IssueDetailScreen(it, viewModel); return }
    state.actions.detail?.let { detail ->
        RunDetailScreen(
            detail = detail,
            downloadingArtifactId = state.actions.downloadingArtifactId,
            onClose = { viewModel.closeRun() },
            onRefresh = { viewModel.refreshActionsSilently() },
            onOpenCommit = { viewModel.openCommit(it) },
            onLoadJobLog = { viewModel.loadJobDiagnostics(it) },
            onCancel = { viewModel.cancelRun(detail.run.id) },
            onRerunAll = { viewModel.rerunWorkflow(detail.run.id) },
            onRerunFailed = { viewModel.rerunFailedJobs(detail.run.id) },
            onCompareGood = { viewModel.compareWithLastGood(detail.run) },
            onDelete = { viewModel.deleteRun(detail.run.id) },
            onDownloadLogs = { viewModel.downloadRunLogs(detail.run.id) },
            onDownloadArtifact = { viewModel.downloadArtifact(it) },
            onInstallArtifact = { viewModel.installArtifact(it) },
            onSaveLog = { name, text -> viewModel.saveTextToDownloads(name, text) }
        )
        state.actions.compare?.let { BuildCompareDialog(it) { viewModel.closeBuildCompare() } }
        ActionsAutoRefresh(state, viewModel)
        return
    }

    // While the keyboard is open it needs the room: hide the bottom bar and let the content follow the keyboard.
    val typing = com.gituploader.app.ui.components.rememberImeVisible()
    Scaffold(
        contentWindowInsets = if (typing) WindowInsets.systemBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top) else androidx.compose.material3.ScaffoldDefaults.contentWindowInsets,
        topBar = {
            if (zen) return@Scaffold
            if (inSelectionMode) {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { viewModel.clearSelection() }) {
                            Icon(Icons.Default.Close, contentDescription = "Cancel Selection")
                        }
                    },
                    title = { Text("${state.selectedPaths.size} selected", fontWeight = FontWeight.Bold) },
                    actions = {
                        IconButton(onClick = { viewModel.selectAllItems() }) {
                            Icon(Icons.Default.SelectAll, contentDescription = "Select all")
                        }
                        IconButton(onClick = {
                            viewModel.downloadItems(listing.filter { it.path in state.selectedPaths })
                        }) {
                            Icon(Icons.Default.Download, contentDescription = "Download selected")
                        }
                        IconButton(onClick = {
                            viewModel.requestMoveItems(listing.filter { it.path in state.selectedPaths })
                        }) {
                            Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = "Move Selected")
                        }
                        IconButton(onClick = {
                            itemsToDelete = listing.filter { it.path in state.selectedPaths }
                        }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete Selected", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                )
            } else {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = {
                            if (selectedTab != RepoTab.FILES) viewModel.setRepoTab(RepoTab.FILES)
                            else if (!viewModel.navigateUp()) viewModel.closeRepository()
                        }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    title = {
                        Column {
                            Text(text = repo.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
                            Text(
                                text = "branch: ${state.selectedBranch}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { showQuickOpen = true }) {
                            Icon(Icons.Default.Search, contentDescription = "Quick open (Ctrl+P)")
                        }
                        if (selectedTab == RepoTab.FILES) {
                            IconButton(onClick = { showNewItemDialog = true }) {
                                Icon(Icons.Default.Add, contentDescription = "New File or Folder")
                            }
                        }
                        Box {
                            IconButton(onClick = { showBranchMenu = true }) {
                                Icon(Icons.Default.AccountTree, contentDescription = "Branches")
                            }
                            DropdownMenu(expanded = showBranchMenu, onDismissRequest = { showBranchMenu = false }) {
                                state.branches.forEach { branch ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = branch.name + if (branch.protected) "  🔒" else "",
                                                fontWeight = if (branch.name == state.selectedBranch) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        onClick = {
                                            showBranchMenu = false
                                            viewModel.switchBranch(branch.name)
                                        }
                                    )
                                }
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("+ New Branch", color = MaterialTheme.colorScheme.primary) },
                                    onClick = { showBranchMenu = false; showNewBranchDialog = true }
                                )
                                if (state.branches.size > 1) {
                                    DropdownMenuItem(
                                        text = { Text("Delete a branch…", color = MaterialTheme.colorScheme.error) },
                                        onClick = { showBranchMenu = false; showDeleteBranchDialog = true }
                                    )
                                }
                            }
                        }
                        IconButton(onClick = {
                            when (selectedTab) {
                                RepoTab.GITHUB -> viewModel.refreshGithub()
                                RepoTab.ACTIONS -> viewModel.loadWorkflowRuns()
                                else -> { viewModel.refreshCurrentPath(); viewModel.loadExplorer(force = true) }
                            }
                        }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                        }
                        Box {
                            BadgedBox(badge = { if (errorCount > 0) Badge { Text("$errorCount") } }) {
                                IconButton(onClick = { showOverflow = true }) {
                                    Icon(Icons.Default.MoreVert, contentDescription = "More")
                                }
                            }
                            DropdownMenu(expanded = showOverflow, onDismissRequest = { showOverflow = false }) {
                                DropdownMenuItem(
                                    text = { Text("Command palette…") },
                                    onClick = { showOverflow = false; showPalette = true }
                                )
                                DropdownMenuItem(
                                    text = { Text("Editor settings & themes…") },
                                    onClick = { showOverflow = false; showSettings = true }
                                )
                                DropdownMenuItem(
                                    text = { Text("Save this branch for offline use") },
                                    onClick = { showOverflow = false; viewModel.saveOffline(repo, state.selectedBranch) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Download repository (.zip)") },
                                    leadingIcon = { Icon(Icons.Default.Download, null) },
                                    onClick = { showOverflow = false; viewModel.downloadRepoZip() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Activity & errors" + if (errorCount > 0) " ($errorCount)" else "") },
                                    leadingIcon = { Icon(Icons.Default.History, null) },
                                    onClick = { showOverflow = false; viewModel.openActivityLog() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Open on GitHub") },
                                    onClick = {
                                        showOverflow = false
                                        openUrl(context, repo.htmlUrl ?: "https://github.com/${repo.fullName}")
                                    }
                                )
                            }
                        }
                    }
                )
            }
        },
        bottomBar = {
            if (!zen && !inSelectionMode && !typing) {
                NavigationBar {
                    navItems.forEach { item ->
                        NavigationBarItem(
                            selected = selectedTab == item.tab,
                            onClick = { viewModel.setRepoTab(item.tab) },
                            icon = {
                                val count = when (item.tab) {
                                    RepoTab.EDITOR -> openTabs
                                    RepoTab.CHANGES -> dirtyCount
                                    else -> 0
                                }
                                BadgedBox(badge = { if (count > 0) Badge { Text("$count") } }) {
                                    Icon(item.icon, contentDescription = item.label, modifier = Modifier.size(22.dp))
                                }
                            },
                            label = { Text(item.label, fontSize = androidx.compose.ui.unit.TextUnit(10f, androidx.compose.ui.unit.TextUnitType.Sp), maxLines = 1) },
                            alwaysShowLabel = true
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .then(if (typing) Modifier.imePadding() else Modifier)
        ) {
            if (state.offlineMode) androidx.compose.material3.Surface(color = Color(0x33D29922)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Offline copy — edits are kept on this device. Commit them from Changes once you are online.", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                    TextButton(onClick = { viewModel.refreshCurrentPath(); viewModel.loadExplorer(force = true) }) { Text("Retry") }
                }
            }
            state.download?.let {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(it.label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp))
            }

            when (if (inSelectionMode) RepoTab.FILES else selectedTab) {
                RepoTab.EDITOR -> EditorTab(
                    state = state, vm = viewModel, palette = palette,
                    onQuickOpen = { showQuickOpen = true },
                    onPalette = { showPalette = true },
                    onSettings = { showSettings = true },
                    onUploadFiles = { folder -> viewModel.setUploadFolder(folder); filesPickerLauncher.launch(arrayOf("*/*")) },
                    onUploadFolder = { folder -> viewModel.setUploadFolder(folder); folderPickerLauncher.launch(null) },
                    zen = zen, onToggleZen = { zen = !zen }
                )
                RepoTab.SEARCH -> SearchTabContent(state, viewModel, onOpenFile = { path, line -> viewModel.openDoc(path, line) })
                RepoTab.CHANGES -> ChangesTab(state, viewModel)
                RepoTab.GITHUB -> GitHubTab(state, viewModel)
                RepoTab.ACTIONS -> {
                    ActionsTabContent(state, viewModel)
                    ActionsAutoRefresh(state, viewModel)
                }
                else -> FilesTabContent(
                    state = state,
                    listing = listing,
                    status = effTree.status,
                    viewModel = viewModel,
                    inSelectionMode = inSelectionMode,
                    onPickFiles = { filesPickerLauncher.launch(arrayOf("*/*")) },
                    onPickFolder = { folderPickerLauncher.launch(null) },
                    onPickZip = { zipPickerLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
                    onCopyPath = { clipboard.setText(AnnotatedString(it)) },
                    onDelete = { itemsToDelete = it }
                )
            }
        }
    }

    // --- Quick open / command palette / settings ---
    if (showQuickOpen) {
        LaunchedEffect(Unit) { viewModel.loadExplorer() }
        QuickOpenDialog(
            paths = effTree.entries.filter { !it.isDir }.map { it.path },
            openTabs = viewModel.workspace.docs.map { it.path },
            loading = state.explorer.loading,
            onOpen = { path, line -> showQuickOpen = false; viewModel.openDoc(path, line) },
            onDismiss = { showQuickOpen = false }
        )
    }
    if (showPalette) {
        val commands = buildList {
            add(PaletteCommand("Quick open file", "Ctrl+P") { showQuickOpen = true })
            add(PaletteCommand("New file…", "Create a new file in the editor") { viewModel.setRepoTab(RepoTab.FILES); showNewItemDialog = true })
            add(PaletteCommand("Go to Files", "Browse folders, upload, move, delete") { viewModel.setRepoTab(RepoTab.FILES) })
            add(PaletteCommand("Go to Editor") { viewModel.setRepoTab(RepoTab.EDITOR) })
            add(PaletteCommand("Find in files", "Search & replace across the repository") { viewModel.setRepoTab(RepoTab.SEARCH) })
            add(PaletteCommand("Find file by name") { viewModel.openFileNameSearch() })
            add(PaletteCommand("Source control: review & commit changes") { viewModel.setRepoTab(RepoTab.CHANGES) })
            add(PaletteCommand("GitHub: Commits") { viewModel.setRepoTab(RepoTab.GITHUB); viewModel.setGithubSub(0) })
            add(PaletteCommand("GitHub: Pull requests") { viewModel.setRepoTab(RepoTab.GITHUB); viewModel.setGithubSub(1) })
            add(PaletteCommand("GitHub: Issues") { viewModel.setRepoTab(RepoTab.GITHUB); viewModel.setGithubSub(2) })
            add(PaletteCommand("GitHub: Branches") { viewModel.setRepoTab(RepoTab.GITHUB); viewModel.setGithubSub(3) })
            add(PaletteCommand("GitHub: Releases & tags") { viewModel.setRepoTab(RepoTab.GITHUB); viewModel.setGithubSub(4) })
            add(PaletteCommand("GitHub: Repository settings & info") { viewModel.setRepoTab(RepoTab.GITHUB); viewModel.setGithubSub(5) })
            add(PaletteCommand("GitHub Actions") { viewModel.setRepoTab(RepoTab.ACTIONS) })
            add(PaletteCommand("Create new branch…") { showNewBranchDialog = true })
            state.branches.filter { it.name != state.selectedBranch }.forEach { b ->
                add(PaletteCommand("Switch to branch ${b.name}") { viewModel.switchBranch(b.name) })
            }
            add(PaletteCommand("Refresh explorer & files") { viewModel.refreshCurrentPath(); viewModel.loadExplorer(force = true) })
            add(PaletteCommand("Download repository (.zip)") { viewModel.downloadRepoZip() })
            add(PaletteCommand("Toggle word wrap") { viewModel.updateSettings { it.copy(wrap = !it.wrap) } })
            add(PaletteCommand("Increase font size") { viewModel.updateSettings { it.copy(fontSize = (it.fontSize + 1).coerceAtMost(28)) } })
            add(PaletteCommand("Decrease font size") { viewModel.updateSettings { it.copy(fontSize = (it.fontSize - 1).coerceAtLeast(8)) } })
            EditorThemes.all.forEach { t -> add(PaletteCommand("Theme: ${t.name}") { viewModel.updateSettings { it.copy(theme = t.id) } }) }
            add(PaletteCommand("Editor settings…") { showSettings = true })
            add(PaletteCommand(if (zen) "Exit full screen" else "Full screen editor") { zen = !zen })
            add(PaletteCommand("Close all editor tabs") { viewModel.workspace.clear() })
            add(PaletteCommand("Activity & errors") { viewModel.openActivityLog() })
            add(PaletteCommand("Open repository on GitHub") { openUrl(context, repo.htmlUrl ?: "https://github.com/${repo.fullName}") })
        }
        CommandPaletteDialog(commands) { showPalette = false }
    }
    if (showSettings) {
        SettingsDialog(state.settings, onChange = { viewModel.updateSettings(it) }, onDismiss = { showSettings = false })
    }
    state.prDraft?.let { draft ->
        CreatePullRequestDialog(draft, state.branches.map { it.name }, onDismiss = { viewModel.dismissPrDraft() }) { head, base, title, body, isDraft ->
            viewModel.createPullRequest(head, base, title, body, isDraft)
        }
    }

    // --- Upload Staging Queue Dialog (Supports Multiple Folders + Multiple Files together!) ---
    if (state.showStagingDialog) {
        UploadStagingDialog(
            currentPath = state.currentPath,
            stagedItems = state.stagedUploads,
            onAddMoreFiles = { filesPickerLauncher.launch(arrayOf("*/*")) },
            onAddMoreFolder = { folderPickerLauncher.launch(null) },
            onRemoveItem = { viewModel.removeStagedItem(it) },
            onClearAll = { viewModel.clearStagedUploads() },
            onDismiss = { viewModel.closeStagingDialog() },
            onConfirmUpload = { keepFolders, fullReplace, msg ->
                viewModel.commitStagedUploads(keepFolders, fullReplace, msg)
            }
        )
    }

    // --- Move / Rename Dialog ---
    state.moveTargets?.let { targets ->
        MoveItemsDialog(
            targets = targets,
            currentPath = state.currentPath,
            allFolders = state.allRepoFolders,
            onDismiss = { viewModel.dismissMoveDialog() },
            onConfirmMove = { destFolder, renameTo, msg ->
                viewModel.confirmMoveItems(destFolder, renameTo, msg)
            }
        )
    }

    // --- New File / Folder Dialog (files open in the editor; folders are committed with a .gitkeep) ---
    if (showNewItemDialog) {
        var itemName by remember { mutableStateOf("") }
        var isFolder by remember { mutableStateOf(false) }
        var initialContent by remember { mutableStateOf("") }
        val prefix = state.currentPath.trim('/').let { if (it.isEmpty()) "" else "$it/" }

        AlertDialog(
            onDismissRequest = { showNewItemDialog = false },
            title = { Text("New file or folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("In: /${prefix}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Create as Folder")
                        Switch(checked = isFolder, onCheckedChange = { isFolder = it })
                    }
                    OutlinedTextField(
                        value = itemName,
                        onValueChange = { itemName = it },
                        label = { Text(if (isFolder) "Folder Name" else "File Name") },
                        placeholder = { Text(if (isFolder) "assets" else "src/Main.kt") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!isFolder) {
                        OutlinedTextField(
                            value = initialContent,
                            onValueChange = { initialContent = it },
                            label = { Text("Initial Content (optional)") },
                            maxLines = 5,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("The new file opens in the editor and is committed from the Changes tab.", style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showNewItemDialog = false
                        if (isFolder) viewModel.createFolder(prefix + itemName.trim())
                        else viewModel.newFile(prefix + itemName.trim(), initialContent)
                    },
                    enabled = itemName.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showNewItemDialog = false }) { Text("Cancel") } }
        )
    }

    // --- New Branch Dialog ---
    if (showNewBranchDialog) {
        var newBranch by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewBranchDialog = false },
            title = { Text("Create New Branch") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Branching from: ${state.selectedBranch}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = newBranch,
                        onValueChange = { newBranch = it },
                        label = { Text("Branch Name") },
                        placeholder = { Text("feature/new-ui") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showNewBranchDialog = false
                        viewModel.createNewBranch(newBranch)
                    },
                    enabled = newBranch.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showNewBranchDialog = false }) { Text("Cancel") } }
        )
    }

    // --- Delete Branch Dialog ---
    if (showDeleteBranchDialog) {
        val deletable = state.branches.map { it.name }.filter { it != repo.defaultBranch && it != state.selectedBranch }
        var toDelete by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showDeleteBranchDialog = false },
            title = { Text("Delete a branch") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (deletable.isEmpty()) {
                        Text("No other branch can be deleted. The default branch and the branch you are viewing are protected.")
                    } else {
                        deletable.forEach { name ->
                            Row(
                                Modifier.fillMaxWidth().clickable { toDelete = name },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = toDelete == name, onClick = { toDelete = name })
                                Text(name)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { toDelete?.let { viewModel.deleteBranch(it) }; showDeleteBranchDialog = false },
                    enabled = toDelete != null,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { showDeleteBranchDialog = false }) { Text("Cancel") } }
        )
    }

    // --- Delete Confirmation Dialog ---
    itemsToDelete?.let { targets ->
        val summary = if (targets.size == 1) {
            val single = targets.first()
            if (single.type == "dir") {
                "Stage deletion of folder '${single.name}' and all files inside it? (committed later from the Changes tab)"
            } else {
                "Stage deletion of file '${single.name}'? (committed later from the Changes tab)"
            }
        } else {
            "Stage deletion of ${targets.size} selected items (including nested folder contents)? Nothing is committed until you commit from the Changes tab."
        }

        AlertDialog(
            onDismissRequest = { itemsToDelete = null },
            title = { Text("Delete") },
            text = { Text(summary) },
            confirmButton = {
                Button(
                    onClick = {
                        val list = targets
                        itemsToDelete = null
                        viewModel.deleteItems(list)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Stage delete") }
            },
            dismissButton = { TextButton(onClick = { itemsToDelete = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun FilesTabContent(
    listing: List<GitHubContentItem>,
    status: Map<String, String>,
    state: AppUiState,
    viewModel: MainViewModel,
    inSelectionMode: Boolean,
    onPickFiles: () -> Unit,
    onPickFolder: () -> Unit,
    onPickZip: () -> Unit = {},
    onCopyPath: (String) -> Unit,
    onDelete: (List<GitHubContentItem>) -> Unit
) {
    LaunchedEffect(state.selectedBranch) { viewModel.loadExplorer() }
    var nameFilter by remember(state.currentPath, state.selectedBranch) { mutableStateOf("") }
    val prefix = state.selectedBranch + "\n"
    val sortMode = state.appSettings.fileSort
    var showSort by remember { mutableStateOf(false) }
    val shown = remember(listing, nameFilter, sortMode, state.pathCommits) {
        val filtered = if (nameFilter.isBlank()) listing else listing.filter { it.name.contains(nameFilter.trim(), ignoreCase = true) }
        when (sortMode) {
            "date" -> filtered.sortedWith(compareBy<GitHubContentItem>({ it.type != "dir" }).thenByDescending { state.pathCommits[prefix + it.path]?.date.orEmpty() })
            "size" -> filtered.sortedWith(compareBy<GitHubContentItem>({ it.type != "dir" }).thenByDescending { it.size })
            else -> filtered
        }
    }
    LaunchedEffect(state.currentPath, state.selectedBranch, listing.map { it.path }) {
        viewModel.loadPathCommits(listOf(state.currentPath) + listing.map { it.path })
    }
    val dirCommit = state.pathCommits[prefix + state.currentPath.trim('/')]
    Column(Modifier.fillMaxSize()) {
        BreadcrumbBar(
            currentPath = state.currentPath,
            onNavigate = { viewModel.navigateToPath(it) }
        )
        OutlinedTextField(
            value = nameFilter,
            onValueChange = { nameFilter = it },
            placeholder = { Text("Filter files in this folder") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (nameFilter.isNotEmpty()) {
                    IconButton(onClick = { nameFilter = "" }) { Icon(Icons.Default.Close, "Clear filter") }
                }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
        )
        // Latest commit of this folder (GitHub shows the same bar above the file list)
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                if (dirCommit != null) {
                    Text(dirCommit.message.ifBlank { "(no message)" }, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(dirCommit.author, TimeUtil.relative(dirCommit.date).ifEmpty { null }, dirCommit.sha.take(7)).joinToString(" • "),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text("Latest commit…", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            TextButton(onClick = { viewModel.showHistoryFor(state.currentPath) }) { Icon(Icons.Default.History, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("History") }
            Box {
                TextButton(onClick = { showSort = true }) { Text("Sort: " + when (sortMode) { "date" -> "Modified"; "size" -> "Size"; else -> "Name" }) }
                DropdownMenu(expanded = showSort, onDismissRequest = { showSort = false }) {
                    listOf("name" to "Name", "date" to "Last modified", "size" to "Size").forEach { (k, l) ->
                        DropdownMenuItem(text = { Text(l, fontWeight = if (k == sortMode) FontWeight.Bold else FontWeight.Normal) }, onClick = { showSort = false; viewModel.setFileSort(k) })
                    }
                }
            }
        }

        // Multi-file & Multi-folder Upload Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onPickFiles,
                enabled = state.uploadProgress == null,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
            ) {
                Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add Files", maxLines = 1)
            }

            FilledTonalButton(
                onClick = onPickFolder,
                enabled = state.uploadProgress == null,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
            ) {
                Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add Folder", maxLines = 1)
            }

            FilledTonalButton(
                onClick = onPickZip,
                enabled = state.uploadProgress == null,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
            ) { Text("ZIP", maxLines = 1) }

            if (state.stagedUploads.isNotEmpty()) {
                BadgedBox(badge = { Badge { Text("${state.stagedUploads.size}") } }) {
                    OutlinedButton(
                        onClick = { viewModel.openStagingDialog() },
                        enabled = state.uploadProgress == null,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Queue")
                    }
                }
            }
        }

        // Live upload progress
        state.uploadProgress?.let { progress ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "Uploading (${progress.completed} / ${progress.total})",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = progress.currentFile,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = {
                            if (progress.total > 0) progress.completed.toFloat() / progress.total.toFloat() else 0f
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        HorizontalDivider()

        // Directory contents list
        if (state.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (shown.isEmpty()) {
            EmptyState(
                if (listing.isEmpty()) "This directory is empty. Add files or folders above to upload."
                else "No file in this folder matches \"$nameFilter\". Use the search icon to look in the whole repository."
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(shown, key = { it.path }) { item ->
                    ContentItemRow(
                        item = item,
                        badge = status[item.path],
                        commit = state.pathCommits[prefix + item.path],
                        isSelected = item.path in state.selectedPaths,
                        inSelectionMode = inSelectionMode,
                        onClick = {
                            if (inSelectionMode) {
                                viewModel.toggleSelectItem(item.path)
                            } else if (item.type == "dir") {
                                viewModel.navigateToPath(item.path)
                            } else {
                                viewModel.openFile(item)
                            }
                        },
                        onLongClick = { viewModel.toggleSelectItem(item.path) },
                        onOpen = { viewModel.openFile(item) },
                        onDownload = { viewModel.downloadItems(listOf(item)) },
                        onCopyPath = { onCopyPath(item.path) },
                        onHistory = { viewModel.showHistoryFor(item.path) },
                        onSearchInFolder = { viewModel.searchInFolder(item.path) },
                        onMove = { viewModel.requestMoveItems(listOf(item)) },
                        onDelete = { onDelete(listOf(item)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun UploadStagingDialog(
    currentPath: String,
    stagedItems: List<StagedUploadItem>,
    onAddMoreFiles: () -> Unit,
    onAddMoreFolder: () -> Unit,
    onRemoveItem: (String) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit,
    onConfirmUpload: (keepFolderNames: Boolean, fullReplace: Boolean, commitMessage: String) -> Unit
) {
    var keepFolderNames by remember { mutableStateOf(false) }
    var fullReplace by remember { mutableStateOf(false) }

    val totalFileCount = stagedItems.sumOf {
        when (it) {
            is StagedUploadItem.SingleFile -> 1
            is StagedUploadItem.Folder -> it.files.size
        }
    }
    val hasFolders = stagedItems.any { it is StagedUploadItem.Folder }
    var commitMsg by remember(totalFileCount) {
        mutableStateOf("Upload/replace $totalFileCount file(s)")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Stage upload ($totalFileCount files)") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Target: /${currentPath.ifEmpty { "(root)" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )

                // Buttons to keep adding more folders or more files before committing!
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onAddMoreFiles,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Text("+ Files", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onAddMoreFolder,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Text("+ Folder", maxLines = 1)
                    }
                }

                if (stagedItems.isEmpty()) {
                    Text(
                        text = "Queue is empty. Add files or folders above.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        stagedItems.forEach { item ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (item is StagedUploadItem.Folder) {
                                            Icons.Default.Folder
                                        } else {
                                            Icons.Default.Description
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        when (item) {
                                            is StagedUploadItem.Folder -> {
                                                Text(
                                                    text = item.folderName,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${item.files.size} files inside folder",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            is StagedUploadItem.SingleFile -> {
                                                Text(
                                                    text = item.file.relativePath,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = formatFileSize(item.file.bytes.size.toLong()),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                    IconButton(
                                        onClick = { onRemoveItem(item.id) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Remove",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (hasFolders) {
                        Column {
                            Text(
                                text = "Folder Upload Structure:",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { keepFolderNames = false }
                            ) {
                                RadioButton(
                                    selected = !keepFolderNames,
                                    onClick = { keepFolderNames = false }
                                )
                                Column {
                                    Text(
                                        "Upload contents inside folder directly",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Text(
                                        text = "Uploads files & subfolders inside the selected folder (not the outer folder itself).",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { keepFolderNames = true }
                            ) {
                                RadioButton(
                                    selected = keepFolderNames,
                                    onClick = { keepFolderNames = true }
                                )
                                Column {
                                    Text(
                                        "Include outer folder itself",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Text(
                                        text = "Creates a subfolder using the selected folder's name.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { fullReplace = false }
                            ) {
                                RadioButton(selected = !fullReplace, onClick = { fullReplace = false })
                                Column {
                                    Text("Merge & Replace", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = "Replaces matching files and adds new ones.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { fullReplace = true }
                            ) {
                                RadioButton(selected = fullReplace, onClick = { fullReplace = true })
                                Column {
                                    Text("Full Folder Replace", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = "Deletes obsolete files inside the target folder(s).",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }

                    Text("Nothing is committed yet — files are staged and committed from the Changes tab.", style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmUpload(keepFolderNames, fullReplace, commitMsg) },
                enabled = stagedItems.isNotEmpty()
            ) {
                Text("Stage upload")
            }
        },
        dismissButton = {
            Row {
                if (stagedItems.isNotEmpty()) {
                    TextButton(onClick = onClearAll) {
                        Text("Clear", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Close")
                }
            }
        }
    )
}

@Composable
private fun MoveItemsDialog(
    targets: List<GitHubContentItem>,
    currentPath: String,
    allFolders: List<String>,
    onDismiss: () -> Unit,
    onConfirmMove: (destinationFolder: String, singleRenameName: String?, commitMessage: String) -> Unit
) {
    var destinationFolder by remember { mutableStateOf(currentPath) }
    var renameName by remember(targets) {
        mutableStateOf(if (targets.size == 1) targets.first().name else "")
    }
    var commitMsg by remember(targets) {
        mutableStateOf(
            if (targets.size == 1) "Move ${targets.first().name}"
            else "Move ${targets.size} items"
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (targets.size == 1) "Move / Rename '${targets.first().name}'"
                else "Move ${targets.size} Items"
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = destinationFolder,
                    onValueChange = { destinationFolder = it },
                    label = { Text("Destination Folder Path (blank = root)") },
                    placeholder = { Text("e.g. src/main/assets") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Quick folder suggestions
                Text(
                    text = "Quick Select Existing Folder:",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SuggestionChip(
                        onClick = { destinationFolder = "" },
                        label = { Text("/ (Root)") }
                    )
                    allFolders.take(20).forEach { folder ->
                        SuggestionChip(
                            onClick = { destinationFolder = folder },
                            label = { Text(folder) }
                        )
                    }
                }

                if (targets.size == 1) {
                    OutlinedTextField(
                        value = renameName,
                        onValueChange = { renameName = it },
                        label = { Text("New Name (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Text("Nothing is committed yet — review and commit from the Changes tab.", style = MaterialTheme.typography.labelSmall)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirmMove(
                        destinationFolder,
                        if (targets.size == 1) renameName else null,
                        commitMsg
                    )
                }
            ) {
                Text("Stage move")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun BreadcrumbBar(
    currentPath: String,
    onNavigate: (String) -> Unit
) {
    val parts = remember(currentPath) {
        currentPath.split("/").filter { it.isNotEmpty() }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = { onNavigate("") }) {
            Text("Root")
        }
        parts.forEachIndexed { index, segment ->
            Text("/", color = MaterialTheme.colorScheme.onSurfaceVariant)
            val targetPath = parts.take(index + 1).joinToString("/")
            TextButton(onClick = { onNavigate(targetPath) }) {
                Text(segment)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContentItemRow(
    item: GitHubContentItem,
    badge: String?,
    commit: CommitBrief?,
    isSelected: Boolean,
    inSelectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onOpen: () -> Unit,
    onDownload: () -> Unit,
    onCopyPath: () -> Unit,
    onHistory: () -> Unit,
    onSearchInFolder: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit
) {
    val isDir = item.type == "dir"
    var showMenu by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (inSelectionMode) {
                Checkbox(checked = isSelected, onCheckedChange = { onClick() })
            }
            Icon(
                imageVector = if (isDir) Icons.Default.Folder else Icons.Default.Description,
                contentDescription = null,
                tint = if (isDir) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (commit != null && badge == null) commit.message.ifBlank { "(no message)" }
                    else (if (isDir) "Folder" else formatFileSize(item.size)) + when (badge) { "A" -> " • added"; "R" -> " • moved"; else -> "" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (commit != null && badge == null) {
                Text(TimeUtil.relative(commit.date), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            if (!inSelectionMode) {
                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Options")
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        if (!isDir) {
                            DropdownMenuItem(
                                text = { Text("View / Edit") },
                                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                onClick = { showMenu = false; onOpen() }
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text("Search in this folder") },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                onClick = { showMenu = false; onSearchInFolder() }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(if (isDir) "Download as ZIP" else "Download") },
                            leadingIcon = { Icon(Icons.Default.Download, contentDescription = null) },
                            onClick = { showMenu = false; onDownload() }
                        )
                        DropdownMenuItem(
                            text = { Text("History") },
                            leadingIcon = { Icon(Icons.Default.History, contentDescription = null) },
                            onClick = { showMenu = false; onHistory() }
                        )
                        DropdownMenuItem(
                            text = { Text("Copy path") },
                            leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                            onClick = { showMenu = false; onCopyPath() }
                        )
                        DropdownMenuItem(
                            text = { Text("Move / Rename") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = null) },
                            onClick = { showMenu = false; onMove() }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            },
                            onClick = { showMenu = false; onDelete() }
                        )
                    }
                }
            }
        }
    }
}

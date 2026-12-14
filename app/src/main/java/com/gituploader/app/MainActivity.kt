package com.gituploader.app

import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.Close
import androidx.compose.ui.unit.dp
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.gituploader.app.ui.components.LocalLang
import com.gituploader.app.ui.screens.GistsScreen
import com.gituploader.app.ui.screens.LockScreen
import com.gituploader.app.ui.screens.NotificationsScreen
import com.gituploader.app.ui.screens.SettingsDialog
import com.gituploader.app.ui.screens.SettingsScreen
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gituploader.app.data.SavedFile
import com.gituploader.app.ui.MainViewModel
import com.gituploader.app.ui.screens.ActivityLogScreen
import com.gituploader.app.ui.screens.ErrorDetailsDialog
import com.gituploader.app.ui.screens.LoginScreen
import com.gituploader.app.ui.screens.RepoBrowserScreen
import com.gituploader.app.ui.screens.RepoListScreen
import com.gituploader.app.ui.theme.GitUploaderTheme

class MainActivity : ComponentActivity() {
    private var stoppedAt = 0L

    private fun vm(): MainViewModel = androidx.lifecycle.ViewModelProvider(this)[MainViewModel::class.java]

    override fun onResume() {
        super.onResume()
        runCatching { vm().resumePendingInstall() }
    }

    override fun onStop() {
        super.onStop()
        stoppedAt = System.currentTimeMillis()
        // Keep uncommitted edits safe if Android kills the process while we are in the background.
        runCatching { vm().persistDrafts() }
    }

    override fun onStart() {
        super.onStart()
        // Lock again after 30 seconds in the background.
        if (stoppedAt != 0L && System.currentTimeMillis() - stoppedAt > 30_000) runCatching { vm().lockIfEnabled() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncoming(intent)
    }

    @Suppress("DEPRECATION")
    private fun handleIncoming(intent: Intent?) {
        intent ?: return
        when (intent.action) {
            Intent.ACTION_VIEW -> intent.data?.toString()?.let { vm().handleLink(it) }
            Intent.ACTION_SEND -> {
                val uri = if (android.os.Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                vm().handleShare(intent.getStringExtra(Intent.EXTRA_TEXT), listOfNotNull(uri))
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val list = if (android.os.Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                vm().handleShare(null, list.orEmpty())
            }
        }
        intent.action = null // handle once
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching { vm().cleanOldDownloads() }
        enableEdgeToEdge()
        setContent {
            val vm: MainViewModel = viewModel()
            val st by vm.uiState.collectAsState()
            val dark = when (st.appSettings.appTheme) {
                "light" -> false
                "dark" -> true
                else -> androidx.compose.foundation.isSystemInDarkTheme()
            }
            val lang = when (st.appSettings.language) {
                "ar" -> "ar"
                "en" -> "en"
                else -> if (java.util.Locale.getDefault().language == "ar") "ar" else "en"
            }
            GitUploaderTheme(darkTheme = dark) {
                androidx.compose.runtime.CompositionLocalProvider(
                    LocalLang provides lang,
                    androidx.compose.ui.platform.LocalLayoutDirection provides
                        if (lang == "ar") androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr
                ) {
                    if (st.locked && st.appSettings.appLock) {
                        LockScreen(onUnlocked = { vm.unlock() }, onDisable = { vm.setAppLock(false); vm.unlock() })
                    } else {
                        GitUploaderApp(vm)
                    }
                }
            }
        }
        if (savedInstanceState == null) handleIncoming(intent)
    }
}

private fun openSavedFile(context: Context, saved: SavedFile) {
    val uri = saved.uriString?.let { Uri.parse(it) }
    try {
        if (uri == null) throw ActivityNotFoundException()
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, saved.mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: Exception) {
        // No app can open this type: show the system Downloads list instead.
        try {
            context.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }
}

@Composable
fun GitUploaderApp(viewModel: MainViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(state.snack?.id) {
        val snack = state.snack ?: return@LaunchedEffect
        val actionLabel = when {
            snack.errorId != null -> "Details"
            snack.saved != null -> "Open"
            else -> null
        }
        val result = snackbarHostState.showSnackbar(
            message = snack.text,
            actionLabel = actionLabel,
            withDismissAction = true,
            duration = if (actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short
        )
        if (result == SnackbarResult.ActionPerformed) {
            if (snack.errorId != null) {
                viewModel.showErrorDetail(snack.errorId)
            } else {
                snack.saved?.let { openSavedFile(context, it) }
            }
        }
        viewModel.consumeSnack(snack.id)
    }

    Scaffold(
        snackbarHost = {
            // Tap the message, press ✕ or swipe it away: it never traps the buttons behind it.
            SnackbarHost(hostState = snackbarHostState) { data ->
                val dismissState = androidx.compose.material3.rememberSwipeToDismissBoxState(confirmValueChange = {
                    if (it != androidx.compose.material3.SwipeToDismissBoxValue.Settled) data.dismiss()
                    true
                })
                androidx.compose.material3.SwipeToDismissBox(state = dismissState, backgroundContent = {}) {
                    androidx.compose.material3.Snackbar(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp).clickable { data.dismiss() },
                        action = data.visuals.actionLabel?.let { label ->
                            { androidx.compose.material3.TextButton(onClick = { data.performAction() }) { androidx.compose.material3.Text(label) } }
                        },
                        dismissAction = {
                            androidx.compose.material3.IconButton(onClick = { data.dismiss() }) {
                                androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Default.Close, "Dismiss")
                            }
                        }
                    ) { androidx.compose.material3.Text(data.visuals.message) }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when {
                state.notifications.show && !state.showActivityLog -> NotificationsScreen(state, viewModel)
                state.gists.show && !state.showActivityLog -> GistsScreen(state, viewModel)
                state.showSettingsScreen && !state.showActivityLog -> {
                    var showEditorSettings by remember { mutableStateOf(false) }
                    SettingsScreen(state, viewModel, onOpenEditorSettings = { showEditorSettings = true })
                    if (showEditorSettings) {
                        SettingsDialog(state.settings, onChange = { viewModel.updateSettings(it) }, onDismiss = { showEditorSettings = false })
                    }
                }
                state.showActivityLog -> {
                    ActivityLogScreen(
                        entries = state.activity,
                        rateLimit = state.rateLimit,
                        onClose = { viewModel.closeActivityLog() },
                        onClear = { viewModel.clearActivityLog() },
                        onShowError = { viewModel.showErrorDetail(it) }
                    )
                }
                state.isCheckingAuth -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                state.user == null -> {
                    LoginScreen(
                        state = state,
                        onStartOAuth = { viewModel.startOAuthDeviceFlow(it) },
                        onCancelOAuth = { viewModel.cancelOAuthFlow() },
                        onLoginWithToken = { viewModel.loginWithToken(it) },
                        onRetrySession = { viewModel.retrySession() },
                        onWorkOffline = { viewModel.enterOfflineSession() },
                        onCancelAdd = { viewModel.cancelAddAccount() }
                    )
                }
                state.selectedRepo == null -> {
                    RepoListScreen(
                        state = state,
                        onSelectRepo = { viewModel.openRepository(it) },
                        onCreateRepo = { name, desc, isPrivate, autoInit ->
                            viewModel.createRepository(name, desc, isPrivate, autoInit)
                        },
                        onDeleteRepo = { viewModel.deleteRepository(it) },
                        onSetVisibility = { r, p -> viewModel.setRepoVisibility(r, p) },
                        onRenameRepo = { r, n -> viewModel.renameRepository(r, n) },
                        onRefresh = { viewModel.refreshRepos() },
                        onOpenActivity = { viewModel.openActivityLog() },
                        onOpenSettings = { viewModel.openSettingsScreen() },
                        onOpenNotifications = { viewModel.openNotifications() },
                        onScopeChange = { viewModel.setRepoScope(it) },
                        onSaveOffline = { viewModel.saveOffline(it) },
                        onRemoveOffline = { n, b -> viewModel.removeOffline(n, b) },
                        onSortChange = { viewModel.setRepoSort(it) },
                        onFilterChange = { viewModel.setRepoFilter(it) },
                        onToggleFavorite = { viewModel.toggleFavorite(it) }
                    )
                }
                else -> {
                    RepoBrowserScreen(
                        state = state,
                        viewModel = viewModel
                    )
                }
            }
        }
    }

    state.errorDetail?.let { err ->
        ErrorDetailsDialog(error = err, onDismiss = { viewModel.dismissErrorDetail() })
    }
}

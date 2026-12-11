package com.gituploader.app.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Button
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gituploader.app.ui.AppUiState
import com.gituploader.app.ui.MainViewModel
import com.gituploader.app.ui.components.SectionTitle
import com.gituploader.app.ui.components.SmallBadge
import com.gituploader.app.ui.components.StatusColors
import com.gituploader.app.util.AppUpdater
import com.gituploader.app.util.TimeUtil
import com.gituploader.app.util.formatFileSize

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(state: AppUiState, vm: MainViewModel, onOpenEditorSettings: () -> Unit) {
    BackHandler { vm.closeSettingsScreen() }
    val context = LocalContext.current
    val versionName = remember { AppUpdater.versionName(context) }
    val versionCode = remember { AppUpdater.versionCode(context) }
    val installedRun = remember { AppUpdater.installedRunNumber(context) }
    val signature = remember { AppUpdater.signatureSha256(context) }
    var repoInput by remember { mutableStateOf(vm.suggestedUpdateRepo()) }
    var confirmLogout by remember { mutableStateOf(false) }
    val up = state.updates

    Scaffold(topBar = {
        TopAppBar(
            navigationIcon = { IconButton(onClick = { vm.closeSettingsScreen() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            title = { Text("Settings", fontWeight = FontWeight.Bold) }
        )
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                SettingsCard("Account") {
                    Text("@${state.user?.login ?: "?"}" + (state.user?.name?.let { " — $it" } ?: ""), fontWeight = FontWeight.Medium)
                    Text("Accounts on this device", style = MaterialTheme.typography.labelLarge)
                    Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.accounts.forEach { acc -> FilterChip(acc == state.user?.login, { vm.switchAccount(acc) }, label = { Text("@$acc") }) }
                        OutlinedButton(onClick = { vm.beginAddAccount() }) { Text("+ Add account") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.openActivityLog() }) { Text("Activity & errors") }
                        OutlinedButton(onClick = { vm.closeSettingsScreen(); vm.openGists() }) { Text("Gists") }
                        OutlinedButton(onClick = { confirmLogout = true }) {
                            Icon(Icons.AutoMirrored.Filled.Logout, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Sign out")
                        }
                    }
                }
            }
            item {
                SettingsCard("Appearance") {
                    Text("App theme", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("system" to "System", "light" to "Light", "dark" to "Dark").forEach { (k, l) ->
                            FilterChip(state.appSettings.appTheme == k, { vm.setAppTheme(k) }, label = { Text(l) })
                        }
                    }
                    OutlinedButton(onClick = onOpenEditorSettings) { Text("Editor theme, font, indentation…") }
                    Text("Language", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("system" to "System", "en" to "English", "ar" to "العربية").forEach { (k, l) ->
                            FilterChip(state.appSettings.language == k, { vm.setLanguage(k) }, label = { Text(l) })
                        }
                    }
                }
            }
            item {
                val permission = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted ->
                    vm.setNotificationsEnabled(granted || android.os.Build.VERSION.SDK_INT < 33)
                }
                SettingsCard("Notifications & security") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Background notifications", fontWeight = FontWeight.Medium)
                            Text("Checks GitHub about every 15 minutes and notifies you of reviews, mentions and failed builds.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        androidx.compose.material3.Switch(state.appSettings.notifications, { on ->
                            if (on && android.os.Build.VERSION.SDK_INT >= 33) permission.launch("android.permission.POST_NOTIFICATIONS") else vm.setNotificationsEnabled(on)
                        })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Lock the app", fontWeight = FontWeight.Medium)
                            Text("Ask for your fingerprint / PIN / pattern when you open the app.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        androidx.compose.material3.Switch(state.appSettings.appLock, { vm.setAppLock(it) })
                    }
                }
            }
            item {
                SettingsCard("App updates") {
                    Text(
                        "Install the newest GitHub Actions build over this app — no need to uninstall it first. " +
                            "Your sign-in and settings are kept.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        repoInput, { repoInput = it }, singleLine = true, label = { Text("Repository that builds this app (owner/name)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(onClick = { vm.checkForUpdates(repoInput) }, enabled = !up.loading && up.busyArtifactId == null) {
                        if (up.loading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        else Text("Check for updates")
                    }
                    up.progress?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
                    if (up.busyArtifactId != null) LinearProgressIndicator(Modifier.fillMaxWidth())
                    up.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    if (up.checked && up.candidates.isEmpty() && up.error == null) {
                        Text("No successful build with an APK artifact was found (artifacts expire after 30 days). Run the \"Build Android APK\" workflow first.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            items(up.candidates, key = { it.artifact.id }) { c ->
                val newer = installedRun?.let { c.run.runNumber > it }
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Build #${c.run.runNumber}", fontWeight = FontWeight.Bold)
                                when (newer) {
                                    true -> SmallBadge("newer", StatusColors.success)
                                    false -> SmallBadge(if (c.run.runNumber == installedRun) "installed" else "older", StatusColors.neutral)
                                    null -> {}
                                }
                            }
                            Text(
                                listOfNotNull(c.run.headBranch, TimeUtil.relative(c.run.createdAt), formatFileSize(c.artifact.sizeInBytes)).joinToString(" • "),
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            c.run.displayTitle?.let { Text(it, style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                        }
                        Button(onClick = { vm.installUpdate(c) }, enabled = up.busyArtifactId == null) {
                            Icon(Icons.Default.Download, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Install")
                        }
                    }
                }
            }
            item {
                SettingsCard("About this build") {
                    Text("Version $versionName (code $versionCode)" + (installedRun?.let { " • CI build #$it" } ?: ""), fontWeight = FontWeight.Medium)
                    Text("Signing certificate (SHA-256)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SelectionContainer {
                        Text(signature ?: "unavailable", fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    }
                    Text(
                        "Android only installs an APK as an UPDATE when it is signed with the SAME certificate and has a HIGHER version code. " +
                            "Builds made after this change always use the same fixed key and a version code that grows with every GitHub Actions run, " +
                            "so they update in place. If the fingerprint above ever differs between two builds, the second one can only be installed after uninstalling.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
    if (confirmLogout) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("Sign out?") },
            text = { Text("The saved token is removed from this device. Unsaved editor drafts of the open repository are kept.") },
            confirmButton = { TextButton(onClick = { confirmLogout = false; vm.closeSettingsScreen(); vm.logout() }) { Text("Sign out", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle(title)
            content()
        }
    }
}

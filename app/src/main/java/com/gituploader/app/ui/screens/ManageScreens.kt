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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.HorizontalDivider
import com.gituploader.app.data.UpdateRepoRequest
import androidx.compose.material3.Switch
import com.gituploader.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gituploader.app.ui.AppUiState
import com.gituploader.app.ui.MainViewModel
import com.gituploader.app.ui.components.EmptyState
import com.gituploader.app.ui.components.SectionTitle
import com.gituploader.app.ui.components.SmallBadge
import com.gituploader.app.ui.components.StatusColors
import com.gituploader.app.util.TimeUtil

@Composable
private fun Section(title: String, subtitle: String? = null, onExpand: () -> Unit = {}, content: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().clickable { open = !open; if (open) onExpand() }, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    subtitle?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                Text(if (open) "▾" else "▸")
            }
            if (open) content()
        }
    }
}

/** Asks the user to type the repository name before a risky change goes through. */
@Composable
fun ConfirmByNameDialog(title: String, message: String, repoName: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(message, style = MaterialTheme.typography.bodyMedium)
                Text("Type  $repoName  to confirm:", style = MaterialTheme.typography.labelMedium)
                OutlinedTextField(typed, { typed = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = onConfirm, enabled = typed.trim() == repoName) { Text(confirmLabel, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun TextInputDialog(title: String, label: String, initial: String = "", confirmLabel: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var v by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(v, { v = it.replace(' ', '-') }, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = { onConfirm(v) }, enabled = v.isNotBlank() && v != initial) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun SwitchRow(title: String, subtitle: String? = null, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            subtitle?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Switch(checked, onChange, enabled = enabled)
    }
}

/** Visibility, name, features, merge options, Actions, archive and transfer of the open repository. */
@Composable
private fun RepoSettingsSection(state: AppUiState, vm: MainViewModel) {
    val d = state.about.detail
    val repo = state.selectedRepo
    var visibilityDialog by remember { mutableStateOf(false) }
    var renameDialog by remember { mutableStateOf(false) }
    var archiveDialog by remember { mutableStateOf(false) }
    var transferDialog by remember { mutableStateOf(false) }
    val canAdmin = d?.permissions?.admin == true
    Section(
        "Repository settings", if (d == null) "Loading…" else (if (d.private) "Private" else "Public") + (if (d.archived) " • archived" else "") + (if (!canAdmin) " • read-only (needs admin)" else ""),
        onExpand = { if (state.about.detail == null) vm.loadAbout(); vm.loadActionsPermission() }
    ) {
        if (d == null || repo == null) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); return@Section }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Visibility", style = MaterialTheme.typography.bodyMedium)
                Text(if (d.private) "Only you and people you choose can see this repository." else "Anyone on the internet can see this repository.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            SmallBadge(if (d.private) "Private" else "Public", if (d.private) StatusColors.warning else StatusColors.success)
        }
        OutlinedButton(onClick = { visibilityDialog = true }, enabled = canAdmin) { Text(if (d.private) "Make public…" else "Make private…") }
        OutlinedButton(onClick = { renameDialog = true }, enabled = canAdmin) { Text("Rename repository…") }
        HorizontalDivider()
        Text("Features", fontWeight = FontWeight.SemiBold)
        SwitchRow("Issues", checked = d.hasIssues, enabled = canAdmin) { vm.updateRepoFlags(UpdateRepoRequest(hasIssues = it), "Issues ${if (it) "enabled" else "disabled"}") }
        SwitchRow("Wiki", checked = d.hasWiki, enabled = canAdmin) { vm.updateRepoFlags(UpdateRepoRequest(hasWiki = it), "Wiki ${if (it) "enabled" else "disabled"}") }
        SwitchRow("Projects", checked = d.hasProjects, enabled = canAdmin) { vm.updateRepoFlags(UpdateRepoRequest(hasProjects = it), "Projects ${if (it) "enabled" else "disabled"}") }
        SwitchRow("Discussions", checked = d.hasDiscussions, enabled = canAdmin) { vm.updateRepoFlags(UpdateRepoRequest(hasDiscussions = it), "Discussions ${if (it) "enabled" else "disabled"}") }
        SwitchRow("GitHub Actions", "Workflows may run in this repository", checked = state.manage.actionsEnabled ?: true, enabled = canAdmin && state.manage.actionsEnabled != null) { vm.setActionsEnabled(it) }
        HorizontalDivider()
        Text("Pull request merging", fontWeight = FontWeight.SemiBold)
        SwitchRow("Allow merge commits", checked = d.allowMergeCommit, enabled = canAdmin) { vm.updateRepoFlags(UpdateRepoRequest(allowMergeCommit = it), "Setting saved") }
        SwitchRow("Allow squash merging", checked = d.allowSquashMerge, enabled = canAdmin) { vm.updateRepoFlags(UpdateRepoRequest(allowSquashMerge = it), "Setting saved") }
        SwitchRow("Allow rebase merging", checked = d.allowRebaseMerge, enabled = canAdmin) { vm.updateRepoFlags(UpdateRepoRequest(allowRebaseMerge = it), "Setting saved") }
        SwitchRow("Allow auto-merge", checked = d.allowAutoMerge, enabled = canAdmin) { vm.updateRepoFlags(UpdateRepoRequest(allowAutoMerge = it), "Setting saved") }
        SwitchRow("Delete head branches after merge", checked = d.deleteBranchOnMerge, enabled = canAdmin) { vm.updateRepoFlags(UpdateRepoRequest(deleteBranchOnMerge = it), "Setting saved") }
        HorizontalDivider()
        OutlinedButton(onClick = { vm.enablePages() }, enabled = canAdmin) { Text("Publish with GitHub Pages (this branch)") }
        Text("Turns on a website for this branch's root folder (index.html / README).", style = MaterialTheme.typography.labelSmall)
        HorizontalDivider()
        Text("Danger zone", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error)
        OutlinedButton(onClick = { archiveDialog = true }, enabled = canAdmin) { Text(if (d.archived) "Unarchive repository…" else "Archive repository…", color = MaterialTheme.colorScheme.error) }
        OutlinedButton(onClick = { transferDialog = true }, enabled = canAdmin) { Text("Transfer ownership…", color = MaterialTheme.colorScheme.error) }

        if (visibilityDialog) ConfirmByNameDialog(
            title = if (d.private) "Make this repository public?" else "Make this repository private?",
            message = if (d.private) "Everyone on the internet will be able to see the code and the full history. Make sure it contains no secrets." else "The repository disappears for everyone except you and its collaborators. Stars and watchers may be lost.",
            repoName = repo.name, confirmLabel = if (d.private) "Make public" else "Make private",
            onConfirm = { visibilityDialog = false; vm.setRepoVisibility(repo, makePrivate = !d.private) }, onDismiss = { visibilityDialog = false }
        )
        if (renameDialog) TextInputDialog("Rename repository", "New name", repo.name, "Rename", { renameDialog = false; vm.renameRepository(repo, it) }, { renameDialog = false })
        if (archiveDialog) ConfirmByNameDialog(
            title = if (d.archived) "Unarchive?" else "Archive this repository?",
            message = if (d.archived) "The repository becomes writable again." else "It becomes read-only: no pushes, issues or pull requests until it is unarchived.",
            repoName = repo.name, confirmLabel = if (d.archived) "Unarchive" else "Archive",
            onConfirm = { archiveDialog = false; vm.updateRepoFlags(UpdateRepoRequest(archived = !d.archived), if (d.archived) "Repository unarchived" else "Repository archived") }, onDismiss = { archiveDialog = false }
        )
        if (transferDialog) {
            var newOwner by remember { mutableStateOf<String?>(null) }
            if (newOwner == null) TextInputDialog("Transfer ownership", "New owner (user or organization)", "", "Next", { newOwner = it }, { transferDialog = false })
            else ConfirmByNameDialog(
                title = "Transfer to @${newOwner}?",
                message = "You may lose access to this repository. GitHub can ask the new owner to accept the transfer.",
                repoName = repo.name, confirmLabel = "Transfer",
                onConfirm = { val o = newOwner!!; transferDialog = false; vm.transferRepository(repo, o) }, onDismiss = { transferDialog = false }
            )
        }
    }
}

/** Lets the user attach a .jks so every Actions build is signed with the same key (installs update in place). */
@Composable
private fun StableSigningSection(state: AppUiState, vm: MainViewModel) {
    var open by remember { mutableStateOf(false) }
    var uri by remember { mutableStateOf<android.net.Uri?>(null) }
    var fileName by remember { mutableStateOf("") }
    var storePass by remember { mutableStateOf("") }
    var alias by remember { mutableStateOf("") }
    var keyPass by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var useSecrets by remember { mutableStateOf(state.selectedRepo?.private == false) }
    var secrets by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var secretsError by remember { mutableStateOf("") }
    var createdMsg by remember { mutableStateOf<String?>(null) }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) { uri = u; fileName = u.lastPathSegment?.substringAfterLast('/') ?: "keystore" }
    }
    var generated by remember { mutableStateOf<ByteArray?>(null) }
    var savedMsg by remember { mutableStateOf("") }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val isPublic = state.selectedRepo?.private == false
    Section("App signing (update without uninstall)", "Same signature on every build") {
        Text("Each Actions build creates a new random debug key, so Android refuses to update the installed app. Attach your .jks once: the build is re-signed with it, and new APKs install as updates.", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = { open = true }) { Text("Set up stable signing…") }
        OutlinedButton(onClick = { vm.stageAndroidWorkflow() }) { Text("Add a ready Android build workflow") }
        TextButton(onClick = { vm.clearDownloadedApks() }) { Text("Delete downloaded APKs (free space)") }
        OutlinedButton(onClick = { vm.scanHistoryForSecrets() }) { Text("Scan recent history for leaked secrets") }
        OutlinedButton(onClick = { vm.loadRepoHealth() }) { Text("Largest & duplicate files") }
        OutlinedButton(onClick = { vm.loadSizeTrend() }) { Text("APK size of recent builds") }
        Text("Downloaded builds are also deleted automatically after a day.", style = MaterialTheme.typography.labelSmall)
    }
    state.repoHealth?.let { h ->
        AlertDialog(
            onDismissRequest = { vm.closeRepoHealth() },
            title = { Text("Repository health") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    when {
                        h.loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        h.error != null -> Text(h.error, color = MaterialTheme.colorScheme.error)
                        else -> {
                            Text("Largest files", fontWeight = FontWeight.SemiBold)
                            h.largest.forEach { Text("${com.gituploader.app.util.formatFileSize(it.size)}  ${it.path}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace) }
                            HorizontalDivider()
                            if (h.duplicates.isEmpty()) Text("No identical files found.")
                            else {
                                Text("Identical files (${com.gituploader.app.util.formatFileSize(h.wasted)} wasted)", fontWeight = FontWeight.SemiBold)
                                h.duplicates.take(12).forEach { g -> Text("• " + g.joinToString("  =  ") { it.path } + "  (${com.gituploader.app.util.formatFileSize(g[0].size)} each)", style = MaterialTheme.typography.bodySmall) }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { vm.closeRepoHealth() }) { Text("Close") } }
        )
    }
    state.sizeTrend?.let { t ->
        AlertDialog(
            onDismissRequest = { vm.closeSizeTrend() },
            title = { Text("APK size per build") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    when {
                        t.loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        t.error != null -> Text(t.error, color = MaterialTheme.colorScheme.error)
                        t.points.isEmpty() -> Text("No successful build with a downloadable artifact was found.")
                        else -> t.points.forEach { p ->
                            val d = p.delta?.let { (if (it >= 0) "+" else "−") + com.gituploader.app.util.formatFileSize(kotlin.math.abs(it)) } ?: ""
                            Text("${p.label}   ${com.gituploader.app.util.formatFileSize(p.bytes)}   $d", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { vm.closeSizeTrend() }) { Text("Close") } }
        )
    }
    state.historyScan?.let { hs ->
        AlertDialog(
            onDismissRequest = { vm.closeHistoryScan() },
            title = { Text("History scan") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    when {
                        hs.running -> { LinearProgressIndicator(Modifier.fillMaxWidth()); Text(hs.progress.ifEmpty { "Starting…" }) }
                        hs.error != null -> Text(hs.error, color = MaterialTheme.colorScheme.error)
                        hs.findings.isEmpty() -> Text("Checked ${hs.checked} recent commit(s): nothing that looks like a credential was added.")
                        else -> {
                            Text("${hs.findings.size} possible secret(s) added in the last ${hs.checked} commits. Deleting a file does NOT remove it from history: revoke these credentials.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            hs.findings.take(30).forEach { Text("• ${it.sha}  ${it.path}: ${it.kind} (${it.preview})", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace) }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { vm.closeHistoryScan() }) { Text(if (hs.running) "Stop" else "Close") } }
        )
    }
    if (open) AlertDialog(
        onDismissRequest = { if (!busy) open = false },
        title = { Text("Stable signing") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Keep the key in GitHub Secrets", style = MaterialTheme.typography.bodyMedium)
                        Text("Recommended for public repositories: nothing sensitive is written to the repository.", style = MaterialTheme.typography.labelSmall)
                    }
                    Switch(useSecrets, { useSecrets = it })
                }
                if (isPublic && !useSecrets) Text("⚠ This repository is PUBLIC. The keystore and its passwords would be visible to everyone, and anyone could sign apps as you. Turn on GitHub Secrets, or make the repository private.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                if (generated == null) {
                    OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text(if (uri == null) "Choose an existing .jks / .keystore file" else fileName) }
                    if (uri == null) {
                        Text("No key file? Let the app create one for you:", style = MaterialTheme.typography.labelSmall)
                        Button(enabled = !busy, onClick = {
                            busy = true; error = ""
                            scope.launch {
                                try {
                                    val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { com.gituploader.app.util.KeystoreGenerator.generate("GitUploader App", "appkey") }
                                    generated = r.bytes; storePass = r.password; keyPass = r.password; alias = r.alias; fileName = "app-signing-key.jks"
                                } catch (e: Exception) { error = e.message ?: "Could not create the key" }
                                busy = false
                            }
                        }) { Text(if (busy) "Creating…" else "Create a new key for me") }
                    }
                } else {
                    Text("✔ A new key was created (valid 30 years). The password and alias are filled in below.", style = MaterialTheme.typography.bodySmall)
                    Text("⚠ SAVE IT NOW: GitHub never shows secrets again. Without this file and password you can never publish an update that installs over this app.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            scope.launch {
                                try {
                                    val f = com.gituploader.app.util.FileSaver.save(context, "app-signing-key.jks", "application/octet-stream") { out -> out.write(generated!!) }
                                    savedMsg = "Saved: ${f.displayPath}"
                                } catch (e: Exception) { savedMsg = "Save failed: ${e.message}" }
                            }
                        }) { Text("Save backup (.jks)") }
                        OutlinedButton(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString("keystore password: $storePass\nalias: $alias")) }) { Text("Copy password") }
                    }
                    if (savedMsg.isNotEmpty()) Text(savedMsg, style = MaterialTheme.typography.labelSmall)
                    TextButton(onClick = { generated = null; storePass = ""; keyPass = ""; alias = ""; savedMsg = "" }) { Text("Discard and choose another") }
                }
                OutlinedTextField(storePass, { storePass = it }, label = { Text("Keystore password") }, singleLine = true, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(alias, { alias = it }, label = { Text("Key alias (blank = first)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(keyPass, { keyPass = it }, label = { Text("Key password (blank = same)") }, singleLine = true, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                Text(if (useSecrets) "Only a workflow file is added to Changes. The app creates the 4 GitHub secrets for you (or shows the values to paste if your token is not allowed to)." else "The keystore and a workflow file are added to Changes. Nothing is committed until you do it. The passwords are written into the workflow file, which is why the repository should be private.", style = MaterialTheme.typography.labelSmall)
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(enabled = (uri != null || generated != null) && storePass.isNotEmpty() && !busy, onClick = {
                busy = true; error = ""
                if (useSecrets) vm.setupSigningSecrets(uri, storePass, alias, keyPass, generated) { list, msg, created ->
                    busy = false
                    if (list == null) error = msg
                    else { open = false; if (created) createdMsg = "The 4 secrets were created on GitHub automatically.\nThe workflow file is waiting in Changes: commit it to start signed builds." else { secretsError = msg; secrets = list } }
                }
                else vm.setupStableSigning(uri, storePass, alias, keyPass, generated) { msg -> busy = false; if (msg.isEmpty()) open = false else error = msg }
            }) { Text(if (busy) "Checking…" else if (useSecrets) "Prepare secrets" else "Add to changes") }
        },
        dismissButton = { TextButton(onClick = { open = false }, enabled = !busy) { Text("Cancel") } }
    )
    createdMsg?.let { m ->
        AlertDialog(
            onDismissRequest = { createdMsg = null },
            title = { Text("Secrets created ✓") },
            text = { Text(m) },
            confirmButton = { TextButton(onClick = { createdMsg = null }) { Text("OK") } }
        )
    }
    secrets?.let { list ->
        AlertDialog(
            onDismissRequest = { secrets = null },
            title = { Text("Create these 4 secrets on GitHub") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                    if (secretsError.isNotEmpty()) Text("Automatic creation failed: $secretsError\n(The token needs the 'repo' scope, or 'Secrets: write' for a fine-grained token.)", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    Text("Create them by hand instead: for each row press Copy, open the GitHub page, paste the name and the value, then Add secret.", style = MaterialTheme.typography.bodySmall)
                    list.forEach { (name, value) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(name, fontWeight = FontWeight.SemiBold)
                                Text(if (name.endsWith("BASE64")) "${value.length} characters" else value, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            TextButton(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(value)) }) { Text("Copy") }
                        }
                    }
                    state.selectedRepo?.let { r ->
                        OutlinedButton(onClick = { com.gituploader.app.ui.components.openUrl(context, "https://github.com/${r.fullName}/settings/secrets/actions/new") }) { Text("Open GitHub secrets page") }
                    }
                    Text("Keep your own copy of the .jks and passwords: GitHub never shows a secret again. Then commit the workflow from Changes.", style = MaterialTheme.typography.labelSmall)
                }
            },
            confirmButton = { TextButton(onClick = { secrets = null }) { Text("Done") } }
        )
    }
}

/** GitHub → Manage: labels, milestones, collaborators, security alerts, Actions secrets, branch protection. */
@Composable
fun ManagePanel(state: AppUiState, vm: MainViewModel) {
    val m = state.manage
    var labelDialog by remember { mutableStateOf(false) }
    var milestoneDialog by remember { mutableStateOf(false) }
    var collabDialog by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.loadManage(); if (state.about.detail == null) vm.loadAbout() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (m.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        item { RepoSettingsSection(state, vm) }
        item { StableSigningSection(state, vm) }
        item {
            Section("Labels", "${m.labels?.size ?: "…"} label(s)") {
                m.labels?.forEach { l ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SmallBadge(l.name, runCatching { Color(0xFF000000 or l.color.toLong(16)) }.getOrDefault(Color.Gray))
                        Text(l.description.orEmpty(), Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = { vm.deleteLabel(l.name) }, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.Delete, "Delete", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp)) }
                    }
                }
                OutlinedButton(onClick = { labelDialog = true }) { Icon(Icons.Default.Add, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("New label") }
            }
        }
        item {
            Section("Milestones", "${m.milestones?.size ?: "…"} milestone(s)") {
                m.milestones?.forEach { ms ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(ms.title, Modifier.weight(1f), fontWeight = FontWeight.Medium)
                            SmallBadge(ms.state, if (ms.state == "open") StatusColors.success else StatusColors.neutral)
                        }
                        val total = (ms.openIssues + ms.closedIssues).coerceAtLeast(1)
                        LinearProgressIndicator(progress = { ms.closedIssues.toFloat() / total }, modifier = Modifier.fillMaxWidth())
                        Text("${ms.closedIssues}/${ms.openIssues + ms.closedIssues} done" + (ms.dueOn?.let { " • due ${TimeUtil.dateTime(it).take(10)}" } ?: ""), style = MaterialTheme.typography.labelSmall)
                        Row {
                            TextButton(onClick = { vm.setMilestoneOpen(ms.number, ms.state != "open") }) { Text(if (ms.state == "open") "Close" else "Reopen") }
                            TextButton(onClick = { vm.deleteMilestone(ms.number) }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
                OutlinedButton(onClick = { milestoneDialog = true }) { Icon(Icons.Default.Add, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("New milestone") }
            }
        }
        item {
            Section("Collaborators", "People with access", onExpand = { vm.loadCollaborators() }) {
                if (m.collaborators == null) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                m.collaborators?.forEach { c ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("@${c.login}", Modifier.weight(1f), fontWeight = FontWeight.Medium)
                        SmallBadge(c.roleName ?: when { c.permissions?.admin == true -> "admin"; c.permissions?.push == true -> "write"; else -> "read" })
                        IconButton(onClick = { vm.removeCollaborator(c.login) }, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.Delete, "Remove", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp)) }
                    }
                }
                OutlinedButton(onClick = { collabDialog = true }) { Icon(Icons.Default.Add, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Invite") }
            }
        }
        item {
            Section("Branch protection", "Rules of '${state.selectedBranch}'", onExpand = { vm.loadProtection(state.selectedBranch) }) {
                val known = state.selectedBranch in m.protection
                val p = m.protection[state.selectedBranch]
                when {
                    !known -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    p == null -> Text("No protection rule (or you cannot see it).", style = MaterialTheme.typography.bodySmall)
                    else -> {
                        Text("✔ Pull request reviews required: ${if (p.reviews != null) "yes" else "no"}", style = MaterialTheme.typography.bodySmall)
                        Text("✔ Status checks required: ${if (p.checks != null) "yes" else "no"}", style = MaterialTheme.typography.bodySmall)
                        Text("✔ Applies to admins: ${if (p.enforceAdmins != null) "see GitHub" else "no"}", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text("Editing protection rules is done on github.com.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            Section("Security alerts (Dependabot)", "Vulnerable dependencies", onExpand = { vm.loadSecurity() }) {
                if (m.alerts == null) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                m.alertsError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                if (m.alerts?.isEmpty() == true && m.alertsError == null) Text("No open alerts 🎉", style = MaterialTheme.typography.bodySmall)
                m.alerts?.forEach { a ->
                    Row(verticalAlignment = Alignment.Top) {
                        SmallBadge(a.advisory.severity.ifBlank { "?" }, when (a.advisory.severity) { "critical", "high" -> StatusColors.failure; "medium" -> StatusColors.warning; else -> StatusColors.neutral })
                        Spacer(Modifier.width(8.dp))
                        Column { Text(a.dependency.pkg.name + " (" + a.dependency.pkg.ecosystem + ")", fontWeight = FontWeight.Medium, fontSize = 13.sp); Text(a.advisory.summary, style = MaterialTheme.typography.labelSmall) }
                    }
                }
            }
        }
        item {
            Section("Actions secrets", "Names only — values are never readable", onExpand = { vm.loadSecrets() }) {
                if (m.secrets == null) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                m.secretsError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                m.secrets?.forEach { sec ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(sec.name, Modifier.weight(1f), fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                        Text(TimeUtil.relative(sec.updatedAt), style = MaterialTheme.typography.labelSmall)
                        IconButton(onClick = { vm.deleteSecret(sec.name) }, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.Delete, "Delete", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp)) }
                    }
                }
                Text("Creating or changing a secret requires client-side encryption (libsodium); do that on github.com → Settings → Secrets.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (labelDialog) {
        var name by remember { mutableStateOf("") }; var color by remember { mutableStateOf("1f6feb") }; var desc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { labelDialog = false }, title = { Text("New label") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(color, { color = it }, label = { Text("Color (hex)") }, singleLine = true)
                OutlinedTextField(desc, { desc = it }, label = { Text("Description") }, singleLine = true)
            } },
            confirmButton = { Button(onClick = { labelDialog = false; vm.createLabel(name, color, desc) }, enabled = name.isNotBlank()) { Text("Create") } },
            dismissButton = { TextButton(onClick = { labelDialog = false }) { Text("Cancel") } }
        )
    }
    if (milestoneDialog) {
        var title by remember { mutableStateOf("") }; var desc by remember { mutableStateOf("") }; var due by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { milestoneDialog = false }, title = { Text("New milestone") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true)
                OutlinedTextField(desc, { desc = it }, label = { Text("Description") }, maxLines = 3)
                OutlinedTextField(due, { due = it }, label = { Text("Due date (YYYY-MM-DD, optional)") }, singleLine = true)
            } },
            confirmButton = { Button(onClick = { milestoneDialog = false; vm.createMilestone(title, desc, due) }, enabled = title.isNotBlank()) { Text("Create") } },
            dismissButton = { TextButton(onClick = { milestoneDialog = false }) { Text("Cancel") } }
        )
    }
    if (collabDialog) {
        var user by remember { mutableStateOf("") }; var perm by remember { mutableStateOf("push") }
        AlertDialog(
            onDismissRequest = { collabDialog = false }, title = { Text("Invite collaborator") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(user, { user = it }, label = { Text("GitHub username") }, singleLine = true)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("pull" to "Read", "triage" to "Triage", "push" to "Write", "maintain" to "Maintain", "admin" to "Admin").forEach { (k, l) -> FilterChip(perm == k, { perm = k }, label = { Text(l) }) }
                }
            } },
            confirmButton = { Button(onClick = { collabDialog = false; vm.addCollaborator(user, perm) }, enabled = user.isNotBlank()) { Text("Invite") } },
            dismissButton = { TextButton(onClick = { collabDialog = false }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsScreen(state: AppUiState, vm: MainViewModel) {
    BackHandler { vm.closeNotifications() }
    val n = state.notifications
    Scaffold(topBar = {
        TopAppBar(
            navigationIcon = { IconButton(onClick = { vm.closeNotifications() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            title = { Text("Notifications", fontWeight = FontWeight.Bold) },
            actions = { IconButton(onClick = { vm.markAllNotificationsRead() }, enabled = n.unread > 0) { Icon(Icons.Default.DoneAll, "Mark all as read") } }
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!n.showAll, { vm.loadNotifications(false) }, label = { Text("Unread") })
                FilterChip(n.showAll, { vm.loadNotifications(true) }, label = { Text("All") })
            }
            if (n.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (n.items.isEmpty() && !n.loading) EmptyState("You're all caught up 🎉")
            else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(n.items, key = { it.id }) { it2 ->
                    Card(Modifier.fillMaxWidth().clickable { vm.openNotification(it2) }, colors = CardDefaults.cardColors(containerColor = if (it2.unread) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface)) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(it2.subject.title, fontWeight = if (it2.unread) FontWeight.Bold else FontWeight.Normal, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text("${it2.repository.fullName} • ${it2.subject.type} • ${it2.reason.replace('_', ' ')} • ${TimeUtil.relative(it2.updatedAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (it2.unread) TextButton(onClick = { vm.markNotificationRead(it2.id) }) { Text("Read") }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GistsScreen(state: AppUiState, vm: MainViewModel) {
    BackHandler { if (state.gists.open != null) vm.closeGist() else vm.closeGists() }
    val g = state.gists
    var showNew by remember { mutableStateOf(false) }
    Scaffold(topBar = {
        TopAppBar(
            navigationIcon = { IconButton(onClick = { vm.closeGists() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            title = { Text("Gists", fontWeight = FontWeight.Bold) },
            actions = { IconButton(onClick = { showNew = true }) { Icon(Icons.Default.Add, "New gist") } }
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (g.loading || g.opening) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (g.items.isEmpty() && !g.loading) EmptyState("No gists yet. Create one with the + button, or from an open file (⋮ menu).")
            else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(g.items, key = { it.id }) { gist ->
                    Card(Modifier.fillMaxWidth().clickable { vm.openGist(gist.id) }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(gist.files.keys.firstOrNull() ?: "(empty)", Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                SmallBadge(if (gist.public) "public" else "secret", if (gist.public) StatusColors.success else StatusColors.warning)
                            }
                            gist.description?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2) }
                            Text("${gist.files.size} file(s) • ${TimeUtil.relative(gist.updatedAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
    g.open?.let { gist ->
        val fileName = gist.files.keys.firstOrNull().orEmpty()
        val original = gist.files[fileName]?.content.orEmpty()
        var text by remember(gist.id, original) { mutableStateOf(original) }
        var selected by remember(gist.id) { mutableStateOf(fileName) }
        AlertDialog(
            onDismissRequest = { vm.closeGist() },
            title = { Text(gist.description?.takeIf { it.isNotBlank() } ?: "Gist ${gist.id.take(8)}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (gist.files.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        gist.files.keys.forEach { k -> FilterChip(selected == k, { selected = k; text = gist.files[k]?.content.orEmpty() }, label = { Text(k) }) }
                    }
                    OutlinedTextField(text, { text = it }, modifier = Modifier.fillMaxWidth(), minLines = 6, maxLines = 14, textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp))
                    if (gist.files[selected]?.truncated == true) Text("This file is truncated by GitHub; editing is disabled.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = { Button(onClick = { vm.saveGistFile(gist.id, selected, text) }, enabled = text != gist.files[selected]?.content && gist.files[selected]?.truncated != true) { Text("Save") } },
            dismissButton = { Row { TextButton(onClick = { vm.deleteGist(gist.id) }) { Text("Delete", color = MaterialTheme.colorScheme.error) }; TextButton(onClick = { vm.closeGist() }) { Text("Close") } } }
        )
    }
    if (showNew) NewGistDialog(initialName = "", initialText = "", onDismiss = { showNew = false })  { d, n, c, p -> showNew = false; vm.createGist(d, n, c, p) }
}

@Composable
fun NewGistDialog(initialName: String, initialText: String, onDismiss: () -> Unit, onCreate: (desc: String, name: String, content: String, public: Boolean) -> Unit) {
    var desc by remember { mutableStateOf("") }; var name by remember { mutableStateOf(initialName) }
    var content by remember { mutableStateOf(initialText) }; var pub by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("New gist") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(desc, { desc = it }, label = { Text("Description") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(name, { name = it }, label = { Text("File name (e.g. notes.md)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(content, { content = it }, label = { Text("Content") }, minLines = 5, maxLines = 12, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) { Switch(pub, { pub = it }); Spacer(Modifier.width(8.dp)); Text(if (pub) "Public" else "Secret (only people with the link)") }
        } },
        confirmButton = { Button(onClick = { onCreate(desc, name, content, pub) }, enabled = name.isNotBlank() && content.isNotBlank()) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

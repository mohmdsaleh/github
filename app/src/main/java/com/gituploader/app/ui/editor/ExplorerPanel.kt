package com.gituploader.app.ui.editor

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import com.gituploader.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gituploader.app.ui.ExplorerState
import com.gituploader.app.ui.TreeFile
import com.gituploader.app.util.Fuzzy

data class ExplorerRow(val entry: TreeFile, val depth: Int)

fun buildExplorerRows(entries: List<TreeFile>, expanded: Set<String>, filter: String): List<ExplorerRow> {
    if (filter.isNotBlank()) {
        val files = entries.filter { !it.isDir }
        val byPath = files.associateBy { it.path }
        return Fuzzy.filter(filter, files.map { it.path }, 200).mapNotNull { byPath[it] }.map { ExplorerRow(it, 0) }
    }
    val children = entries.groupBy { it.path.substringBeforeLast('/', "") }
    val cmp = compareBy<TreeFile>({ !it.isDir }, { it.path.substringAfterLast('/').lowercase() })
    val out = ArrayList<ExplorerRow>()
    fun walk(parent: String, depth: Int) {
        children[parent]?.sortedWith(cmp)?.forEach { e ->
            out += ExplorerRow(e, depth)
            if (e.isDir && e.path in expanded) walk(e.path, depth + 1)
        }
    }
    walk("", 0)
    return out
}

/** Colour + glyph for a file type so the tree is quick to scan. */
fun fileBadge(name: String): Pair<String, Color> {
    val ext = name.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "kt", "kts" -> "K" to Color(0xFFA97BFF)
        "java" -> "J" to Color(0xFFE76F00)
        "js", "jsx", "mjs" -> "JS" to Color(0xFFF1DD35)
        "ts", "tsx" -> "TS" to Color(0xFF3178C6)
        "py" -> "PY" to Color(0xFF3776AB)
        "json" -> "{}" to Color(0xFFCBCB41)
        "xml", "html", "htm" -> "<>" to Color(0xFFE44D26)
        "css", "scss", "less" -> "#" to Color(0xFF42A5F5)
        "md", "markdown", "txt" -> "M↓" to Color(0xFF519ABA)
        "yml", "yaml" -> "Y" to Color(0xFFCB171E)
        "gradle" -> "G" to Color(0xFF02303A)
        "sh", "bat" -> "$" to Color(0xFF89E051)
        "png", "jpg", "jpeg", "gif", "webp", "svg" -> "🖼" to Color(0xFFA074C4)
        "c", "h", "cpp", "hpp" -> "C" to Color(0xFF599EFF)
        "go" -> "Go" to Color(0xFF00ADD8)
        "rs" -> "Rs" to Color(0xFFDEA584)
        "swift" -> "Sw" to Color(0xFFF05138)
        "sql" -> "DB" to Color(0xFFDAD8D8)
        else -> "" to Color(0xFF8B949E)
    }
}

@Composable
fun FileIcon(name: String) {
    val (glyph, color) = fileBadge(name)
    if (glyph.isEmpty()) {
        Icon(Icons.AutoMirrored.Filled.InsertDriveFile, null, tint = color, modifier = Modifier.size(18.dp))
    } else {
        Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
            Text(glyph, color = color, fontSize = if (glyph.length > 1) 9.sp else 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ExplorerPanel(
    repoName: String,
    explorer: ExplorerState,
    dirtyPaths: Set<String>,
    status: Map<String, String> = emptyMap(),
    onOpenFile: (String) -> Unit,
    onToggleDir: (String) -> Unit,
    onNewFile: (String) -> Unit,
    onNewFolder: (String) -> Unit,
    onRefresh: () -> Unit,
    onCollapseAll: () -> Unit,
    onRename: (TreeFile) -> Unit,
    onDelete: (TreeFile) -> Unit,
    onDownload: (TreeFile) -> Unit,
    onCopyPath: (String) -> Unit,
    onHistory: (String) -> Unit,
    onSearchIn: (String) -> Unit,
    onUploadFiles: (String) -> Unit,
    onUploadFolder: (String) -> Unit,
    onClose: () -> Unit
) {
    var filter by remember { mutableStateOf("") }
    var dialog by remember { mutableStateOf<Pair<String, Boolean>?>(null) } // folder to create in, isFolder
    val rows = remember(explorer.entries, explorer.expanded, filter) { buildExplorerRows(explorer.entries, explorer.expanded, filter) }
    var menuFor by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("EXPLORER", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            IconButton(onClick = { dialog = "" to false }, modifier = Modifier.size(34.dp)) { Icon(Icons.AutoMirrored.Filled.NoteAdd, "New file", Modifier.size(19.dp)) }
            IconButton(onClick = { dialog = "" to true }, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.CreateNewFolder, "New folder", Modifier.size(19.dp)) }
            IconButton(onClick = onRefresh, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.Refresh, "Refresh", Modifier.size(19.dp)) }
            IconButton(onClick = onCollapseAll, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.UnfoldLess, "Collapse all", Modifier.size(19.dp)) }
            IconButton(onClick = onClose, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.Close, "Close", Modifier.size(19.dp)) }
        }
        Text(repoName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 14.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        OutlinedTextField(
            value = filter,
            onValueChange = { filter = it },
            placeholder = { Text("Find file…", fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Default.Search, null, Modifier.size(18.dp)) },
            trailingIcon = { if (filter.isNotEmpty()) IconButton(onClick = { filter = "" }) { Icon(Icons.Default.Close, "Clear", Modifier.size(18.dp)) } },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)
        )
        HorizontalDivider()
        when {
            explorer.loading && explorer.entries.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            explorer.entries.isEmpty() -> Text("This repository is empty. Create a file with the button above.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> LazyColumn(Modifier.fillMaxSize()) {
                if (explorer.truncated) item { Text("Very large repository: the file list is partial.", Modifier.padding(10.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error) }
                items(rows, key = { it.entry.path }) { row ->
                    val e = row.entry
                    val name = if (filter.isNotBlank()) e.path else e.path.substringAfterLast('/')
                    val dirty = e.path in dirtyPaths
                    Box {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = { if (e.isDir) onToggleDir(e.path) else onOpenFile(e.path) },
                                    onLongClick = { menuFor = e.path }
                                )
                                .padding(start = (8 + row.depth * 14).dp, end = 2.dp)
                                .padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (e.isDir) {
                                Icon(
                                    if (e.path in explorer.expanded) Icons.Default.ExpandMore else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Icon(
                                    if (e.path in explorer.expanded) Icons.Default.FolderOpen else Icons.Default.Folder,
                                    null, Modifier.size(18.dp), tint = Color(0xFF90A4AE)
                                )
                            } else {
                                Spacer(Modifier.width(18.dp))
                                FileIcon(e.path.substringAfterLast('/'))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                name,
                                modifier = Modifier.weight(1f),
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (dirty || e.path in status) Color(0xFFE2C08D) else MaterialTheme.colorScheme.onSurface
                            )
                            val letter = if (dirty && e.path !in status) "M" else status[e.path]
                            if (letter != null) Text(
                                letter,
                                color = when (letter) { "A" -> Color(0xFF73C991); "R" -> Color(0xFF4FC1FF); else -> Color(0xFFE2C08D) },
                                fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 8.dp)
                            )
                        }
                        DropdownMenu(expanded = menuFor == e.path, onDismissRequest = { menuFor = null }) {
                            val folder = if (e.isDir) e.path else e.path.substringBeforeLast('/', "")
                            DropdownMenuItem(text = { Text("New file here") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.NoteAdd, null) }, onClick = { menuFor = null; dialog = folder to false })
                            DropdownMenuItem(text = { Text("New folder here") }, leadingIcon = { Icon(Icons.Default.CreateNewFolder, null) }, onClick = { menuFor = null; dialog = folder to true })
                            DropdownMenuItem(text = { Text("Upload files here") }, leadingIcon = { Icon(Icons.Default.UploadFile, null) }, onClick = { menuFor = null; onUploadFiles(folder) })
                            DropdownMenuItem(text = { Text("Upload folder here") }, leadingIcon = { Icon(Icons.Default.Add, null) }, onClick = { menuFor = null; onUploadFolder(folder) })
                            HorizontalDivider()
                            if (e.isDir) DropdownMenuItem(text = { Text("Search in folder") }, leadingIcon = { Icon(Icons.Default.Search, null) }, onClick = { menuFor = null; onSearchIn(e.path) })
                            DropdownMenuItem(text = { Text(if (e.isDir) "Download as ZIP" else "Download") }, leadingIcon = { Icon(Icons.Default.Download, null) }, onClick = { menuFor = null; onDownload(e) })
                            DropdownMenuItem(text = { Text("History") }, leadingIcon = { Icon(Icons.Default.History, null) }, onClick = { menuFor = null; onHistory(e.path) })
                            DropdownMenuItem(text = { Text("Copy path") }, leadingIcon = { Icon(Icons.Default.ContentCopy, null) }, onClick = { menuFor = null; onCopyPath(e.path) })
                            DropdownMenuItem(text = { Text("Rename / Move") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.DriveFileMove, null) }, onClick = { menuFor = null; onRename(e) })
                            DropdownMenuItem(
                                text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                onClick = { menuFor = null; onDelete(e) }
                            )
                        }
                    }
                }
            }
        }
    }

    dialog?.let { (folder, isFolder) ->
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(if (isFolder) "New folder" else "New file") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("In: /${folder}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    OutlinedTextField(
                        value = name, onValueChange = { name = it }, singleLine = true,
                        label = { Text(if (isFolder) "Folder name" else "File name (e.g. src/Util.kt)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (isFolder) Text("Git cannot store empty folders, so a .gitkeep file is committed inside it.", style = MaterialTheme.typography.labelSmall)
                    else Text("The file stays local until you commit it from the Changes tab.", style = MaterialTheme.typography.labelSmall)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val full = (if (folder.isEmpty()) name.trim() else folder + "/" + name.trim()).trim('/')
                    dialog = null
                    if (isFolder) onNewFolder(full) else onNewFile(full)
                }, enabled = name.isNotBlank()) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } }
        )
    }
}

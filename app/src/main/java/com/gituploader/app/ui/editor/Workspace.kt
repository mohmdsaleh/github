package com.gituploader.app.ui.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

enum class DocKind { LOADING, TEXT, IMAGE, BINARY, TOO_LARGE }

/** One open editor tab. Text is Compose state so typing never goes through the app-wide StateFlow. */
class TabDoc(initialPath: String) {
    /** Current path (changes when the file is moved/renamed before committing). */
    var path by mutableStateOf(initialPath)
    /** Path the file has in the repository (or null for brand-new files). */
    var originPath: String? = initialPath
    var kind by mutableStateOf(DocKind.LOADING)
    var sha: String? = null
    var isNew = false
    var size = 0L
    var imageBytes: ByteArray? = null
    var original by mutableStateOf("")
    var tfv by mutableStateOf(TextFieldValue(""))
    var readOnly by mutableStateOf(false)
    var preview by mutableStateOf(false)
    /** Offset the editor should scroll to / place the caret at once (search results, go-to-line). */
    var reveal by mutableStateOf<Int?>(null)
    /** "Shift" selection mode: moving the caret or tapping extends the selection from [anchor]. */
    var shiftMode by mutableStateOf(false)
    var anchor = 0
    var scrollY = 0
    /** Start lines (0-based) of the folded code blocks. */
    var folds by mutableStateOf(emptySet<Int>())
    /** Bookmarked lines (0-based). They are dropped when lines are added or removed. */
    var bookmarks by mutableStateOf(emptySet<Int>())
    /** Signature of the problem banner the user closed; the banner stays hidden until the problems change. */
    var dismissedLint by mutableStateOf<String?>(null)
    var error by mutableStateOf<String?>(null)

    private val history = ArrayList<String>()
    var histIndex by mutableIntStateOf(0)
    var histSize by mutableIntStateOf(1)

    val name: String get() = path.substringAfterLast('/')
    val isText: Boolean get() = kind == DocKind.TEXT
    val dirty: Boolean get() = isText && (isNew || tfv.text != original)
    val text: String get() = tfv.text

    fun loadText(text: String, blobSha: String?, size: Long, isNew: Boolean = false) {
        this.sha = blobSha
        this.size = size
        this.isNew = isNew
        if (isNew) originPath = null
        original = if (isNew) "" else text
        tfv = TextFieldValue(text)
        history.clear(); history.add(text); histIndex = 0; histSize = 1
        kind = DocKind.TEXT
    }

    fun markCommitted(newSha: String?, text: String) {
        sha = newSha ?: sha
        isNew = false
        originPath = path
        original = text
        size = text.toByteArray(Charsets.UTF_8).size.toLong()
    }

    fun pushHistory() {
        val t = tfv.text
        if (history.getOrNull(histIndex) == t) return
        while (history.size - 1 > histIndex) history.removeAt(history.size - 1)
        history.add(t)
        if (history.size > 200) history.removeAt(0)
        histIndex = history.size - 1
        histSize = history.size
    }

    val canUndo: Boolean get() = histIndex > 0
    val canRedo: Boolean get() = histIndex < histSize - 1

    fun undo() {
        pushHistory()
        if (histIndex > 0) {
            histIndex--
            val t = history[histIndex]
            tfv = TextFieldValue(t, TextRange(minOf(tfv.selection.start, t.length)))
        }
    }

    fun redo() {
        if (histIndex < history.size - 1) {
            histIndex++
            val t = history[histIndex]
            tfv = TextFieldValue(t, TextRange(minOf(tfv.selection.start, t.length)))
        }
    }

    /** Replaces the whole text as one undoable step. */
    fun replaceAll(newText: String) {
        pushHistory()
        tfv = TextFieldValue(newText, TextRange(minOf(tfv.selection.start, newText.length)))
        pushHistory()
    }

    fun discardChanges() {
        tfv = TextFieldValue(original)
        history.clear(); history.add(original); histIndex = 0; histSize = 1
    }
}

class PendingMove(val from: String, val sha: String, val size: Long = 0)
class PendingDelete(val sha: String, val size: Long = 0)

/**
 * File operations that are staged locally (like `git add/rm/mv`) and only become a commit
 * when the user commits from the Changes tab.
 */
class PendingChanges {
    /** path -> blob sha at the time it was staged */
    val deletes = mutableStateMapOf<String, PendingDelete>()
    /** new path -> origin */
    val moves = mutableStateMapOf<String, PendingMove>()
    /** new files uploaded from the device: path -> bytes */
    val adds = mutableStateMapOf<String, ByteArray>()

    val count: Int get() = deletes.size + moves.size + adds.size
    val isEmpty: Boolean get() = count == 0

    fun clear() {
        deletes.clear(); moves.clear(); adds.clear()
    }
}

/** Status letters shown in the tree: A added, R renamed/moved. */
class EffectiveTree(val entries: List<com.gituploader.app.ui.TreeFile>, val status: Map<String, String>)

/** The working tree = repository tree + staged operations + new local documents. */
fun effectiveTree(base: List<com.gituploader.app.ui.TreeFile>, pending: PendingChanges, docs: List<TabDoc>): EffectiveTree {
    val status = HashMap<String, String>()
    val files = LinkedHashMap<String, com.gituploader.app.ui.TreeFile>()
    for (e in base) if (!e.isDir) files[e.path] = e
    for (p in pending.deletes.keys) files.remove(p)
    for ((to, m) in pending.moves) {
        files.remove(m.from)
        files[to] = com.gituploader.app.ui.TreeFile(to, false, m.size, m.sha)
        status[to] = "R"
    }
    for ((p, b) in pending.adds) { files[p] = com.gituploader.app.ui.TreeFile(p, false, b.size.toLong()); status[p] = "A" }
    for (d in docs) if (d.isNew) { files[d.path] = com.gituploader.app.ui.TreeFile(d.path, false, 0); status[d.path] = "A" }
    val dirs = HashSet<String>()
    for (f in files.keys) {
        var parent = f.substringBeforeLast('/', "")
        while (parent.isNotEmpty() && dirs.add(parent)) parent = parent.substringBeforeLast('/', "")
    }
    val baseDirs = base.filter { it.isDir }.associateBy { it.path }
    val out = ArrayList<com.gituploader.app.ui.TreeFile>(files.size + dirs.size)
    out.addAll(files.values)
    for (d in dirs) out.add(baseDirs[d] ?: com.gituploader.app.ui.TreeFile(d, true))
    return EffectiveTree(out, status)
}

class FindState {
    var open by mutableStateOf(false)
    var query by mutableStateOf("")
    var replacement by mutableStateOf("")
    var caseSensitive by mutableStateOf(false)
    var useRegex by mutableStateOf(false)
    var current by mutableIntStateOf(0)

    /** null = no query, Result.failure = invalid regex. */
    fun compile(): Result<Regex>? {
        if (query.isEmpty()) return null
        return try {
            val opts = if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
            Result.success(Regex(com.gituploader.app.util.SearchEngine.toRegexSource(query, useRegex), opts + RegexOption.MULTILINE))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

class Workspace {
    val docs = mutableStateListOf<TabDoc>()
    var active by mutableIntStateOf(-1)
    val find = FindState()
    val pending = PendingChanges()
    /** Second file shown in the lower pane (split view). */
    var split by mutableStateOf<TabDoc?>(null)

    val changeCount: Int get() = docs.count { it.dirty } + pending.count

    val activeDoc: TabDoc? get() = docs.getOrNull(active)
    val dirtyDocs: List<TabDoc> get() = docs.filter { it.dirty }

    fun find(path: String): TabDoc? = docs.firstOrNull { it.path == path }

    fun activate(doc: TabDoc) {
        active = docs.indexOf(doc)
    }

    fun add(doc: TabDoc) {
        docs.add(doc)
        active = docs.lastIndex
    }

    fun close(doc: TabDoc) {
        val idx = docs.indexOf(doc)
        if (idx < 0) return
        docs.removeAt(idx)
        if (split === doc) split = null
        active = when {
            docs.isEmpty() -> -1
            idx < active -> active - 1
            active >= docs.size -> docs.lastIndex
            else -> active
        }
    }

    fun closeWhere(pred: (TabDoc) -> Boolean) {
        docs.filter(pred).forEach { close(it) }
    }

    fun clear() {
        docs.clear(); active = -1; pending.clear(); split = null
    }
}

/** Children of [dir] in the working tree, as list items for the Files tab (folders first). */
fun directoryListing(dir: String, tree: EffectiveTree): List<com.gituploader.app.data.GitHubContentItem> {
    val d = dir.trim('/')
    return tree.entries
        .filter { it.path.substringBeforeLast('/', "") == d }
        .map {
            com.gituploader.app.data.GitHubContentItem(
                name = it.path.substringAfterLast('/'), path = it.path, sha = it.sha,
                size = it.size, type = if (it.isDir) "dir" else "file"
            )
        }
        .sortedWith(compareBy({ it.type != "dir" }, { it.name.lowercase() }))
}

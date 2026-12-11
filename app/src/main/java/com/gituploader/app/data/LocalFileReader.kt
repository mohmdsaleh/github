package com.gituploader.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

object LocalFileReader {

    suspend fun readFiles(context: Context, uris: List<Uri>): List<StagedUploadItem.SingleFile> =
        withContext(Dispatchers.IO) {
            val result = mutableListOf<StagedUploadItem.SingleFile>()
            for (uri in uris) {
                val name = queryDisplayName(context, uri) ?: "file_${System.currentTimeMillis()}"
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: continue
                result.add(
                    StagedUploadItem.SingleFile(
                        uid = UUID.randomUUID().toString(),
                        file = LocalUploadFile(relativePath = name, bytes = bytes)
                    )
                )
            }
            result
        }

    suspend fun readFolderTree(context: Context, treeUri: Uri): StagedUploadItem.Folder =
        withContext(Dispatchers.IO) {
            val root = DocumentFile.fromTreeUri(context, treeUri)
                ?: throw IllegalStateException("Unable to read the selected folder.")
            val rootName = root.name?.takeIf { it.isNotBlank() } ?: "uploaded_folder"
            val collected = mutableListOf<LocalUploadFile>()

            fun traverse(dir: DocumentFile, prefix: String) {
                val children = dir.listFiles()
                for (child in children) {
                    val childName = child.name ?: continue
                    val relPath = if (prefix.isEmpty()) childName else "$prefix/$childName"
                    if (child.isDirectory) {
                        traverse(child, relPath)
                    } else if (child.isFile) {
                        val bytes = context.contentResolver.openInputStream(child.uri)
                            ?.use { it.readBytes() }
                        if (bytes != null) {
                            collected.add(LocalUploadFile(relativePath = relPath, bytes = bytes))
                        }
                    }
                }
            }

            traverse(root, "")
            StagedUploadItem.Folder(
                uid = UUID.randomUUID().toString(),
                folderName = rootName,
                files = collected
            )
        }

    /** Unpacks a ZIP picked on the device into a staged folder. */
    suspend fun readZip(context: Context, uri: Uri): StagedUploadItem.Folder = withContext(Dispatchers.IO) {
        val result = context.contentResolver.openInputStream(uri)?.use { com.gituploader.app.util.ZipImport.extract(it) }
            ?: throw IllegalStateException("Unable to open the selected ZIP.")
        val base = result.rootName ?: (queryDisplayName(context, uri) ?: "archive").removeSuffix(".zip").removeSuffix(".ZIP")
        StagedUploadItem.Folder(
            uid = UUID.randomUUID().toString(),
            folderName = base,
            files = result.files.map { (p, b) -> LocalUploadFile(relativePath = p, bytes = b) }
        )
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return cursor.getString(idx)
                }
            }
        return uri.lastPathSegment?.substringAfterLast('/')
    }
}

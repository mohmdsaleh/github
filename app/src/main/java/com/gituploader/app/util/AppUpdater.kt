package com.gituploader.app.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/** Everything needed to update the app from a GitHub Actions build without uninstalling it. */
object AppUpdater {

    fun versionName(ctx: Context): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"
    } catch (_: Exception) { "?" }

    @Suppress("DEPRECATION")
    fun versionCode(ctx: Context): Long = try {
        val i = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) i.longVersionCode else i.versionCode.toLong()
    } catch (_: Exception) { 0L }

    /** CI builds use versionCode = 1000 + GitHub run number. */
    fun installedRunNumber(ctx: Context): Int? = versionCode(ctx).let { if (it >= 1000) (it - 1000).toInt() else null }

    /** SHA-256 of the certificate this app is signed with ("AA:BB:…"). Two builds update each other only if equal. */
    @Suppress("DEPRECATION")
    fun signatureSha256(ctx: Context): String? = try {
        val sig = if (Build.VERSION.SDK_INT >= 28) {
            val info = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            info.signingInfo?.apkContentsSigners?.firstOrNull()
        } else {
            ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNATURES).signatures?.firstOrNull()
        }
        sig?.let { s -> MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString(":") { "%02X".format(it) } }
    } catch (_: Exception) { null }

    fun canInstall(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun updatesDir(ctx: Context): File = File(ctx.cacheDir, "updates").apply { mkdirs() }

    /** Pulls the first .apk out of an Actions artifact ZIP. */
    fun extractApk(zip: File, outDir: File, name: String): File {
        ZipInputStream(zip.inputStream().buffered()).use { zin ->
            var e = zin.nextEntry
            while (e != null) {
                if (!e.isDirectory && e.name.endsWith(".apk", ignoreCase = true)) {
                    val out = File(outDir, name)
                    out.outputStream().use { zin.copyTo(it) }
                    return out
                }
                e = zin.nextEntry
            }
        }
        throw IllegalStateException("The downloaded artifact does not contain an .apk file.")
    }

    fun install(ctx: Context, apk: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", apk)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    /** A cached APK is reusable if it is a non-empty, readable ZIP containing AndroidManifest.xml. */
    fun isValidApk(f: File): Boolean = try {
        f.isFile && f.length() > 0 && java.util.zip.ZipFile(f).use { z -> z.getEntry("AndroidManifest.xml") != null }
    } catch (_: Exception) { false }

    /** Deletes everything in [dir] except [keep] (old artifacts, partial downloads). */
    fun pruneExcept(dir: File, keep: String) { dir.listFiles()?.forEach { if (it.name != keep) it.delete() } }

    /** Signing certificate of an APK file (before installing it), same format as [signatureSha256]. */
    @Suppress("DEPRECATION")
    fun apkSignatureSha256(ctx: Context, apk: File): String? = try {
        val pi = if (Build.VERSION.SDK_INT >= 28) ctx.packageManager.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNING_CERTIFICATES)
        else ctx.packageManager.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNATURES)
        val sig = if (Build.VERSION.SDK_INT >= 28) pi?.signingInfo?.apkContentsSigners?.firstOrNull() else pi?.signatures?.firstOrNull()
        sig?.let { s -> MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString(":") { "%02X".format(it) } }
    } catch (_: Exception) { null }

    /** Deletes downloaded APKs / partial downloads older than [maxAgeMs]; returns the bytes freed. */
    fun cleanOld(dir: File, maxAgeMs: Long, now: Long = System.currentTimeMillis()): Long {
        var freed = 0L
        dir.listFiles()?.forEach { if (now - it.lastModified() > maxAgeMs) { freed += it.length(); it.delete() } }
        return freed
    }

    /** Deletes everything downloaded for installing; returns the bytes freed. */
    fun clearAll(dir: File): Long = cleanOld(dir, -1)
}

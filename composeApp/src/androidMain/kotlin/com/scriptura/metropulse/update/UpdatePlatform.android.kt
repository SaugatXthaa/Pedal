package com.scriptura.metropulse.update

import android.content.Intent
import androidx.core.content.FileProvider
import com.scriptura.metropulse.AppContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/* Android OTA plumbing: HTTPS fetch + download + system package installer. */

actual suspend fun httpGetString(url: String, readTimeoutMs: Int): String? = withContext(Dispatchers.IO) {
    runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 12_000
        c.readTimeout = readTimeoutMs
        c.instanceFollowRedirects = true
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.setRequestProperty("User-Agent", "MetroPulse-OTA/1.0")
        if (c.responseCode !in 200..299) null
        else c.inputStream.bufferedReader().use { it.readText() }
    }.getOrNull()
}

actual suspend fun httpPostString(
    url: String,
    body: String,
    contentType: String,
    bearerToken: String?,
    readTimeoutMs: Int,
): String? = withContext(Dispatchers.IO) {
    runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = 12_000
        c.readTimeout = readTimeoutMs
        c.doOutput = true
        c.instanceFollowRedirects = true
        c.setRequestProperty("Content-Type", contentType)
        c.setRequestProperty("Accept", "application/json")
        c.setRequestProperty("User-Agent", "MetroPulse-TunerAgent/1.0")
        if (!bearerToken.isNullOrEmpty()) {
            c.setRequestProperty("Authorization", "Bearer $bearerToken")
        }
        c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        if (c.responseCode !in 200..299) null
        else c.inputStream.bufferedReader().use { it.readText() }
    }.getOrNull()
}

actual suspend fun performUpdateInstall(releaseUrl: String, apkUrl: String): String? =
    withContext(Dispatchers.IO) {
        runCatching {
            val ctx = AppContext.get()
            val dir = File(ctx.filesDir, "updates").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() } // drop previous installers
            val out = File(dir, "MetroPulse-update.apk")
            val c = URL(apkUrl).openConnection() as HttpURLConnection
            c.connectTimeout = 15_000
            c.readTimeout = 120_000
            c.instanceFollowRedirects = true
            // Release assets redirect to objects.githubusercontent.com
            c.setRequestProperty("User-Agent", "MetroPulse-OTA/1.0")
            val code = c.responseCode
            if (code !in 200..299) {
                return@runCatching "Update server returned HTTP $code — try again later."
            }
            val expectedBytes = c.contentLengthLong // -1 when unknown
            c.inputStream.use { input -> out.outputStream().use { input.copyTo(it) } }
            // A truncated or error-page download would fail the installer
            // cryptically; guard against the obvious cases.
            if (out.length() < 1_000_000L) {
                out.delete()
                return@runCatching "Downloaded update looks incomplete — try again."
            }
            if (expectedBytes > 0 && out.length() != expectedBytes) {
                out.delete()
                return@runCatching "Download interrupted — try again."
            }
            // SIGNATURE GUARD — only an APK signed with THIS app's release key
            // may ever reach the installer. A tampered/MITM'd download (or a
            // lookalike file swapped onto the release) is refused here instead
            // of being offered to the user; package verifiers such as Play
            // Protect reward this kind of self-check and it protects the
            // update path against downgrade/injection abuse.
            if (!apkSignatureMatches(out)) {
                out.delete()
                return@runCatching "Downloaded update failed the signature check — try again later."
            }
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.updateprovider", out)
            ctx.startActivity(
                Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                },
            )
            null
        }.getOrElse { it.message ?: "Update download failed." }
    }

    /** True when the signing certificate of the APK file at [apk] matches the
     *  certificate this running app was signed with. Any failure (unreadable
     *  archive, API quirk) reads as a MISMATCH — the update is refused. */
    private fun apkSignatureMatches(apk: File): Boolean = runCatching {
        val ctx = AppContext.get()
        val pm = ctx.packageManager
        val installed = @Suppress("DEPRECATION")
        pm.getPackageInfo(ctx.packageName, android.content.pm.PackageManager.GET_SIGNATURES)
        val installedSig = installed.signatures?.firstOrNull() ?: return@runCatching false
        val archive = @Suppress("DEPRECATION")
        pm.getPackageArchiveInfo(apk.absolutePath, android.content.pm.PackageManager.GET_SIGNATURES)
        val archiveSig = archive?.signatures?.firstOrNull() ?: return@runCatching false
        installedSig.toCharsString() == archiveSig.toCharsString()
    }.getOrDefault(false)

actual fun openInBrowser(url: String) {
    runCatching {
        val ctx = AppContext.get()
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

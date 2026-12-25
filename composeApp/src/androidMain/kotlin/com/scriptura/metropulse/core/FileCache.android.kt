package com.scriptura.metropulse.core

import com.scriptura.metropulse.AppContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/* Android file cache under cacheDir. */

actual fun cacheReadFile(name: String): String? = runCatching {
    val f = File(AppContext.get().cacheDir, name)
    if (f.exists()) f.readText() else null
}.getOrNull()

actual fun cacheWriteFile(name: String, content: String) {
    runCatching {
        File(AppContext.get().cacheDir, name).writeText(content)
    }
}

actual fun cacheDeleteFile(name: String) {
    runCatching {
        File(AppContext.get().cacheDir, name).delete()
    }
}

/* ── binary cache (Audio Bible recordings) ─────────────────────────────── */

actual fun cacheBinaryPath(name: String): String? = runCatching {
    File(AppContext.get().cacheDir, name).absolutePath
}.getOrNull()

actual fun cacheFileExists(name: String): Boolean = runCatching {
    val f = File(AppContext.get().cacheDir, name)
    f.exists() && f.length() > 0
}.getOrNull() ?: false

actual suspend fun httpDownloadToFile(
    url: String,
    name: String,
    onProgress: (Float) -> Unit,
): Boolean = withContext(Dispatchers.IO) {
    /* v1.39.3: explicit cleanup — an exception mid-download (network drop,
     * swallowed CancellationException inside the old runCatching) left the
     * .part temp file orphaned in cacheDir forever. */
    val f = File(AppContext.get().cacheDir, name)
    val tmp = File(AppContext.get().cacheDir, "$name.part")
    try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 60_000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "MetroPulse-AudioBible/1.0")
        val code = c.responseCode
        if (code !in 200..299) {
            tmp.delete()
            return@withContext false
        }
        val total = c.contentLengthLong // -1 when unknown
        c.inputStream.use { input ->
            tmp.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var read = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    read += n
                    if (total > 0) onProgress((read.toDouble() / total).toFloat().coerceIn(0f, 1f))
                }
            }
        }
        // sanity: a chapter recording is always > 100 KB — a truncated
        // download must never be cached as a playable file
        if (tmp.length() < 100_000) {
            tmp.delete()
            return@withContext false
        }
        if (!tmp.renameTo(f)) {
            f.outputStream().use { out -> tmp.inputStream().use { it.copyTo(out) } }
            tmp.delete()
        }
        onProgress(1f)
        true
    } catch (c: kotlinx.coroutines.CancellationException) {
        tmp.delete()
        throw c
    } catch (_: Throwable) {
        tmp.delete()
        false
    }
}

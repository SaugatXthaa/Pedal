package com.scriptura.metropulse.core

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSURLSession
import platform.Foundation.create
import platform.Foundation.dataTaskWithRequest
import platform.Foundation.dataUsingEncoding
import platform.Foundation.writeToFile
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/* iOS file cache under NSCachesDirectory. */

private fun cachePath(name: String): String? = runCatching {
    val dir = NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true)
        .firstOrNull() as? String ?: return null
    dir.trimEnd('/') + "/" + name
}.getOrNull()

actual fun cacheReadFile(name: String): String? = runCatching {
    val path = cachePath(name) ?: return null
    val data = NSData.create(contentsOfFile = path) ?: return null
    NSString.create(data = data, encoding = NSUTF8StringEncoding)?.toString()
}.getOrNull()

actual fun cacheWriteFile(name: String, content: String) {
    runCatching {
        val path = cachePath(name) ?: return
        NSString.create(string = content).dataUsingEncoding(NSUTF8StringEncoding)?.let {
            it.writeToFile(path, atomically = true)
        }
    }
}

@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
actual fun cacheDeleteFile(name: String) {
    runCatching {
        cachePath(name)?.let { platform.Foundation.NSFileManager.defaultManager.removeItemAtPath(it, null) }
    }
}

/* ── binary cache (Audio Bible recordings) ─────────────────────────────── */

actual fun cacheBinaryPath(name: String): String? = cachePath(name)

@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
actual fun cacheFileExists(name: String): Boolean = runCatching {
    val path = cachePath(name) ?: return false
    /* v1.39.3: attributesOfItemAtPath size check — the old body loaded the
     * ENTIRE multi-MB MP3 into memory (NSData.create(contentsOfFile:)) just
     * to test existence, on every AudioBible guard call. */
    val fm = NSFileManager.defaultManager
    if (!fm.fileExistsAtPath(path)) return false
    val attrs = fm.attributesOfItemAtPath(path, null)
    val size = attrs?.get(platform.Foundation.NSFileSize) as? ULong ?: 0uL
    size > 0uL
}.getOrNull() ?: false

@OptIn(ExperimentalForeignApi::class)
actual suspend fun httpDownloadToFile(
    url: String,
    name: String,
    onProgress: (Float) -> Unit,
): Boolean = suspendCancellableCoroutine { cont ->
    try {
        val path = cachePath(name)
        if (path == null) {
            cont.resume(false)
            return@suspendCancellableCoroutine
        }
        val tmp = "$path.part"
        val nsUrl = NSURL.URLWithString(url)
        if (nsUrl == null) {
            cont.resume(false)
            return@suspendCancellableCoroutine
        }
        // the old implementation used NSData.dataWithContentsOfURL — a BLOCKING
        // one-shot fetch with NO timeout control: offline, the failure could
        // take the session-default ~60 s before the reader fell back to the
        // device voice (user: "audio bible is still not working properly when
        // offline mode"). A real NSURLSession task with an explicit 10 s
        // request timeout fails the download in seconds offline, never blocks
        // a worker thread, and is cancelled the moment the coroutine dies —
        // the exact pattern the OTA fetcher (UpdatePlatform.ios.kt) verified
        // against the iOS CI compile.
        val request = NSMutableURLRequest.requestWithURL(nsUrl).apply {
            setTimeoutInterval(10.0)
        }
        val task = NSURLSession.sharedSession.dataTaskWithRequest(
            request = request,
            completionHandler = { data, response, _ ->
                val ok = (response as? NSHTTPURLResponse)?.statusCode?.let { it in 200..299 } ?: false
                var written = false
                val d: NSData? = data
                if (ok && d != null && d.length >= 100_000uL) {
                    // sanity: a chapter recording is always > 100 KB — an error
                    // page or truncated body must never be cached as playable
                    written = runCatching {
                        d.writeToFile(tmp, atomically = true)
                        NSFileManager.defaultManager.removeItemAtPath(path, null)
                        NSFileManager.defaultManager.moveItemAtPath(tmp, toPath = path, error = null)
                    }.getOrDefault(false)
                }
                // resuming twice (completion racing cancellation) throws —
                // swallow it; a cancelled continuation must not take the app down
                runCatching { cont.resume(written) }
            },
        )
        cont.invokeOnCancellation {
            runCatching { task.cancel() }
        }
        task.resume()
    } catch (_: Throwable) {
        runCatching { cont.resume(false) }
    }
}

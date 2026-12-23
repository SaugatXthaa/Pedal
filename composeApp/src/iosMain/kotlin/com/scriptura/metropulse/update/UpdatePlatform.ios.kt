package com.scriptura.metropulse.update

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.allocArrayOf
import kotlinx.cinterop.memScoped
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSURLResponse
import platform.Foundation.NSURLSession
import platform.Foundation.create
import platform.Foundation.dataTaskWithRequest
import platform.Foundation.setAllHTTPHeaderFields
import platform.Foundation.setHTTPBody
import platform.Foundation.setHTTPMethod
import platform.UIKit.UIApplication
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.coroutines.resume

/* iOS OTA plumbing: HTTPS fetch + Safari hand-off. Unsigned dev IPAs cannot
 * be installed in-app, so "install" opens the GitHub release page where the
 * user downloads the IPA and sideloads it (AltStore / Sideloadly / xtool). */

/* v1.9.5: the old implementation read NSData(contentsOfURL:) — a BLOCKING
 * call with the OS-default ~60 s timeout. The launch OTA check therefore
 * held the "ota-start" forensic stage for up to a minute, and any kill
 * inside that window looked like a silent crash at startup. Now a real
 * NSURLSession task carries the caller's timeout, never blocks a worker
 * thread, and is cancelled the moment the coroutine dies. */

@OptIn(ExperimentalForeignApi::class)
actual suspend fun httpGetString(url: String, readTimeoutMs: Int): String? =
    suspendCancellableCoroutine { cont ->
        try {
            val nsUrl = NSURL.URLWithString(url)
            if (nsUrl == null) {
                cont.resume(null)
                return@suspendCancellableCoroutine
            }
            val request = NSMutableURLRequest.requestWithURL(nsUrl).apply {
                setTimeoutInterval(readTimeoutMs / 1000.0)
            }
            val session = NSURLSession.sharedSession
            val task = session.dataTaskWithRequest(
                request = request,
                completionHandler = { data, _, _ ->
                    val text = data?.let {
                        NSString.create(data = it, encoding = NSUTF8StringEncoding)
                    }?.toString()
                    // resuming twice (completion racing cancellation) throws —
                    // swallow it; a cancelled continuation must not take the
                    // app down
                    runCatching { cont.resume(text) }
                },
            )
            cont.invokeOnCancellation {
                runCatching { task.cancel() }
            }
            task.resume()
        } catch (_: Throwable) {
            runCatching { cont.resume(null) }
        }
    }

@OptIn(ExperimentalForeignApi::class)
actual suspend fun httpPostString(
    url: String,
    body: String,
    contentType: String,
    bearerToken: String?,
    readTimeoutMs: Int,
): String? = suspendCancellableCoroutine { cont ->
    try {
        val nsUrl = NSURL.URLWithString(url)
        if (nsUrl == null) {
            cont.resume(null)
            return@suspendCancellableCoroutine
        }
        val payload = memScoped {
            val bytes = body.encodeToByteArray()
            NSData.create(bytes = allocArrayOf(bytes), length = bytes.size.toULong())
        }
        // the mutable-request mutators (setHTTPMethod / setAllHTTPHeaderFields /
        // setHTTPBody) are ObjC category methods that K/N exposes as top-level
        // EXTENSIONS of platform.Foundation — they need the explicit imports
        // above and an explicit receiver (CI-refuted: without the import every
        // form — method, Swift-style property — is unresolved)
        val headers: Map<Any?, Any?> = buildMap {
            put("Content-Type", contentType)
            put("Accept", "application/json")
            put("User-Agent", "MetroPulse-TunerAgent/1.0")
            if (!bearerToken.isNullOrEmpty()) put("Authorization", "Bearer $bearerToken")
        }
        val request = NSMutableURLRequest.requestWithURL(nsUrl)
        request.setTimeoutInterval(readTimeoutMs / 1000.0)
        request.setHTTPMethod("POST")
        request.setAllHTTPHeaderFields(headers)
        request.setHTTPBody(payload)
        val session = NSURLSession.sharedSession
        val task = session.dataTaskWithRequest(
            request = request,
            completionHandler = { data, response, _ ->
                val ok = (response as? NSHTTPURLResponse)?.statusCode?.let { it in 200..299 } ?: false
                val text = if (ok) data?.let {
                    NSString.create(data = it, encoding = NSUTF8StringEncoding)
                }?.toString() else null
                // resuming twice (completion racing cancellation) throws —
                // swallow it; a cancelled continuation must not take the
                // app down
                runCatching { cont.resume(text) }
            },
        )
        cont.invokeOnCancellation {
            runCatching { task.cancel() }
        }
        task.resume()
    } catch (_: Throwable) {
        runCatching { cont.resume(null) }
    }
}

actual suspend fun performUpdateInstall(releaseUrl: String, apkUrl: String): String? {
    openInBrowser(releaseUrl)
    return null
}

actual fun openInBrowser(url: String) {
    runCatching {
        val nsUrl = NSURL.URLWithString(url) ?: return
        // openURL must be called on the main thread; dispatch when we're not
        // (e.g. after a background download coroutine resumes on Default).
        dispatch_async(dispatch_get_main_queue()) {
            UIApplication.sharedApplication.openURL(
                nsUrl,
                options = emptyMap<Any?, Any?>(),
                completionHandler = null,
            )
        }
    }
}

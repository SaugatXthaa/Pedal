package com.scriptura.metropulse.update

/* Platform plumbing for in-app OTA updates (Android installer vs iOS Safari). */

/** GETs a text resource over HTTPS, or null on failure. [readTimeoutMs]
 *  controls the socket read timeout — multi-MB songbook JSON files need far
 *  more headroom on slow mobile networks than small API calls. */
expect suspend fun httpGetString(url: String, readTimeoutMs: Int): String?

/** POSTs [body] (UTF-8 text, usually JSON) to [url] and returns the response
 *  body text, or null on failure. Used by the tuner's AI agent client
 *  (OpenAI-compatible chat-completions endpoints). */
expect suspend fun httpPostString(
    url: String,
    body: String,
    contentType: String = "application/json",
    bearerToken: String? = null,
    readTimeoutMs: Int = 30_000,
): String?

/**
 * Installs the update.
 * Android — downloads [apkUrl] to app storage and opens the system installer.
 * iOS — opens [releaseUrl] (the GitHub release page) in Safari, because
 * unsigned dev IPAs cannot be installed in-app.
 * Returns null on success, or a human-readable error message.
 */
expect suspend fun performUpdateInstall(releaseUrl: String, apkUrl: String): String?

/** Opens a URL in the platform browser. */
expect fun openInBrowser(url: String)

package com.scriptura.metropulse.core

/* Simple on-disk cache for downloaded content (songbooks, bible chapters).
 * Android: filesDir/cache; iOS: NSCachesDirectory. Cache files may vanish at
 * any time — everything here must treat a missing file as a cache miss. */

expect fun cacheReadFile(name: String): String?

expect fun cacheWriteFile(name: String, content: String)

expect fun cacheDeleteFile(name: String)

/* ── binary cache (Audio Bible recordings) ─────────────────────────────── */

/** Absolute path of a cache file (existing or not) — the platform players
 *  (MediaPlayer / AVPlayer) read cached MP3s straight from this path.
 *  Null when the platform cache directory cannot be resolved. */
expect fun cacheBinaryPath(name: String): String?

/** True when the named cache file exists and is non-empty. */
expect fun cacheFileExists(name: String): Boolean

/** Streams [url] into the cache file [name] (binary-safe). Reports 0..1
 *  progress through [onProgress] when the server sends a content length
 *  (iOS reports once at completion). Returns false on any network/IO error
 *  and clears the partial file. */
expect suspend fun httpDownloadToFile(
    url: String,
    name: String,
    onProgress: (Float) -> Unit,
): Boolean

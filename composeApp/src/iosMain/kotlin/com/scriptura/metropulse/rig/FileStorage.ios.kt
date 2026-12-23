/* FileStorage.ios.kt — NSFileManager backed preset/rigpack file access.
   Presets and rig packs live under Documents/rig-assets so the user can
   reach them from the Files app. */
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

import platform.posix.remove

package com.scriptura.metropulse.rig

import platform.Foundation.NSData
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSUserDomainMask
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned

actual fun rigPresetsDir(): String = rigAssetsDir() + "/presets"

actual fun rigAssetsDir(): String =
    (NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true)
        .firstOrNull() as? String)?.plus("/rig-assets") ?: "rig-assets"

actual fun rigWriteText(path: String, content: String): Boolean = runCatching {
    /* SDK 26 dropped NSString dataUsingEncoding AND NSData writeToFile from
     * the bindings — write through POSIX stdio instead (stable across SDKs,
     * UTF-8 bytes exactly as the reader decodes them). */
    val bytes = content.encodeToByteArray()
    bytes.usePinned { pinned ->
        val fd = platform.posix.fopen(path, "wb") ?: return@usePinned false
        val written = platform.posix.fwrite(
            pinned.addressOf(0), 1uL, bytes.size.toULong(), fd,
        )
        platform.posix.fclose(fd)
        written == bytes.size.toULong()
    } ?: false
}.isSuccess

actual fun rigReadText(path: String): String? = runCatching {
    val data = NSData.create(contentsOfFile = path) ?: return@runCatching null
    NSString.create(data = data, encoding = NSUTF8StringEncoding) as? String
}.getOrNull()

actual fun rigListFiles(dir: String): List<String> = runCatching {
    val items = NSFileManager.defaultManager.contentsOfDirectoryAtPath(dir, error = null)
    (items as? List<*>)?.filterIsInstance<String>() ?: emptyList()
}.getOrDefault(emptyList())

actual fun rigEnsureDir(path: String): Boolean = runCatching {
    NSFileManager.defaultManager.createDirectoryAtPath(
        path, withIntermediateDirectories = true, attributes = null, error = null,
    )
}.getOrDefault(false)

actual fun rigDeleteFile(path: String): Boolean = runCatching {
    platform.posix.remove(path) == 0
}.getOrDefault(false)

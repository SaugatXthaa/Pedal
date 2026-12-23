/* FileStorage.ios.kt — NSFileManager backed preset/rigpack file access.
   Presets and rig packs live under Documents/rig-assets so the user can
   reach them from the Files app. */
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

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
    /* SDK 26 dropped NSString dataUsingEncoding from the bindings — encode
     * from Kotlin bytes instead (UTF-8, exactly what the reader decodes). */
    val bytes = content.encodeToByteArray()
    val data = bytes.usePinned { pinned ->
        NSData.create(bytes = pinned.addressOf(0), length = bytes.size.toULong())
    }
    data?.writeToFile(path, atomically = true) == true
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

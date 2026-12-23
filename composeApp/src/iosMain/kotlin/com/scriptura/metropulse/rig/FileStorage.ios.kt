/* FileStorage.ios.kt — NSFileManager backed preset/rigpack file access
   (documents/RigPresets). Part of the Tetrad stage integration. */
package com.scriptura.metropulse.rig

import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask

private fun iosBaseDir(): String {
    val dirs = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true)
    return (dirs.firstOrNull() as? String) ?: NSFileManager.defaultManager.currentDirectoryPath
}

actual fun rigPresetsDir(): String = iosBaseDir() + "/RigPresets"
actual fun rigAssetsDir(): String = iosBaseDir() + "/RigAssets"
actual fun rigWriteText(path: String, content: String): Boolean = runCatching {
    val dir = path.substringBeforeLast('/')
    if (dir.isNotEmpty()) NSFileManager.defaultManager.createDirectoryAtPath(dir, true, emptyMap(), null)
    NSFileManager.defaultManager.createFileAtPath(path, content.encodeToByteArray(), null)
}.getOrDefault(false)
actual fun rigReadText(path: String): String? = runCatching {
    val data = NSFileManager.defaultManager.contentsAtPath(path) ?: return null
    val bytes = ByteArray(data.length.toInt())
    data.getBytes(bytes, data.length.toULong())
    bytes.decodeToString()
}.getOrNull()
actual fun rigListFiles(dir: String): List<String> = runCatching {
    NSFileManager.defaultManager.contentsOfDirectoryAtPath(dir, null)?.toList() ?: emptyList()
}.getOrDefault(emptyList())
actual fun rigEnsureDir(path: String): Boolean = runCatching {
    NSFileManager.defaultManager.createDirectoryAtPath(path, true, emptyMap(), null)
}.getOrDefault(false)
actual fun rigDeleteFile(path: String): Boolean = runCatching {
    NSFileManager.defaultManager.removeItemAtPath(path, null)
}.getOrDefault(false)

/* FileStorage.android.kt — java.io backed preset/rigpack file access. */
package com.scriptura.metropulse.rig

import java.io.File

actual fun rigPresetsDir(): String = File(AppContextHolder.get().filesDir, "presets").absolutePath
actual fun rigAssetsDir(): String = File(AppContextHolder.get().filesDir, "rig-assets").absolutePath
actual fun rigWriteText(path: String, content: String): Boolean = runCatching {
    File(path).parentFile?.mkdirs(); File(path).writeText(content)
}.isSuccess
actual fun rigReadText(path: String): String? = runCatching { File(path).readText() }.getOrNull()
actual fun rigListFiles(dir: String): List<String> = runCatching { File(dir).list()?.toList() ?: emptyList() }.getOrDefault(emptyList())
actual fun rigEnsureDir(path: String): Boolean = runCatching { File(path).mkdirs() }.isSuccess
actual fun rigDeleteFile(path: String): Boolean = runCatching { java.io.File(path).delete() }.getOrDefault(false)

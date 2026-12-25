/* PresetRepository.kt — unlimited local presets (presets/<id>.json, one file
   per preset) + self-contained .rigpack import/export. Offline: only the
   PlatformFileStorage abstraction touches the disk. */
package com.scriptura.metropulse.rig

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/* platform file access (android actual: java.io, ios actual: NSFileManager) */
expect fun rigPresetsDir(): String
expect fun rigAssetsDir(): String
expect fun rigWriteText(path: String, content: String): Boolean
expect fun rigReadText(path: String): String?
expect fun rigListFiles(dir: String): List<String>
expect fun rigEnsureDir(path: String): Boolean
expect fun rigDeleteFile(path: String): Boolean

class PresetRepository(private val rig: LiveRigManager) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val dir get() = rigPresetsDir()

    init { rigEnsureDir(dir) }

    fun savePreset(preset: RigPreset): Boolean =
        rigWriteText("$dir/${preset.id}.json", json.encodeToString(preset))

    fun loadPreset(id: String): RigPreset? =
        rigReadText("$dir/$id.json")?.let { runCatching { json.decodeFromString<RigPreset>(it) }.getOrNull() }

    /* v1.39.3: skip dot-files — the Tetrad UI prefs live in this directory as
       .tetrad-ui.json and used to surface as a bogus ".tetrad-ui" preset
       entry (wrong bank math, "Could not load preset" on tap). */
    fun listPresetIds(): List<String> =
        rigListFiles(dir).filter { it.endsWith(".json") && !it.startsWith(".") }
            .map { it.removeSuffix(".json") }.sorted()

    fun loadIntoLive(id: String): Boolean {
        val p = loadPreset(id) ?: return false
        rig.loadPreset(p)
        return true
    }

    /* ── .rigpack: preset JSON + lane matrix + MIDI map + asset manifest ── */
    fun exportRigpack(path: String, preset: RigPreset): Boolean {
        val assets = preset.lanes.flatten().filterNotNull().mapNotNull { it.asset }.distinct()
        val pack = RigPack(preset = preset, assets = assets)
        return rigWriteText(path, json.encodeToString(pack))
    }

    fun importRigpack(text: String): RigPreset? {
        val pack = runCatching { json.decodeFromString<RigPack>(text) }.getOrNull() ?: return null
        if (pack.format != "rigpack") return null
        rig.loadPreset(pack.preset)
        savePreset(pack.preset)
        return pack.preset
    }
}

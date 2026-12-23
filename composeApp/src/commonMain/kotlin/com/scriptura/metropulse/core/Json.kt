package com.scriptura.metropulse.core

/* Minimal JSON tree used by the Bible / Songs / Chords content loaders.
 * Parsing is platform-native (org.json on Android, NSJSONSerialization on
 * iOS) — battle-tested for the multi-MB songbook files, no extra dependency. */

sealed class JsonNode {
    data class Obj(val map: Map<String, JsonNode>) : JsonNode()
    data class Arr(val items: List<JsonNode>) : JsonNode()
    data class Str(val value: String) : JsonNode()
    data class Num(val value: Double) : JsonNode()
    data class Bool(val value: Boolean) : JsonNode()
    data object Null : JsonNode()
}

/** Parses [text] into a [JsonNode] tree, or null on malformed input. */
expect fun parseJson(text: String): JsonNode?

/* ── convenience accessors (null-safe chaining) ─────────────────────────── */

fun JsonNode?.asObjMap(): Map<String, JsonNode>? = (this as? JsonNode.Obj)?.map

fun JsonNode?.asArrItems(): List<JsonNode>? = (this as? JsonNode.Arr)?.items

fun JsonNode?.asStr(): String? = (this as? JsonNode.Str)?.value

fun JsonNode?.asNum(): Double? = (this as? JsonNode.Num)?.value

fun JsonNode?.asInt(): Int? = asNum()?.toInt()

fun JsonNode?.asBool(): Boolean? = (this as? JsonNode.Bool)?.value

/** obj[key] as JsonNode (null when missing). */
operator fun JsonNode?.get(key: String): JsonNode? = asObjMap()?.get(key)

/** obj[key] as String (null when missing or not a string). */
fun JsonNode?.str(key: String): String? = this?.get(key).asStr()

/** obj[key] as Int (null when missing or not a number). */
fun JsonNode?.int(key: String): Int? = this?.get(key).asInt()

/** obj[key] as List<JsonNode> (null when missing or not an array). */
fun JsonNode?.arr(key: String): List<JsonNode>? = this?.get(key).asArrItems()

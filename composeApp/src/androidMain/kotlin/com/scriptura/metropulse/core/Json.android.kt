package com.scriptura.metropulse.core

import org.json.JSONArray
import org.json.JSONObject

/* Android JSON parsing via org.json (bundled with the runtime). */

actual fun parseJson(text: String): JsonNode? = try {
    convert(if (text.trimStart().startsWith("[")) JSONArray(text) else JSONObject(text))
} catch (_: Exception) {
    null
}

private fun convert(v: Any?): JsonNode = when (v) {
    null, JSONObject.NULL -> JsonNode.Null
    is String -> JsonNode.Str(v)
    is Boolean -> JsonNode.Bool(v)
    is Int -> JsonNode.Num(v.toDouble())
    is Long -> JsonNode.Num(v.toDouble())
    is Double -> JsonNode.Num(v)
    is JSONObject -> JsonNode.Obj(v.keys().asSequence().associate { it to convert(v.opt(it)) })
    is JSONArray -> JsonNode.Arr((0 until v.length()).map { convert(v.opt(it)) })
    else -> JsonNode.Str(v.toString())
}

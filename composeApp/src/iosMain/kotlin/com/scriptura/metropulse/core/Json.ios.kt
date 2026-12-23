package com.scriptura.metropulse.core

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSArray
import platform.Foundation.NSDictionary
import platform.Foundation.NSJSONSerialization
import platform.Foundation.NSNull
import platform.Foundation.NSNumber
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding

/* iOS JSON parsing via NSJSONSerialization (Foundation). */

@OptIn(ExperimentalForeignApi::class)
actual fun parseJson(text: String): JsonNode? = try {
    val data = NSString.create(string = text).dataUsingEncoding(NSUTF8StringEncoding) ?: return null
    val obj = NSJSONSerialization.JSONObjectWithData(data, options = 0uL, error = null) ?: return null
    convert(obj)
} catch (_: Exception) {
    null
}

private fun convert(v: Any?): JsonNode = when (v) {
    null, is NSNull -> JsonNode.Null
    is NSString -> JsonNode.Str(v.toString())
    is NSNumber -> JsonNode.Num(v.doubleValue)
    is NSArray -> JsonNode.Arr((v as List<*>).map { convert(it) })
    is NSDictionary -> {
        val m = LinkedHashMap<String, JsonNode>()
        (v as Map<*, *>).forEach { (k, value) ->
            (k as? NSString)?.let { m[it.toString()] = convert(value) }
        }
        JsonNode.Obj(m)
    }
    else -> JsonNode.Str(v.toString())
}

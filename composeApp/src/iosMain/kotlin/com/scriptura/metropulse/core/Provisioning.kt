package com.scriptura.metropulse.core

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readBytes
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.create

/* Reads the embedded.mobileprovision inside the installed .app and extracts
 * the fields the silent-kill verdict needs: profile name, team, expiry,
 * push entitlement and provisioned-device count. The file is a CMS blob
 * wrapping a plain XML plist — the plist region is pure ASCII, so it can be
 * sliced out by byte markers and read without any CMS/PList API. This gives
 * the on-device diagnostic the USER'S OWN signing facts: an expired profile,
 * a shared/enterprise team or a push entitlement are each visible directly
 * in the app's diagnostic report. */

data class ProvisionInfo(
    val name: String?,
    val teamName: String?,
    val createdMs: Long?,
    val expiresMs: Long?,
    val apsEnvironment: String?,
    val provisionedDevices: Int?,
    val taskAllow: Boolean?,
) {
    val expired: Boolean
        get() = expiresMs != null && epochMillis() >= expiresMs

    val isDevelopment: Boolean
        get() = taskAllow == true

    fun describe(): String = buildString {
        append("Profile: ").append(name ?: "?")
        teamName?.let { append("  ·  team ").append(it) }
        expiresMs?.let { append("  ·  expires ").append(formatIsoDate(it)) }
        if (expired) append("  ·  EXPIRED")
        append("\nProvisioning type: ")
        when {
            isDevelopment -> append("development (get-task-allow=true)")
            taskAllow == false -> append("distribution")
            else -> append("unknown")
        }
        apsEnvironment?.let { append("\naps-environment: ").append(it) }
        provisionedDevices?.let { append("\nProvisioned devices: ").append(it) }
    }
}

@OptIn(ExperimentalForeignApi::class)
fun readProvisionInfo(): ProvisionInfo? = runCatching {
    val path = NSBundle.mainBundle.pathForResource("embedded", ofType = "mobileprovision")
        ?: return null
    val data = NSData.create(contentsOfFile = path) ?: return null
    val xml = sliceAsciiPlist(data.toByteArray()) ?: return null
    parseProvisionPlist(xml)
}.getOrNull()

/* NSData→ByteArray pattern (CPointer readBytes — no version-fragile
 * streaming APIs). */
@OptIn(ExperimentalForeignApi::class)
private fun NSData.toByteArray(): ByteArray {
    val n = length.toInt()
    if (n <= 0) return ByteArray(0)
    val src = bytes ?: return ByteArray(n)
    return src.readBytes(n)
}

/** Cuts "<?xml … </plist>" (pure ASCII inside the CMS blob) out of the file. */
private fun sliceAsciiPlist(bytes: ByteArray): String? {
    val startMarker = "<?xml"
    val endMarker = "</plist>"
    var start = indexOfAscii(bytes, startMarker, 0)
    if (start < 0) return null
    val end = indexOfAscii(bytes, endMarker, start)
    if (end < 0) return null
    val endInclusive = end + endMarker.length
    if (endInclusive > bytes.size) return null
    return bytes.copyOfRange(start, endInclusive).decodeToString()
}

private fun indexOfAscii(bytes: ByteArray, needle: String, from: Int): Int {
    if (needle.isEmpty() || bytes.size < needle.length) return -1
    var i = from.coerceAtLeast(0)
    outer@ while (i <= bytes.size - needle.length) {
        for (j in needle.indices) {
            if (bytes[i + j] != needle[j].code.toByte()) {
                i++
                continue@outer
            }
        }
        return i
    }
    return -1
}

private fun parseProvisionPlist(xml: String): ProvisionInfo {
    fun afterKey(key: String): String? {
        // <key>NAME</key>\n <string>VALUE</string> — first occurrence
        val m = Regex("<key>\\s*$key\\s*</key>\\s*<string>([^<]*)</string>")
            .find(xml)
        return m?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
    }

    val name = afterKey("Name")
    val teamName = afterKey("TeamName")
    val created = afterKey("CreationDate")?.parseIsoDate()
    val expires = afterKey("ExpirationDate")?.parseIsoDate()

    val apsEnv = Regex("<key>aps-environment</key>\\s*<string>([^<]+)</string>")
        .find(xml)?.groupValues?.get(1)?.trim()

    val deviceCount = Regex("<key>ProvisionedDevices</key>\\s*<array>([\\s\\S]*?)</array>")
        .find(xml)?.groupValues?.get(1)
        ?.let { body -> Regex("<string>").findAll(body).count().takeIf { it > 0 } }

    val taskAllow = Regex("<key>get-task-allow</key>\\s*<(true|false)/>")
        .find(xml)?.groupValues?.get(1) == "true"

    return ProvisionInfo(
        name = name,
        teamName = teamName,
        createdMs = created,
        expiresMs = expires,
        apsEnvironment = apsEnv,
        provisionedDevices = deviceCount,
        taskAllow = taskAllow,
    )
}

/** ISO-8601 "2026-01-15T08:00:00Z" → epoch millis (no formatter APIs needed). */
private fun String.parseIsoDate(): Long? {
    val m = Regex("(\\d{4})-(\\d{2})-(\\d{2})[T ](\\d{2}):(\\d{2}):(\\d{2})").find(this.trim())
        ?: return null
    val (y, mo, d, h, mi, s) = m.destructured
    return runCatching {
        // days since epoch via the standard civil-from-days formula
        val yy = y.toInt()
        val mm = mo.toInt()
        val dd = d.toInt()
        val days = daysFromCivil(yy, mm, dd)
        days * 86_400_000L + (h.toInt() * 3600 + mi.toInt() * 60 + s.toInt()) * 1000L
    }.getOrNull()
}

private fun daysFromCivil(y: Int, m: Int, d: Int): Long {
    val yy = if (m <= 2) y - 1 else y
    val era = (if (yy >= 0) yy else yy - 399) / 400L
    val yoe = yy - era * 400
    val mp = (m + 9) % 12
    val doy = (153 * mp + 2) / 5 + d - 1
    val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
    return era * 146_097L + doe - 719_468L
}

/** "2026-01-15 08:00" for the verdict text (UTC — profile dates are UTC). */
internal fun formatIsoDate(epochMs: Long): String {
    val days = epochMs / 86_400_000L
    val rem = epochMs % 86_400_000L
    var z = days + 719_468L
    val era = (if (z >= 0) z else z - 146_096) / 146_097
    val doe = z - era * 146_097
    val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146_096) / 365
    var y = yoe + era * 400
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val d = doy - (153 * mp + 2) / 5 + 1
    val m = if (mp < 10) mp + 3 else mp - 9
    if (m <= 2) y += 1
    val hour = rem / 3_600_000L
    val minute = rem % 3_600_000L / 60_000L
    fun pad2(v: Long): String = if (v < 10) "0" + v else v.toString()
    return pad4(y) + "-" + pad2(m) + "-" + pad2(d) + " " + pad2(hour) + ":" + pad2(minute)
}

private fun pad4(v: Long): String {
    var s = v.toString()
    while (s.length < 4) s = "0" + s
    return s
}

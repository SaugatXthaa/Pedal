package com.scriptura.metropulse.ui

import androidx.compose.ui.graphics.ImageBitmap
import com.scriptura.metropulse.headdata.HeadData

/* Guitar-heads artwork loader — decodes the exact same base64 image data the
 * original web app uses (gibsonTunerImages.js + headstockImages.js, carried
 * verbatim in HeadData.kt) into ImageBitmaps.
 * Keys: gibson_guitar_{0..5,base}, gibson_bass_{0..3,base}, head_<inst>.
 * Decoding itself is platform-specific (BitmapFactory on Android, Skia on
 * iOS) because skiko is not on the Android classpath in Compose Multiplatform. */

object HeadImages {
    private val cache = mutableMapOf<String, ImageBitmap>()

    fun has(key: String): Boolean = HeadData.data.containsKey(key)

    fun bitmap(key: String): ImageBitmap? {
        cache[key]?.let { return it }
        val b64 = HeadData.data[key] ?: return null
        return try {
            // HeadData values are full data: URIs ("data:image/webp;base64,....").
            // Everything before the comma is NOT image data — and since letters
            // like d/a/t/a/i/m/g/e/w/b/p are all legal base64 characters, the old
            // decoder happily turned the URI prefix into 15 bytes of garbage that
            // broke the WEBP magic header, so every head fell back to the drawn
            // placeholder. Strip the prefix before decoding.
            val raw = if (b64.contains(";base64,")) b64.substringAfter(";base64,") else b64
            val bmp = decodeImageBytes(decodeBase64(raw)) ?: return null
            cache[key] = bmp
            bmp
        } catch (_: Exception) {
            null
        }
    }

    fun aspect(key: String): Double {
        val bmp = bitmap(key) ?: return 0.55
        return bmp.width.toDouble() / bmp.height.toDouble()
    }
}

/* Platform image decoder: WebP (and PNG/JPEG) bytes → ImageBitmap. */
expect fun decodeImageBytes(bytes: ByteArray): ImageBitmap?

/* Small, dependency-free base64 decoder (avoids platform API differences). */
internal fun decodeBase64(input: String): ByteArray {
    val T = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    val rev = IntArray(128) { -1 }
    for (i in T.indices) rev[T[i].code] = i
    val out = ArrayList<Byte>(input.length / 4 * 3)
    var acc = 0
    var bits = 0
    for (ch in input) {
        if (ch == '=' || ch == '\n' || ch == '\r' || ch == ' ') continue
        val v = rev[ch.code]
        if (v < 0) continue
        acc = (acc shl 6) or v
        bits += 6
        if (bits >= 8) {
            bits -= 8
            out.add(((acc shr bits) and 0xFF).toByte())
        }
    }
    return out.toByteArray()
}

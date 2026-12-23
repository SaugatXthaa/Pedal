package com.scriptura.metropulse.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image

/* iOS image decoding — Skia (bundled with Compose Multiplatform on iOS)
 * decodes WebP/PNG/JPEG bytes directly. */
actual fun decodeImageBytes(bytes: ByteArray): ImageBitmap? =
    Image.makeFromEncoded(bytes).toComposeImageBitmap()

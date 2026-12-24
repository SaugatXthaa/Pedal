package com.scriptura.metropulse.ui

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/* Android image decoding — BitmapFactory handles WebP (incl. lossless with
 * transparency) on every API level this app supports (minSdk 24). */
actual fun decodeImageBytes(bytes: ByteArray): ImageBitmap? =
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()

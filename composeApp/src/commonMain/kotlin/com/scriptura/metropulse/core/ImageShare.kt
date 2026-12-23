package com.scriptura.metropulse.core

import androidx.compose.ui.graphics.ImageBitmap

/* Verse-image pipeline (recording feature: share a verse as a styled image).
 * The card is rendered in common Compose (same fonts/styles as the preview)
 * into an [ImageBitmap]; encoding to PNG and handing it to the OS share
 * sheet / photo gallery are platform details. */

/** Encodes [bitmap] as PNG bytes. */
expect fun encodePngBytes(bitmap: ImageBitmap): ByteArray

/** Opens the platform share sheet with a PNG image (Android intent / iOS activity view). */
expect fun shareImageBytes(png: ByteArray, fileName: String)

/** Saves a PNG image for the user (Android MediaStore "Pictures/MetroPulse";
 * iOS opens the share sheet, which offers Save Image). */
expect fun saveImageBytes(png: ByteArray, fileName: String)

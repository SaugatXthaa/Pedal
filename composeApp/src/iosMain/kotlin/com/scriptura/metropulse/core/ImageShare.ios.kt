package com.scriptura.metropulse.core

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import platform.Foundation.NSData
import platform.Foundation.dataWithBytes
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIImage
import platform.UIKit.UIModalPresentationFormSheet

/* iOS PNG encoding + share sheet. */

actual fun encodePngBytes(bitmap: ImageBitmap): ByteArray =
    Image.makeFromBitmap(bitmap.asSkiaBitmap())
        .encodeToData(EncodedImageFormat.PNG, 100)
        ?.bytes
        ?: ByteArray(0)

@OptIn(ExperimentalForeignApi::class)
actual fun shareImageBytes(png: ByteArray, fileName: String) {
    try {
        val data = png.usePinned { pinned ->
            NSData.dataWithBytes(pinned.addressOf(0), png.size.toULong())
        }
        val image = UIImage(data = data)
        val root = UIApplication.sharedApplication.keyWindow?.rootViewController
        val activity = UIActivityViewController(listOf(image), null)
        // iPad support: anchor to the window center
        activity.modalPresentationStyle = UIModalPresentationFormSheet
        root?.presentViewController(activity, true, null)
    } catch (_: Exception) {
    }
}

actual fun saveImageBytes(png: ByteArray, fileName: String) {
    // the iOS share sheet already offers "Save Image" (photo library)
    shareImageBytes(png, fileName)
}

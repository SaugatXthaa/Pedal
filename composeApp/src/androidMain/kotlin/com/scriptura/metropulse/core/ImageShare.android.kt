package com.scriptura.metropulse.core

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.provider.MediaStore
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.core.content.FileProvider
import com.scriptura.metropulse.AppContext
import java.io.ByteArrayOutputStream
import java.io.File

/* Android PNG encoding + share/save. */

actual fun encodePngBytes(bitmap: ImageBitmap): ByteArray {
    val out = ByteArrayOutputStream()
    bitmap.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, out)
    return out.toByteArray()
}

actual fun shareImageBytes(png: ByteArray, fileName: String) {
    try {
        val ctx = AppContext.get()
        val dir = File(ctx.cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, fileName)
        file.writeBytes(png)
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.updateprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share verse image")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(chooser)
    } catch (_: Exception) {
    }
}

actual fun saveImageBytes(png: ByteArray, fileName: String) {
    try {
        val ctx = AppContext.get()
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/MetroPulse")
            }
            val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(png) }
        } else {
            // pre-Android-10: the share sheet offers "Save to Drive/Photos" targets
            shareImageBytes(png, fileName)
        }
    } catch (_: Exception) {
    }
}

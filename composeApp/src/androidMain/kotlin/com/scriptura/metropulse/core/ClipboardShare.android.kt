package com.scriptura.metropulse.core

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import com.scriptura.metropulse.AppContext

/* Android clipboard + share sheet. */
actual fun copyToClipboard(text: String) {
    try {
        val cm = AppContext.get().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Scriptura", text))
    } catch (_: Exception) {
    }
}

actual fun shareText(text: String) {
    try {
        val ctx = AppContext.get()
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(intent, "Share verse")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(chooser)
    } catch (_: Exception) {
    }
}

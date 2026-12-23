package com.scriptura.metropulse.core

import kotlinx.cinterop.ExperimentalForeignApi
import platform.UIKit.UIApplication
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIPasteboard

/* iOS clipboard + share sheet. */
@OptIn(ExperimentalForeignApi::class)
actual fun copyToClipboard(text: String) {
    UIPasteboard.generalPasteboard.string = text
}

@OptIn(ExperimentalForeignApi::class)
actual fun shareText(text: String) {
    val root = UIApplication.sharedApplication.keyWindow?.rootViewController
    val activity = UIActivityViewController(listOf(text), null)
    // iPad support: anchor to the window center
    activity.modalPresentationStyle = platform.UIKit.UIModalPresentationFormSheet
    root?.presentViewController(activity, true, null)
}

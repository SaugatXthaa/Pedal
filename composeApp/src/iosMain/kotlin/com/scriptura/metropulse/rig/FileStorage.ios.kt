/* FileStorage.ios.kt — iOS actual for the rig asset directory (the Android
   actual lives in FileStorage.android.kt). Rig packs, exported loops and
   imported .nam captures land under Documents/rig-assets so the user can
   reach them from the Files app. */
package com.scriptura.metropulse.rig

import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSUserDomainMask

actual fun rigAssetsDir(): String =
    NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true)
        .firstOrNull()?.let { it as NSString } ?: "rig-assets"

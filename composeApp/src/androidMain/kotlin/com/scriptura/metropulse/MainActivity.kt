package com.scriptura.metropulse

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.scriptura.metropulse.rig.AppContextHolder

/* MainActivity — requests the display's highest refresh mode first, so the UI
 * runs at up to 144 Hz (Compose renders per Choreographer = display rate).
 *
 * Microphone permission: a single pre-emptive ask at launch (so the very
 * first tuner visit usually just works), PLUS a contextual re-ask — the
 * launcher is re-usable, so tapping the tuner's mic hint fires the system
 * dialog again when the user denied the launch prompt (the old "one ask per
 * install, never again" policy stranded denied users on a permanently dead
 * tuner). */
class MainActivity : ComponentActivity() {

    private val micPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            pendingMicCallback?.let { cb ->
                pendingMicCallback = null
                try { cb(granted) } catch (_: Exception) {}
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppContextHolder.init(applicationContext)
        requestHighestRefreshRate()
        maybeAskForMicrophoneOnce()

        setContent {
            Surface(Modifier.fillMaxSize(), color = Color(0xFF171923)) {
                App()
            }
        }
    }

    /** Ask for RECORD_AUDIO once per install at launch; the contextual
     *  request from the tuner (requestMicNow) can still prompt later. */
    private fun maybeAskForMicrophoneOnce() {
        val alreadyGranted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (alreadyGranted) return
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        if (prefs.getBoolean(KEY_MIC_ASKED, false)) return
        prefs.edit().putBoolean(KEY_MIC_ASKED, true).apply()
        micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    companion object {
        private const val PREFS = "metropulse_prefs"
        private const val KEY_MIC_ASKED = "mic_permission_asked"

        /** Callback the tuner's contextual request is waiting on. */
        @Volatile
        private var pendingMicCallback: ((Boolean) -> Unit)? = null

        /** Fires the system permission dialog from the resumed activity and
         *  delivers the outcome to [onResult]. Safe to call when no activity
         *  is around (immediately reports false). */
        fun requestMicNow(onResult: (Boolean) -> Unit) {
            val activity = currentActivityCompat() ?: run {
                onResult(false); return
            }
            pendingMicCallback = onResult
            try {
                activity.micPermission.launch(Manifest.permission.RECORD_AUDIO)
            } catch (_: Exception) {
                pendingMicCallback = null
                onResult(false)
            }
        }

        private fun currentActivityCompat(): MainActivity? = instance

        @Volatile
        var instance: MainActivity? = null
            private set
    }

    override fun onStart() {
        super.onStart()
        instance = this
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    /** pick the display mode with the highest refresh rate (60/90/120/144 Hz) */
    private fun requestHighestRefreshRate() {
        try {
            val display: Display? = if (android.os.Build.VERSION.SDK_INT >= 30) {
                display
            } else {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay
            }
            val best = display?.supportedModes?.maxByOrNull { it.refreshRate } ?: return
            window.attributes = window.attributes.apply {
                preferredDisplayModeId = best.modeId
                @Suppress("DEPRECATION")
                preferredRefreshRate = best.refreshRate
            }
        } catch (_: Exception) {
            // devices without mode switching simply run at their default rate
        }
    }
}

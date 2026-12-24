package com.scriptura.metropulse

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle

/* Holds the application context for libraries that need it (settings, audio),
 * plus the current foreground activity so window flags (Always On Display)
 * can be applied without touching Compose code paths. */
object AppContext {
    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var currentActivity: Activity? = null

    private val lifecycleTracker = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(a: Activity, b: Bundle?) { currentActivity = a }
        override fun onActivityStarted(a: Activity) { currentActivity = a }
        override fun onActivityResumed(a: Activity) { currentActivity = a }
        override fun onActivityPaused(a: Activity) {}
        override fun onActivityStopped(a: Activity) {}
        override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
        override fun onActivityDestroyed(a: Activity) {
            if (currentActivity === a) currentActivity = null
        }
    }

    fun init(context: Context) {
        appContext = context.applicationContext
        (appContext as? Application)?.registerActivityLifecycleCallbacks(lifecycleTracker)
    }

    fun get(): Context = appContext ?: throw IllegalStateException("AppContext not initialised")

    /** The foreground activity, or null when none is tracked yet. */
    fun activity(): Activity? = currentActivity
}

class MetroApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppContext.init(this)
        // the rig package's file/USB/MIDI accessors share this context handle
        com.scriptura.metropulse.rig.AppContextHolder.init(this)
    }
}

package com.droid.dolphy.plugin

import android.app.Activity
import android.content.Context
import java.lang.ref.WeakReference

object PluginRuntimeAccess {
    private var activityReference = WeakReference<Activity>(null)

    fun attach(activity: Activity) {
        activityReference = WeakReference(activity)
        appContext = activity.applicationContext
    }

    fun detach(activity: Activity) {
        if (activityReference.get() === activity) activityReference.clear()
    }

    fun activity(): Activity? = activityReference.get()

    /** Application context kept alongside the activity so non-UI helpers can reach system services. */
    var appContext: Context? = null
        private set
}

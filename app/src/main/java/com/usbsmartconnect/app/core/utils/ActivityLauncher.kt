package com.usbsmartconnect.app.core.utils

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Bundle
import java.lang.ref.WeakReference

/**
 * Starts activities only from contexts that Android allows: a visible activity of this app, or the
 * enabled accessibility service. Otherwise it refuses, and the caller falls back to a notification.
 */
class ActivityLauncher : Application.ActivityLifecycleCallbacks {
    private var visible = WeakReference<Activity>(null)

    @Volatile
    var accessibilityService: AccessibilityService? = null

    private fun context(): Context? = visible.get() ?: accessibilityService

    val canLaunch: Boolean get() = context() != null

    fun launch(intent: Intent): Boolean {
        val context = context() ?: return false
        return try {
            context.startActivity(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    override fun onActivityStarted(activity: Activity) {
        visible = WeakReference(activity)
    }

    override fun onActivityStopped(activity: Activity) {
        if (visible.get() === activity) visible.clear()
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}

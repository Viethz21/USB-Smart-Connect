package com.usbsmartconnect.app.core.permissions

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.PowerManager
import android.view.accessibility.AccessibilityManager
import androidx.core.app.NotificationManagerCompat
import com.usbsmartconnect.app.notification.AppNotifier
import com.usbsmartconnect.app.tethering.ShizukuController
import com.usbsmartconnect.app.tethering.ShizukuStatus

data class PermissionSnapshot(
    val notifications: Boolean = false,
    val accessibility: Boolean = false,
    val backgroundAllowed: Boolean = false,
    val batteryUnrestricted: Boolean = false,
    val shizuku: ShizukuStatus = ShizukuStatus.NOT_INSTALLED,
    val internet: Boolean = false,
)

class PermissionChecker(private val context: Context, private val shizuku: ShizukuController) {

    fun read() = PermissionSnapshot(
        notifications = canPrompt(),
        accessibility = isAccessibilityEnabled(),
        backgroundAllowed = !context.getSystemService(ActivityManager::class.java).isBackgroundRestricted,
        batteryUnrestricted = context.getSystemService(PowerManager::class.java)
            .isIgnoringBatteryOptimizations(context.packageName),
        shizuku = shizuku.status(),
        internet = hasInternet(),
    )

    /** False also when only the prompt channel was silenced or blocked. */
    fun canPrompt(): Boolean {
        val manager = NotificationManagerCompat.from(context)
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val channel = manager.getNotificationChannel(AppNotifier.CHANNEL_PROMPT)
        return granted && manager.areNotificationsEnabled() &&
            channel?.importance != NotificationManagerCompat.IMPORTANCE_NONE
    }

    private fun isAccessibilityEnabled(): Boolean =
        context.getSystemService(AccessibilityManager::class.java)
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo.serviceInfo.packageName == context.packageName }

    private fun hasInternet(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        return manager.getNetworkCapabilities(manager.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    }
}

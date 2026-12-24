package com.usbsmartconnect.app.core.utils

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import com.usbsmartconnect.app.tethering.ShizukuController

/** Finds system pages that exist and may be opened on this device. */
class SettingsNavigator(private val context: Context) {
    private val pm = context.packageManager

    /** The tethering page if there is one, else the nearest network page. */
    fun tetheringIntent(): Intent? = firstUsable(TETHER_PAGES + NEAREST_PAGES)
        ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)

    /** System packages that own the pages above; automation never looks at anything else. */
    fun settingsPackages(): Set<String> =
        (TETHER_PAGES + NEAREST_PAGES).mapNotNull { resolve(it)?.packageName }.toSet()

    fun accessibilityIntent() = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)

    fun notificationIntent(): Intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

    fun appInfoIntent() =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

    fun batteryIntent(): Intent =
        firstUsable(listOf(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))) ?: appInfoIntent()

    /** ColorOS moved this page several times and may protect it, hence the app info fallback. */
    fun autoStartIntent(): Intent = firstUsable(AUTO_START_PAGES) ?: appInfoIntent()

    fun shizukuIntent(): Intent? = pm.getLaunchIntentForPackage(ShizukuController.SHIZUKU_PACKAGE)

    private fun firstUsable(candidates: List<Intent>): Intent? =
        candidates.firstOrNull { resolve(it) != null }?.let(::Intent)

    @SuppressLint("QueryPermissionsNeeded") // Every candidate is declared under <queries>.
    private fun resolve(intent: Intent): ComponentName? {
        val info = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
            ?: intent.component?.let {
                try {
                    pm.getActivityInfo(it, 0)
                } catch (_: PackageManager.NameNotFoundException) {
                    null
                }
            }
            ?: return null
        val isSystem = info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0
        val permitted = info.permission == null ||
            context.checkSelfPermission(info.permission) == PackageManager.PERMISSION_GRANTED
        return if (isSystem && info.exported && info.enabled && permitted) {
            ComponentName(info.packageName, info.name)
        } else {
            null
        }
    }

    private companion object {
        val TETHER_PAGES = listOf(
            Intent("android.settings.TETHER_SETTINGS"),
            page("com.android.settings", "com.android.settings.Settings\$TetherSettingsActivity"),
            page("com.android.settings", "com.android.settings.TetherSettings"),
        )
        val NEAREST_PAGES = listOf(
            Intent(Settings.ACTION_WIRELESS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        val AUTO_START_PAGES = listOf(
            page("com.oplus.safecenter", "com.oplus.safecenter.startupapp.view.StartupAppListActivity"),
            page("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
            page("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            page("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
        )

        fun page(pkg: String, cls: String): Intent = Intent().setComponent(ComponentName(pkg, cls))
    }
}

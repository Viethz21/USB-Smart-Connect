package com.usbsmartconnect.app.notification

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.usbsmartconnect.app.MainActivity
import com.usbsmartconnect.app.R
import com.usbsmartconnect.app.core.constants.IntentActions
import com.usbsmartconnect.app.core.constants.NotificationIds
import com.usbsmartconnect.app.core.utils.SettingsNavigator
import com.usbsmartconnect.app.core.utils.localized
import com.usbsmartconnect.app.data.repository.Notifier
import com.usbsmartconnect.app.domain.model.ConnectionPhase
import com.usbsmartconnect.app.domain.model.ControlError
import com.usbsmartconnect.app.domain.model.ControlOutcome
import com.usbsmartconnect.app.receiver.NotificationActionReceiver
import com.usbsmartconnect.app.ui.components.label
import com.usbsmartconnect.app.ui.components.message

class AppNotifier(
    private val appContext: Context,
    private val navigator: SettingsNavigator,
    private val canPrompt: () -> Boolean,
    private val hasInternet: () -> Boolean,
) : Notifier {
    private val manager = NotificationManagerCompat.from(appContext)

    /** Follows the in-app language on Android versions without system support for it. */
    private val context: Context get() = appContext.localized()

    fun createChannels() {
        val c = context
        manager.createNotificationChannelsCompat(
            listOf(
                channel(CHANNEL_PROMPT, NotificationManagerCompat.IMPORTANCE_HIGH, c.getString(R.string.channel_prompt)),
                channel(CHANNEL_RESULT, NotificationManagerCompat.IMPORTANCE_DEFAULT, c.getString(R.string.channel_result)),
                channel(CHANNEL_STATUS, NotificationManagerCompat.IMPORTANCE_LOW, c.getString(R.string.channel_status)),
                channel(CHANNEL_MINIMAL, NotificationManagerCompat.IMPORTANCE_MIN, c.getString(R.string.channel_minimal)),
            ),
        )
    }

    private fun channel(id: String, importance: Int, name: String) =
        NotificationChannelCompat.Builder(id, importance).setName(name).setShowBadge(false).build()

    override fun canNotify(): Boolean = canPrompt()

    override fun showPrompt(sessionId: Long, hostConfirmed: Boolean) {
        val c = context
        val text = c.getString(if (hostConfirmed) R.string.prompt_text else R.string.prompt_text_unverified)
        val accept = NotificationCompat.Action.Builder(0, c.getString(R.string.prompt_yes), acceptIntent(sessionId))
            .setAuthenticationRequired(true)
            .build()
        val decline = NotificationCompat.Action.Builder(
            0,
            c.getString(R.string.prompt_no),
            broadcast(IntentActions.DECLINE, sessionId),
        ).build()
        post(
            NotificationIds.PROMPT,
            builder(c, CHANNEL_PROMPT, c.getString(R.string.prompt_title), text)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setOnlyAlertOnce(true)
                .addExtras(Bundle().apply { putLong(IntentActions.EXTRA_SESSION, sessionId) })
                .setContentIntent(openApp())
                .setDeleteIntent(broadcast(IntentActions.DISMISS, sessionId))
                .addAction(accept)
                .addAction(decline)
                .build(),
        )
    }

    /** Notifications outlive the process, so this also finds a prompt posted before a restart. */
    fun isPromptShowing(sessionId: Long): Boolean = manager.activeNotifications.any {
        it.id == NotificationIds.PROMPT && it.notification.extras.getLong(IntentActions.EXTRA_SESSION) == sessionId
    }

    override fun cancelPrompt() = manager.cancel(NotificationIds.PROMPT)

    override fun showOutcome(sessionId: Long, enable: Boolean, outcome: ControlOutcome) {
        val c = context
        when (outcome) {
            is ControlOutcome.Verified -> if (enable) {
                showActivated()
            } else {
                result(c, c.getString(R.string.result_disabled_title), c.getString(R.string.result_disabled), openApp())
            }
            is ControlOutcome.Unverified -> {
                val title = when (outcome.reason) {
                    ControlError.MANUAL_ACTION_NEEDED, ControlError.SWITCH_HIDDEN -> R.string.result_manual_title
                    else -> R.string.result_unverified_title
                }
                result(c, c.getString(title), c.getString(outcome.reason.message), settingsIntent())
            }
            is ControlOutcome.Failed -> {
                val title = c.getString(if (enable) R.string.result_failed_enable else R.string.result_failed_disable)
                result(c, title, c.getString(outcome.error.message), settingsIntent()) {
                    // Trying again must not require unplugging the cable.
                    if (enable) addAction(0, c.getString(R.string.retry), retryIntent(sessionId))
                }
            }
        }
    }

    override fun showActivated() {
        val c = context
        val text = buildString {
            append(c.getString(R.string.result_enabled)).append(' ')
            append(c.getString(R.string.result_computer_unverified))
            if (!hasInternet()) append(' ').append(c.getString(R.string.result_no_internet))
        }
        result(c, c.getString(R.string.result_enabled_title), text, openApp())
    }

    override fun clearOutcome() = manager.cancel(NotificationIds.RESULT)

    fun monitorNotification(phase: ConnectionPhase, detailed: Boolean): Notification {
        val c = context
        val text = c.getString(if (detailed) phase.label else R.string.monitor_text)
        return builder(c, if (detailed) CHANNEL_STATUS else CHANNEL_MINIMAL, c.getString(R.string.monitor_title), text)
            .setOngoing(true)
            .setAutoCancel(false)
            .setSilent(true)
            .setShowWhen(false)
            .setContentIntent(openApp())
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_DEFERRED)
            .addAction(0, c.getString(R.string.monitor_stop), broadcast(IntentActions.STOP_MONITORING, 0))
            .build()
    }

    fun updateMonitor(phase: ConnectionPhase, detailed: Boolean) =
        post(NotificationIds.MONITOR, monitorNotification(phase, detailed))

    private fun result(
        c: Context,
        title: String,
        text: String,
        tap: PendingIntent,
        extra: NotificationCompat.Builder.() -> Unit = {},
    ) = post(NotificationIds.RESULT, builder(c, CHANNEL_RESULT, title, text).setContentIntent(tap).apply(extra).build())

    private fun builder(c: Context, channel: String, title: String, text: String) =
        NotificationCompat.Builder(c, channel)
            .setSmallIcon(R.drawable.ic_usb)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)

    @SuppressLint("MissingPermission") // Without the permission the system drops the notification.
    private fun post(id: Int, notification: Notification) = manager.notify(id, notification)

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        appContext,
        0,
        Intent(appContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        FLAGS,
    )

    /** Accepting opens an activity: Android 12+ forbids starting one from a notification broadcast. */
    private fun acceptIntent(sessionId: Long): PendingIntent = PendingIntent.getActivity(
        appContext,
        1,
        ControlActivity.intent(appContext, IntentActions.ACCEPT, sessionId),
        FLAGS,
    )

    private fun retryIntent(sessionId: Long): PendingIntent = PendingIntent.getActivity(
        appContext,
        4,
        ControlActivity.intent(appContext, IntentActions.RETRY, sessionId),
        FLAGS,
    )

    private fun settingsIntent(): PendingIntent =
        navigator.tetheringIntent()?.let { PendingIntent.getActivity(appContext, 2, it, FLAGS) } ?: openApp()

    private fun broadcast(action: String, sessionId: Long): PendingIntent = PendingIntent.getBroadcast(
        appContext,
        0,
        Intent(appContext, NotificationActionReceiver::class.java)
            .setAction(action)
            .putExtra(IntentActions.EXTRA_SESSION, sessionId),
        FLAGS,
    )

    companion object {
        const val CHANNEL_PROMPT = "prompt"
        private const val CHANNEL_RESULT = "result"
        private const val CHANNEL_STATUS = "status"
        private const val CHANNEL_MINIMAL = "status_minimal"
        private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    }
}

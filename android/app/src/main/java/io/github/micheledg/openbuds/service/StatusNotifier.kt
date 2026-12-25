// SPDX-License-Identifier: GPL-3.0-or-later
// The earbuds' notifications: a Live Update only when there is something to
// follow (the case charging, or always if the user asks), and a one-off alert
// when a bud runs low. See adr/0009-android-pixel-style-experience.md and
// docs/design/android.md for the Live Update rules this follows.
package io.github.micheledg.openbuds.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import io.github.micheledg.openbuds.R
import io.github.micheledg.openbuds.model.LowBatteryAlert
import io.github.micheledg.openbuds.model.StatusPlan
import io.github.micheledg.openbuds.model.StatusPolicy
import io.github.micheledg.openbuds.protocol.BudsState
import io.github.micheledg.openbuds.protocol.ListeningMode
import io.github.micheledg.openbuds.protocol.WritePolicy
import io.github.micheledg.openbuds.settings.AppSettings
import io.github.micheledg.openbuds.ui.MainActivity

object StatusNotifier {
    const val NOTIFICATION_ID = 1
    private const val ALERT_ID = 2
    private const val CHANNEL_STATUS = "status"
    private const val CHANNEL_CONNECTION = "connection"
    private const val CHANNEL_ALERTS = "battery_alerts"

    // Notification.EXTRA_REQUEST_PROMOTED_ONGOING and the Live Update settings action are
    // API 36.1; spelled out so the app builds against API 36.
    private const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"
    const val ACTION_MANAGE_APP_PROMOTED_NOTIFICATIONS = "android.settings.MANAGE_APP_PROMOTED_NOTIFICATIONS"

    /** The foreground service shows notification [NOTIFICATION_ID]; it must stay while it runs. */
    @Volatile var hostedByForegroundService = false

    /** The user swiped the status away: not reposted until the earbuds reconnect. */
    private var dismissed = false

    /** The last state read, also from an earlier connection. */
    private var lastState: BudsState? = null

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_STATUS, context.getString(R.string.channel_status), NotificationManager.IMPORTANCE_DEFAULT).apply {
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                },
                // Shown only while the foreground service hosts the connection (no companion
                // association); minimised so it does not sit in the status bar.
                NotificationChannel(CHANNEL_CONNECTION, context.getString(R.string.channel_connection), NotificationManager.IMPORTANCE_MIN).apply {
                    setShowBadge(false)
                },
                NotificationChannel(CHANNEL_ALERTS, context.getString(R.string.channel_alerts), NotificationManager.IMPORTANCE_HIGH),
            ),
        )
        // The single channel of earlier versions.
        nm.deleteNotificationChannel("earbuds")
    }

    fun onDismissed(context: Context) {
        dismissed = true
        // A foreground service notification must stay; replace it with the minimal one.
        if (hostedByForegroundService) {
            context.getSystemService(NotificationManager::class.java)
                .notify(NOTIFICATION_ID, foregroundNotification(context, BudsRepository.snapshot.value))
        }
    }

    fun update(context: Context, before: BudsSnapshot, after: BudsSnapshot) {
        val nm = context.getSystemService(NotificationManager::class.java)
        // Controls on another device are no reconnection of the earbuds.
        if (after.status == LinkStatus.Disconnected || after.status == LinkStatus.Failed) dismissed = false
        // Levels are compared across a disconnection too: a bud that ran low meanwhile still alerts.
        val since = if (before.state == null) before.copy(state = lastState) else before
        after.state?.let { lastState = it }
        StatusPolicy.lowBatteryAlert(since, after)?.let { nm.notify(ALERT_ID, alert(context, it)) }
        if (StatusPolicy.lowBatteryOver(after)) nm.cancel(ALERT_ID)
        val plan = StatusPolicy.plan(after, AppSettings.settings.value.liveUpdates, dismissed)
        when {
            plan != StatusPlan.None -> nm.notify(NOTIFICATION_ID, build(context, after, plan))
            hostedByForegroundService -> nm.notify(NOTIFICATION_ID, connectionNotification(context, after))
            else -> nm.cancel(NOTIFICATION_ID)
        }
    }

    /** What the foreground service starts with: the Live Update if the policy wants one. */
    fun foregroundNotification(context: Context, snapshot: BudsSnapshot): Notification {
        val plan = StatusPolicy.plan(snapshot, AppSettings.current(context).liveUpdates, dismissed)
        return if (plan == StatusPlan.None) connectionNotification(context, snapshot) else build(context, snapshot, plan)
    }

    /** Whether the system shows our Live Updates; the user can turn them off per app. */
    fun canPromote(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA ||
            context.getSystemService(NotificationManager::class.java).canPostPromotedNotifications()

    fun build(context: Context, snapshot: BudsSnapshot, plan: StatusPlan): Notification {
        val state = snapshot.state
        val mode = state?.listeningMode
        val title = when (plan) {
            is StatusPlan.Charging -> context.getString(R.string.status_case_charging, plan.percent)
            else -> mode?.let { context.getString(Format.modeLabel(it)) } ?: Format.deviceName(context, snapshot.profile)
        }
        val builder = Notification.Builder(context, CHANNEL_STATUS)
            .setSmallIcon(mode?.let(Format::modeIcon) ?: R.drawable.ic_earbuds)
            .setContentTitle(title)
            .setContentText(Format.batteryLine(context, snapshot))
            .setSubText(Format.deviceName(context, snapshot.profile))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_STATUS)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(openApp(context))
            .setDeleteIntent(CommandReceiver.pending(context, 2, CommandReceiver.ACTION_DISMISSED))
        if (plan is StatusPlan.Charging) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                builder.setStyle(
                    Notification.ProgressStyle()
                        .setProgress(plan.percent)
                        .setProgressTrackerIcon(Icon.createWithResource(context, R.drawable.ic_bolt))
                        .setStyledByProgress(true),
                )
            } else {
                builder.setProgress(100, plan.percent, false)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            // A Live Update: ongoing, titled, not colorized, standard or progress style.
            builder.extras.putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true)
            mode?.let { builder.setShortCriticalText(context.getString(Format.modeChip(it))) }
        }
        if (WritePolicy.canSetMode(state)) {
            ListeningMode.entries.filter { it != mode }.forEach { m ->
                builder.addAction(
                    Notification.Action.Builder(
                        Icon.createWithResource(context, Format.modeIcon(m)),
                        context.getString(Format.modeLabel(m)),
                        CommandReceiver.setModePending(context, m),
                    ).build(),
                )
            }
        }
        return builder.build()
    }

    private fun connectionNotification(context: Context, snapshot: BudsSnapshot): Notification =
        Notification.Builder(context, CHANNEL_CONNECTION)
            .setSmallIcon(R.drawable.ic_earbuds)
            .setContentTitle(Format.deviceName(context, snapshot.profile))
            .setContentText(Format.summary(context, snapshot))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setContentIntent(openApp(context))
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(context, R.drawable.ic_link_off),
                    context.getString(R.string.action_disconnect),
                    CommandReceiver.pending(context, 3, CommandReceiver.ACTION_DISCONNECT),
                ).build(),
            )
            .build()

    private fun alert(context: Context, alert: LowBatteryAlert): Notification {
        val which = context.getString(
            when (alert.which) {
                LowBatteryAlert.Which.Left -> R.string.left_bud
                LowBatteryAlert.Which.Right -> R.string.right_bud
                LowBatteryAlert.Which.Case -> R.string.case_label
            },
        )
        return Notification.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_battery_alert)
            .setContentTitle(context.getString(R.string.alert_low_title, which, alert.percent))
            .setContentText(context.getString(R.string.alert_low_text))
            .setCategory(Notification.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setTimeoutAfter(30 * 60_000L)
            .setContentIntent(openApp(context))
            .build()
    }

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE,
    )
}

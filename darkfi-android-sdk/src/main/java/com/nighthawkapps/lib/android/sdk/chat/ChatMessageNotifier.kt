package com.nighthawkapps.lib.android.sdk.chat

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.nighthawkapps.lib.android.sdk.R
import com.nighthawkapps.lib.android.spackle.Twig

/**
 * Chat alerts while the app is backgrounded.
 * Suppresses self-echoes and historical DAG replay; lockscreen shows a generic title only.
 */
internal object ChatMessageNotifier {
    private const val CHANNEL_ID = "darkirc_messages"

    /** Distinct from NhCallForegroundService (10043) and DarkfidDaemonService (10045). */
    private const val NOTIFICATION_ID = 10044
    private const val HIDDEN_GROUP = "darkirc_hidden"

    @Volatile
    private var lastNotifiedAtMs: Long = 0L

    fun maybeNotify(
        context: Context,
        channel: String,
        nick: String,
        preview: String,
        isOutgoing: Boolean = false,
        timestampMs: Long = System.currentTimeMillis(),
        ownNick: String? = null,
    ) {
        val now = System.currentTimeMillis()
        if (!ChatNotificationPolicy.shouldAlert(
                isOutgoing = isOutgoing,
                ownNick = ownNick.orEmpty(),
                nick = nick,
                timestampMs = timestampMs,
                nowMs = now,
            )
        ) {
            return
        }
        if (now - lastNotifiedAtMs < 750L) return

        val app = context.applicationContext
        val foreground =
            ProcessLifecycleOwner
                .get()
                .lifecycle.currentState
                .isAtLeast(Lifecycle.State.STARTED)
        if (foreground) return
        if (Build.VERSION.SDK_INT >= 33) {
            val granted =
                ContextCompat.checkSelfPermission(
                    app,
                    android.Manifest.permission.POST_NOTIFICATIONS,
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        createChannel(app)
        val launch =
            app.packageManager.getLaunchIntentForPackage(app.packageName)?.apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(ChatNotificationPolicy.EXTRA_THREAD, channel)
                putExtra("nighthawk_open_chat", true)
                data = android.net.Uri.parse(ChatNotificationPolicy.deepLink(channel))
            }
        val pi =
            launch?.let {
                PendingIntent.getActivity(
                    app,
                    channel.hashCode(),
                    it,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            }
        val publicVersion =
            NotificationCompat
                .Builder(app, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle(app.getString(R.string.ns_chat_private_message_lockscreen))
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .build()
        // Fail closed: if the PIN state cannot be read, show no content.
        val hidden = runCatching { ChatNotificationPolicy.hideMessagePreviews() }.getOrDefault(true)
        val notif =
            NotificationCompat
                .Builder(app, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .apply {
                    if (hidden) {
                        setContentTitle(app.getString(R.string.ns_chat_private_message_lockscreen))
                        setGroup(HIDDEN_GROUP)
                    } else {
                        setContentTitle(channel)
                        setContentText("$nick: ${preview.take(80)}")
                        setGroup("darkirc_$channel")
                    }
                }.setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setVisibility(NotificationCompat.VISIBILITY_SECRET)
                .setPublicVersion(publicVersion)
                .build()
        // Hidden alerts share one slot, so their count does not reveal how many threads spoke.
        val id = if (hidden) NOTIFICATION_ID else NOTIFICATION_ID + (channel.hashCode() and 0xff)
        runCatching {
            NotificationManagerCompat.from(app).notify(id, notif)
            lastNotifiedAtMs = now
        }.onFailure { Twig.warn { "chat notify skipped: ${it.message}" } }
    }

    private fun createChannel(app: Context) {
        val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                app.getString(R.string.darkirc_fg_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
    }
}

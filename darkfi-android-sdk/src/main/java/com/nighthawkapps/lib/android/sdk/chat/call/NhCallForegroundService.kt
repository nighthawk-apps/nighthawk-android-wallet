package com.nighthawkapps.lib.android.sdk.chat.call

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.nighthawkapps.lib.android.sdk.R
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatController
import com.nighthawkapps.lib.android.spackle.Twig

/**
 * Call notification plus the microphone/camera foreground service.
 * Incoming calls use a high-importance call channel (with Answer and Decline actions);
 * outgoing and active calls use the low-importance ongoing channel (with Hang up).
 * Answer, decline, hangup, and remote end all stop the service and remove the notification.
 */
class NhCallForegroundService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        if (intent?.action == ACTION_STOP) {
            val manager = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            manager?.cancel(NOTIFICATION_ID)
            isNotificationActive = false
            stopSelf()
            return START_NOT_STICKY
        }
        val video = intent?.getBooleanExtra(EXTRA_VIDEO, false) == true
        val ringing = intent?.getBooleanExtra(EXTRA_RINGING, false) == true
        val incoming =
            if (intent?.hasExtra(EXTRA_INCOMING) == true) {
                intent.getBooleanExtra(EXTRA_INCOMING, false)
            } else {
                NhCallSession.snapshot.value?.phase == NhCallSession.Phase.Incoming
            }
        val peerLabel =
            intent?.getStringExtra(EXTRA_PEER_LABEL)?.takeIf { it.isNotBlank() }
                ?: NhCallSession.snapshot.value?.peerLabel?.takeIf { it.isNotBlank() }
        if (!promote(video = video, ringing = ringing, incoming = incoming, peerLabel = peerLabel)) {
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        val manager = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        manager?.cancel(NOTIFICATION_ID)
        isNotificationActive = false
        super.onDestroy()
    }

    private fun promote(
        video: Boolean,
        ringing: Boolean,
        incoming: Boolean,
        peerLabel: String?,
    ): Boolean {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        ensureChannels(manager)
        val foreground =
            runCatching {
                ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            }.getOrDefault(true)
        val isIncomingRing = ringing && incoming
        val audible = isIncomingRing && !foreground
        val notification =
            buildCallNotification(
                context = this,
                video = video,
                ringing = ringing,
                incoming = incoming,
                peerLabel = peerLabel,
                audible = audible,
            )

        val fgsType = computeForegroundServiceType(this, video = video, ringing = ringing)
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && fgsType != 0) {
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
            } else {
                @Suppress("DEPRECATION")
                startForeground(NOTIFICATION_ID, notification)
            }
            isNotificationActive = true
            true
        } catch (e: Exception) {
            Twig.warn(e) { "Primary call FGS promotion failed; attempting remoteMessaging / notification fallback" }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val fallbackOk =
                    runCatching {
                        ServiceCompat.startForeground(
                            this,
                            NOTIFICATION_ID,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING,
                        )
                        true
                    }.getOrDefault(false)
                if (fallbackOk) {
                    isNotificationActive = true
                    return true
                }
            }
            runCatching {
                manager.notify(NOTIFICATION_ID, notification)
                isNotificationActive = true
            }
            stopSelf()
            false
        }
    }

    companion object {
        // v2: channel sound settings are immutable once created; earlier builds created
        // "nh_call_ring" with a system ringtone that ignored the later setSound(null).
        internal const val CHANNEL_RING = "nh_call_ring_v2"
        private const val LEGACY_CHANNEL_RING = "nh_call_ring"
        internal const val CHANNEL_ONGOING = "nh_call"
        internal const val NOTIFICATION_ID = 10043
        private const val EXTRA_VIDEO = "video"
        private const val EXTRA_RINGING = "ringing"
        private const val EXTRA_INCOMING = "incoming"
        private const val EXTRA_PEER_LABEL = "peer_label"
        internal const val ACTION_STOP = "com.nighthawkapps.lib.android.sdk.chat.call.STOP"
        internal const val ACTION_ANSWER = "com.nighthawkapps.lib.android.sdk.chat.call.ANSWER"
        internal const val ACTION_DECLINE = "com.nighthawkapps.lib.android.sdk.chat.call.DECLINE"
        internal const val ACTION_HANGUP = "com.nighthawkapps.lib.android.sdk.chat.call.HANGUP"

        @Volatile
        var isNotificationActive: Boolean = false
            private set

        internal fun ensureChannels(context: Context, manager: NotificationManager) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val ring =
                NotificationChannel(
                    CHANNEL_RING,
                    context.getString(R.string.nh_call_channel_ring),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    // In-app ringtone is [NighthawkSounds] / [NhCallRinger]; avoid a second system tone that can keep playing after answer.
                    setSound(null, null)
                    enableVibration(true)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
            val ongoing =
                NotificationChannel(
                    CHANNEL_ONGOING,
                    context.getString(R.string.nh_call_channel_ongoing),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    setSound(null, null)
                }
            runCatching { manager.deleteNotificationChannel(LEGACY_CHANNEL_RING) }
            manager.createNotificationChannel(ring)
            manager.createNotificationChannel(ongoing)
        }

        internal fun buildCallNotification(
            context: Context,
            video: Boolean,
            ringing: Boolean,
            incoming: Boolean,
            peerLabel: String?,
            audible: Boolean,
        ): Notification {
            val isIncomingRing = ringing && incoming
            val channel = if (isIncomingRing) CHANNEL_RING else CHANNEL_ONGOING
            val title =
                when {
                    isIncomingRing && video -> context.getString(R.string.nh_call_incoming_video)
                    isIncomingRing -> context.getString(R.string.nh_call_incoming_audio)
                    ringing && video -> context.getString(R.string.nh_call_outgoing_video)
                    ringing -> context.getString(R.string.nh_call_outgoing_audio)
                    video -> context.getString(R.string.nh_call_active_video)
                    else -> context.getString(R.string.nh_call_active_audio)
                }
            val mediaKind =
                if (video) context.getString(R.string.nh_call_video) else context.getString(R.string.nh_call_audio)
            val bodyText =
                if (!peerLabel.isNullOrBlank()) {
                    "$peerLabel · $mediaKind"
                } else {
                    mediaKind
                }
            val builder =
                NotificationCompat
                    .Builder(context, channel)
                    .setContentTitle(title)
                    .setContentText(bodyText)
                    .setSmallIcon(android.R.drawable.stat_sys_phone_call)
                    .setCategory(NotificationCompat.CATEGORY_CALL)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setPriority(
                        if (isIncomingRing) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_LOW,
                    ).setOngoing(true)
                    .setOnlyAlertOnce(!audible)
                    .setSilent(!audible)

            val launchIntent =
                context.packageManager?.getLaunchIntentForPackage(context.packageName)?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    if (!peerLabel.isNullOrBlank()) {
                        putExtra("nighthawk_chat_thread", peerLabel)
                    }
                }
            if (launchIntent != null) {
                val contentPending =
                    PendingIntent.getActivity(
                        context,
                        0,
                        launchIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                builder.setContentIntent(contentPending)
            }

            if (isIncomingRing) {
                builder.addAction(
                    android.R.drawable.stat_sys_phone_call,
                    context.getString(R.string.nh_call_answer),
                    actionPending(context, ACTION_ANSWER, requestCode = 1),
                )
                builder.addAction(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    context.getString(R.string.nh_call_decline),
                    actionPending(context, ACTION_DECLINE, requestCode = 2),
                )
            } else {
                builder.addAction(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    context.getString(R.string.nh_call_hangup),
                    actionPending(context, ACTION_HANGUP, requestCode = 3),
                )
            }
            return builder.build()
        }

        private fun computeForegroundServiceType(
            context: Context,
            video: Boolean,
            ringing: Boolean,
        ): Int {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return 0
            val hasMic =
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
            val hasCam =
                video &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
            var mask = 0
            if (!ringing && hasMic) {
                mask = mask or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else if (hasMic && Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                mask = mask or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            if (!ringing && hasCam) {
                mask = mask or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                mask = mask or ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING
            }
            if (mask == 0 && hasMic) {
                mask = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            return mask
        }

        private fun actionPending(
            context: Context,
            action: String,
            requestCode: Int,
        ): PendingIntent {
            val intent = Intent(context, NhCallActionReceiver::class.java).setAction(action)
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        fun start(
            context: Context,
            video: Boolean,
            ringing: Boolean = false,
            incoming: Boolean = NhCallSession.snapshot.value?.phase == NhCallSession.Phase.Incoming,
            peerLabel: String? = NhCallSession.snapshot.value?.peerLabel,
        ) {
            val app = context.applicationContext
            val manager = app.getSystemService(NOTIFICATION_SERVICE) as? NotificationManager
            val foreground =
                runCatching {
                    ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                }.getOrDefault(true)
            val audible = ringing && incoming && !foreground
            if (manager != null) {
                ensureChannels(app, manager)
                val notification =
                    buildCallNotification(
                        context = app,
                        video = video,
                        ringing = ringing,
                        incoming = incoming,
                        peerLabel = peerLabel,
                        audible = audible,
                    )
                // Post immediately so incoming call alerts appear even if background FGS start is restricted,
                // and synchronously in Robolectric / headless unit tests.
                runCatching {
                    manager.notify(NOTIFICATION_ID, notification)
                    isNotificationActive = true
                }
            }
            val intent =
                Intent(app, NhCallForegroundService::class.java)
                    .putExtra(EXTRA_VIDEO, video)
                    .putExtra(EXTRA_RINGING, ringing)
                    .putExtra(EXTRA_INCOMING, incoming)
                    .putExtra(EXTRA_PEER_LABEL, peerLabel)
            try {
                ContextCompat.startForegroundService(app, intent)
            } catch (e: Exception) {
                Twig.warn(e) { "Call foreground service start deferred; notification posted directly" }
            }
        }

        fun stop(context: Context) {
            val app = context.applicationContext
            isNotificationActive = false
            val manager = app.getSystemService(NOTIFICATION_SERVICE) as? NotificationManager
            manager?.cancel(NOTIFICATION_ID)
            runCatching {
                app.stopService(Intent(app, NhCallForegroundService::class.java))
            }
        }
    }

    private fun ensureChannels(manager: NotificationManager) {
        Companion.ensureChannels(this, manager)
    }
}

/** Answer, decline, and hangup actions from the call notification. */
class NhCallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val controller = DarkfiChatController.getOrCreate(app)
        when (intent.action) {
            NhCallForegroundService.ACTION_ANSWER -> controller.answerActiveCall()
            NhCallForegroundService.ACTION_DECLINE -> controller.declineActiveCall()
            NhCallForegroundService.ACTION_HANGUP -> controller.hangupActiveCall()
        }
    }
}

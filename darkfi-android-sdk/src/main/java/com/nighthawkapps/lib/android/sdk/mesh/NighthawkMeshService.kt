package com.nighthawkapps.lib.android.sdk.mesh

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import com.nighthawkapps.lib.android.sdk.R
import com.nighthawkapps.lib.android.spackle.Twig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * `connectedDevice` FGS — not [com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircDaemonService]
 * (`remoteMessaging`) and not darkfid (`dataSync`, 6h timeout on API 35+).
 */
class NighthawkMeshService : Service() {
    @Volatile
    private var foregroundPromoted = false

    private var foregroundRetries = 0

    private var foregroundRetry: Runnable? = null
    private var radio: MeshRadioHandle? = null
    private val inbox = MeshFrameInbox()
    private var connectivity: ConnectivityManager? = null
    private var appForeground = true
    private val dagHandler = Handler(Looper.getMainLooper())
    private val dagTick =
        object : Runnable {
            override fun run() {
                if (!isActive) return
                if (!MeshPermissionGate.hasBlePermissions(this@NighthawkMeshService)) {
                    Twig.warn { "mesh: BLE permission revoked — stopping" }
                    userStop()
                    return
                }
                // Building the GCS sync filter is wasted work with no BLE peer to send it to.
                if ((radio?.peerCount ?: 0) > 0) MeshNative.requestDagSync()
                MeshNative.flushOutbound { bytes -> radio?.send(bytes) }
                MeshServiceNotify.refreshNotification(this@NighthawkMeshService)
                dagHandler.postDelayed(this, DAG_SYNC_INTERVAL_MS)
            }
        }
    private val networkCallback =
        object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities,
            ) {
                applyPower()
                com.nighthawkapps.lib.android.sdk.net.TransportNative
                    .onNetworkChanged()
            }

            override fun onLost(network: Network) {
                applyPower()
                com.nighthawkapps.lib.android.sdk.net.TransportNative
                    .onNetworkChanged()
            }
        }

    private val batteryReceiver =
        object : android.content.BroadcastReceiver() {
            override fun onReceive(
                context: android.content.Context?,
                intent: Intent?,
            ) {
                applyPower()
            }
        }

    private val lifecycleObserver =
        LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    appForeground = true
                    ensureRadio()
                    applyPower()
                    com.nighthawkapps.lib.android.sdk.net.TransportNative
                        .onForeground()
                }

                Lifecycle.Event.ON_STOP -> {
                    appForeground = false
                    applyPower()
                    com.nighthawkapps.lib.android.sdk.net.TransportNative
                        .onBackground()
                    if (!MeshCoordinator.alwaysOn) {
                        Twig.debug { "mesh: pausing FGS — always-on is off" }
                        stopSelf()
                    }
                }

                else -> {
                    Unit
                }
            }
        }

    private val engineSink =
        MeshLinkSink { frame ->
            if (!inbox.shouldIngest(frame)) return@MeshLinkSink
            MeshNative.ingest(frame)
            MeshNative.drainEngineEvents()
            val r = radio
            MeshNative.flushOutbound { bytes -> r?.send(bytes) }
        }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        runningContext = this
        MeshCoordinator.bind(this)
        appForeground =
            ProcessLifecycleOwner
                .get()
                .lifecycle.currentState
                .isAtLeast(Lifecycle.State.STARTED)
        promoteToForegroundOrStop()
        if (foregroundPromoted) {
            onForegroundPromoted()
        }
    }

    internal fun onForegroundPromoted() {
        ensureRadio()
        MeshServiceNotify.registerPowerListeners(this)
        dagHandler.post(dagTick)
        Handler(Looper.getMainLooper()).post {
            try {
                ProcessLifecycleOwner.get().lifecycle.addObserver(lifecycleObserver)
            } catch (_: Exception) {
            }
        }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int = MeshServiceStart.onStart(this, intent)

    override fun onTimeout(
        startId: Int,
        fgsType: Int,
    ) {
        Twig.warn { "mesh: FGS timed out — stopping radio keep-alive" }
        stopSelf(startId)
    }

    override fun onDestroy() {
        foregroundRetry?.let { dagHandler.removeCallbacks(it) }
        foregroundRetry = null
        dagHandler.removeCallbacks(dagTick)
        try {
            ProcessLifecycleOwner.get().lifecycle.removeObserver(lifecycleObserver)
        } catch (_: Exception) {
        }
        radio?.stop()
        radio = null
        MeshServiceNotify.unregisterPowerListeners(this)
        MeshNative.stop()
        foregroundPromoted = false
        isActive = false
        publishPeerCount(0)
        if (runningContext === this) {
            runningContext = null
        }
        super.onDestroy()
    }

    private fun userStop() {
        MeshPersist.setEnabled(this, false)
        stopSelf()
    }

    private fun stickyFlag(): Int = if (MeshCoordinator.stickyRestart()) START_STICKY else START_NOT_STICKY

    private fun ensureRadio() {
        if (!MeshServiceStart.needsRadio(this)) return
        MeshServiceStart.attachRadio(this)
    }

    private fun promoteToForegroundOrStop(): Boolean {
        if (foregroundPromoted) return true
        MeshServiceNotify.createChannelIfNeeded(this)
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    MeshServiceNotify.buildNotification(this),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
                )
            } else {
                @Suppress("DEPRECATION")
                startForeground(NOTIFICATION_ID, MeshServiceNotify.buildNotification(this))
            }
            foregroundPromoted = true
            foregroundRetries = 0
            isActive = true
            true
        } catch (e: SecurityException) {
            MeshServiceStart.foregroundBlocked(this, e, retry = false)
        } catch (e: IllegalStateException) {
            MeshServiceStart.foregroundBlocked(this, e, retry = true)
        } catch (e: IllegalArgumentException) {
            MeshServiceStart.foregroundBlocked(this, e, retry = false)
        }
    }

    private fun applyPower() {
        val charging =
            MeshEnvironment.isCharging(
                registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)),
            )
        val cm = getSystemService(ConnectivityManager::class.java)
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        val unmetered = MeshEnvironment.isUnmeteredWifi(caps)
        MeshNative.setPower(appForeground, charging, unmetered)
        radio?.setPower(
            appForeground,
            charging,
            MeshPowerPolicy.gatewayReady(
                meshOn = true,
                gatewayOptIn = MeshCoordinator.gatewayOptIn,
                charging = charging,
                unmetered = unmetered,
            ),
            alwaysOn = MeshCoordinator.alwaysOn,
        )
    }

    private object MeshServiceStart {
        fun onStart(
            service: NighthawkMeshService,
            intent: Intent?,
        ): Int {
            val control = controlResult(service, intent)
            if (control != null) return control
            return startRadio(service)
        }

        fun needsRadio(service: NighthawkMeshService): Boolean {
            if (!service.foregroundPromoted || !MeshPermissionGate.hasBlePermissions(service)) return false
            return service.radio == null
        }

        fun attachRadio(service: NighthawkMeshService) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
            MeshNative.start()
            MeshNative.setGatewayEligible(false)
            val link = NighthawkBleLink(service, service.engineSink)
            link.onEngineFlush = { MeshNative.flushOutbound { bytes -> link.send(bytes) } }
            link.onPeerCountChanged = { peers -> publishPeerCount(peers) }
            service.radio = link
            link.start()
            service.applyPower()
        }

        fun foregroundBlocked(
            service: NighthawkMeshService,
            error: Exception,
            retry: Boolean,
        ): Boolean {
            Twig.error(error) { "mesh: foreground service start blocked" }
            service.foregroundRetry?.let { service.dagHandler.removeCallbacks(it) }
            service.foregroundRetry = null
            if (retry && MeshForegroundRetry.shouldRetry(service.foregroundRetries)) {
                service.foregroundRetries += 1
                val delay = MeshForegroundRetry.delayMs(service.foregroundRetries)
                val again =
                    Runnable {
                        service.foregroundRetry = null
                        if (!service.foregroundPromoted && service.promoteToForegroundOrStop()) {
                            service.onForegroundPromoted()
                            service.applyPower()
                        }
                    }
                service.foregroundRetry = again
                service.dagHandler.postDelayed(again, delay)
                return false
            }
            isActive = false
            service.stopSelf()
            return false
        }

        private fun controlResult(
            service: NighthawkMeshService,
            intent: Intent?,
        ): Int? {
            if (intent?.action == ACTION_STOP) return stopResult(service)
            return powerResult(service, intent)
        }

        private fun stopResult(service: NighthawkMeshService): Int {
            service.userStop()
            return Service.START_NOT_STICKY
        }

        private fun powerResult(
            service: NighthawkMeshService,
            intent: Intent?,
        ): Int? {
            if (intent?.action != ACTION_POWER) return null
            service.applyPower()
            return service.stickyFlag()
        }

        private fun startRadio(service: NighthawkMeshService): Int {
            if (!prepared(service)) return Service.START_NOT_STICKY
            service.ensureRadio()
            service.applyPower()
            return service.stickyFlag()
        }

        private fun prepared(service: NighthawkMeshService): Boolean {
            if (!sdkOk(service)) return false
            return service.foregroundPromoted || service.promoteToForegroundOrStop()
        }

        private fun sdkOk(service: NighthawkMeshService): Boolean {
            if (MeshPermissionGate.isMeshSdkSupported()) return true
            Twig.warn { "mesh: SDK ${Build.VERSION.SDK_INT} < 31 — stopping" }
            service.stopSelf()
            return false
        }
    }

    private object MeshServiceNotify {
        fun registerPowerListeners(service: NighthawkMeshService) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    service.registerReceiver(
                        service.batteryReceiver,
                        IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                        Context.RECEIVER_NOT_EXPORTED,
                    )
                } else {
                    @Suppress("UnspecifiedRegisterReceiverFlag")
                    service.registerReceiver(
                        service.batteryReceiver,
                        IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                    )
                }
            } catch (_: Exception) {
            }
            val cm = service.getSystemService(ConnectivityManager::class.java) ?: return
            service.connectivity = cm
            try {
                cm.registerNetworkCallback(
                    NetworkRequest
                        .Builder()
                        .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                        .build(),
                    service.networkCallback,
                )
            } catch (_: Exception) {
            }
        }

        fun unregisterPowerListeners(service: NighthawkMeshService) {
            try {
                service.unregisterReceiver(service.batteryReceiver)
            } catch (_: Exception) {
            }
            try {
                service.connectivity?.unregisterNetworkCallback(service.networkCallback)
            } catch (_: Exception) {
            }
            service.connectivity = null
        }

        fun createChannelIfNeeded(service: NighthawkMeshService) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = service.getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    service.getString(R.string.mesh_fg_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }

        fun refreshNotification(service: NighthawkMeshService) {
            if (!service.foregroundPromoted) return
            try {
                val manager = service.getSystemService(NOTIFICATION_SERVICE) as NotificationManager
                manager.notify(NOTIFICATION_ID, buildNotification(service))
            } catch (_: Exception) {
            }
        }

        fun buildNotification(service: NighthawkMeshService): Notification {
            val stop =
                PendingIntent.getService(
                    service,
                    0,
                    Intent(service, NighthawkMeshService::class.java).setAction(ACTION_STOP),
                    PendingIntent.FLAG_IMMUTABLE,
                )
            val launch =
                service.packageManager.getLaunchIntentForPackage(service.packageName)?.let { intent ->
                    intent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    PendingIntent.getActivity(
                        service,
                        1,
                        intent,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                }
            val peers = service.radio?.peerCount ?: 0
            publishPeerCount(peers)
            return NotificationCompat
                .Builder(service, CHANNEL_ID)
                .setContentTitle(service.getString(R.string.mesh_fg_notif_title))
                .setContentText(service.getString(R.string.mesh_fg_notif_peers, peers))
                .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(launch)
                .addAction(0, service.getString(R.string.mesh_fg_stop), stop)
                .build()
        }
    }

    companion object {
        private const val CHANNEL_ID = "nighthawk_mesh"
        private const val NOTIFICATION_ID = 10086
        private const val DAG_SYNC_INTERVAL_MS = 15_000L
        const val ACTION_STOP: String = "com.nighthawkapps.mesh.STOP"
        const val ACTION_POWER: String = "com.nighthawkapps.mesh.POWER"

        @Volatile
        var isActive: Boolean = false
            private set

        private val hudPeers = MutableStateFlow(0)

        /** Live BLE peer-table size. Pushed by the radio on every admit/forget, not polled. */
        val hudPeerCountFlow: StateFlow<Int> = hudPeers.asStateFlow()

        internal fun publishPeerCount(peers: Int) {
            hudPeers.value = peers
        }

        @Volatile
        private var runningContext: Context? = null

        fun startFromForeground(context: Context): Boolean {
            val activity = requireActivity(context) ?: return false
            return launchIfPermitted(activity)
        }

        fun startFromBootExemption(context: Context): Boolean {
            if (!MeshPermissionGate.isMeshSdkSupported()) return false
            return startBootService(context)
        }

        fun notifyPowerChanged() {
            val ctx = runningContext ?: return
            try {
                ctx.startService(
                    Intent(ctx, NighthawkMeshService::class.java).setAction(ACTION_POWER),
                )
            } catch (_: Exception) {
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, NighthawkMeshService::class.java))
            } catch (e: SecurityException) {
                Twig.error(e) { "mesh: stop failed" }
            } catch (e: IllegalStateException) {
                Twig.error(e) { "mesh: stop failed" }
            } catch (e: IllegalArgumentException) {
                Twig.error(e) { "mesh: stop failed" }
            }
        }

        private fun requireActivity(context: Context): Activity? {
            val activity = context.findActivity()
            if (activity != null) return activity
            Twig.warn { "mesh: FGS start refused — not an Activity" }
            return null
        }

        private fun launchIfPermitted(activity: Activity): Boolean {
            if (!MeshPermissionGate.isMeshSdkSupported()) return false
            return launchOrPing(activity)
        }

        private fun launchOrPing(activity: Activity): Boolean {
            if (isActive) {
                notifyPowerChanged()
                return true
            }
            return tryStart(activity, "mesh: cannot start FGS from this process state")
        }

        private fun startBootService(context: Context): Boolean {
            if (isActive) return true
            return tryStart(context.applicationContext, "mesh: boot FGS start blocked")
        }

        private fun tryStart(
            context: Context,
            failureMessage: String,
        ): Boolean =
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, NighthawkMeshService::class.java),
                )
                true
            } catch (e: SecurityException) {
                logStartFailure(e, failureMessage)
            } catch (e: IllegalStateException) {
                logStartFailure(e, failureMessage)
            } catch (e: IllegalArgumentException) {
                logStartFailure(e, failureMessage)
            }

        private fun logStartFailure(
            error: Exception,
            failureMessage: String,
        ): Boolean {
            Twig.error(error) { failureMessage }
            return false
        }
    }
}

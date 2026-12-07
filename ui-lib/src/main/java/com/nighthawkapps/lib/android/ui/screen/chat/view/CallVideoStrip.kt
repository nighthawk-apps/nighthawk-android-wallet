package com.nighthawkapps.lib.android.ui.screen.chat.view

import android.Manifest
import android.content.pm.PackageManager
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatController
import com.nighthawkapps.lib.android.sdk.chat.call.NhCallCameraLifecycle
import com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession
import java.util.concurrent.Executors

/**
 * Compact live video strip rendered below [CallStatusBanner] during active video calls.
 *
 * Shows the remote H.264 `SurfaceView` (with a clean placeholder until peer frames arrive)
 * and an optional CameraX front-camera preview + I420 frame feed when camera is enabled.
 */
@Composable
internal fun CallVideoStrip(
    snapshot: NhCallSession.Snapshot,
    controller: DarkfiChatController,
    modifier: Modifier = Modifier,
) {
    val showVideoUi =
        snapshot.video &&
            (
                snapshot.phase == NhCallSession.Phase.Active ||
                    snapshot.phase == NhCallSession.Phase.Incoming
            )
    if (!showVideoUi) return

    val context = LocalContext.current
    // Re-check on phase change: CAMERA is usually granted by the accept-time prompt,
    // after this strip first composed during Incoming.
    val hasCameraPermission =
        remember(context, snapshot.videoEnabled, snapshot.phase) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        }
    // Keyed like the DisposableEffect below that shuts it down.
    val analysisExecutor = remember(snapshot.callId) { Executors.newSingleThreadExecutor() }

    DisposableEffect(snapshot.callId) {
        onDispose {
            controller.attachRemoteVideoSurface(null)
            controller.setUiCameraAttached(false)
            analysisExecutor.shutdown()
            NhCallCameraLifecycle.pause()
        }
    }

    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(132.dp)
                    .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surface),
                contentAlignment = Alignment.Center,
            ) {
                AndroidView(
                    factory = { ctx ->
                        SurfaceView(ctx).apply {
                            holder.addCallback(
                                object : SurfaceHolder.Callback {
                                    override fun surfaceCreated(holder: SurfaceHolder) {
                                        controller.attachRemoteVideoSurface(holder.surface)
                                    }

                                    override fun surfaceChanged(
                                        holder: SurfaceHolder,
                                        format: Int,
                                        width: Int,
                                        height: Int,
                                    ) {
                                        controller.attachRemoteVideoSurface(holder.surface)
                                    }

                                    override fun surfaceDestroyed(holder: SurfaceHolder) {
                                        controller.attachRemoteVideoSurface(null)
                                    }
                                },
                            )
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                if (snapshot.videoRxFrames <= 0L) {
                    Text(
                        text = if (snapshot.mediaLinked) "Waiting for their video…" else "Connecting video…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Camera only after answer; never open it while the call is still ringing.
            if (snapshot.phase == NhCallSession.Phase.Active && snapshot.videoEnabled && hasCameraPermission) {
                // Main-thread flag: the provider future can resolve after dispose or a background
                // hangup, and must not resume/bind the camera then.
                val cameraWanted = remember { booleanArrayOf(true) }
                // The bound Preview, kept so Home can drop it without stopping ImageAnalysis.
                val boundPreview = remember { arrayOfNulls<Preview>(1) }
                val activityLifecycle = LocalLifecycleOwner.current.lifecycle
                DisposableEffect(activityLifecycle) {
                    // Home destroys the PreviewView surface. Preview and ImageAnalysis share one
                    // capture session, so a dead preview surface stops analysis too and the peer
                    // sees frozen video. Unbind only Preview while stopped; rebind on return.
                    val observer =
                        LifecycleEventObserver { _, event ->
                            val preview = boundPreview[0] ?: return@LifecycleEventObserver
                            val future = ProcessCameraProvider.getInstance(context)
                            if (!future.isDone) return@LifecycleEventObserver
                            val provider = runCatching { future.get() }.getOrNull() ?: return@LifecycleEventObserver
                            when (event) {
                                Lifecycle.Event.ON_STOP -> {
                                    runCatching { provider.unbind(preview) }
                                }

                                Lifecycle.Event.ON_START -> {
                                    val stillActive =
                                        NhCallSession.snapshot.value?.phase == NhCallSession.Phase.Active
                                    if (cameraWanted[0] && stillActive && !provider.isBound(preview)) {
                                        runCatching {
                                            provider.bindToLifecycle(
                                                NhCallCameraLifecycle,
                                                CameraSelector.DEFAULT_FRONT_CAMERA,
                                                preview,
                                            )
                                        }
                                    }
                                }

                                else -> {}
                            }
                        }
                    activityLifecycle.addObserver(observer)
                    onDispose { activityLifecycle.removeObserver(observer) }
                }
                DisposableEffect(Unit) {
                    cameraWanted[0] = true
                    controller.setUiCameraAttached(true)
                    onDispose {
                        boundPreview[0] = null
                        cameraWanted[0] = false
                        NhCallCameraLifecycle.pause()
                        runCatching {
                            val future = ProcessCameraProvider.getInstance(context)
                            if (future.isDone) {
                                future.get().unbindAll()
                            }
                        }
                        controller.setUiCameraAttached(false)
                    }
                }
                Box(
                    modifier =
                        Modifier
                            .width(92.dp)
                            .fillMaxSize()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surface),
                    contentAlignment = Alignment.Center,
                ) {
                    AndroidView(
                        factory = { ctx ->
                            val previewView = PreviewView(ctx)
                            val future = ProcessCameraProvider.getInstance(ctx)
                            future.addListener(
                                listener@{
                                    val stillActive =
                                        NhCallSession.snapshot.value?.phase == NhCallSession.Phase.Active
                                    if (!cameraWanted[0] || !stillActive) return@listener
                                    runCatching {
                                        val provider = future.get()
                                        val preview =
                                            Preview.Builder().build().also {
                                                it.surfaceProvider = previewView.surfaceProvider
                                            }
                                        val analysis =
                                            ImageAnalysis
                                                .Builder()
                                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                                .build()
                                                .also { ia ->
                                                    ia.setAnalyzer(analysisExecutor) { image ->
                                                        try {
                                                            val i420 = yuv420ToI420(image)
                                                            controller.pushLocalCameraI420Frame(
                                                                i420 = i420,
                                                                width = image.width,
                                                                height = image.height,
                                                                timestampUs = image.imageInfo.timestamp / 1000L,
                                                            )
                                                        } finally {
                                                            image.close()
                                                        }
                                                    }
                                                }
                                        provider.unbindAll()
                                        // Stay RESUMED across Home so ImageAnalysis keeps
                                        // feeding the call after the activity stops.
                                        NhCallCameraLifecycle.resume()
                                        provider.bindToLifecycle(
                                            NhCallCameraLifecycle,
                                            CameraSelector.DEFAULT_FRONT_CAMERA,
                                            preview,
                                            analysis,
                                        )
                                        boundPreview[0] = preview
                                    }
                                },
                                ContextCompat.getMainExecutor(ctx),
                            )
                            previewView
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

private fun yuv420ToI420(image: ImageProxy): ByteArray {
    val w = image.width
    val h = image.height
    val ySize = w * h
    val uvSize = (w / 2) * (h / 2)
    val out = ByteArray(ySize + uvSize * 2)

    val yPlane = image.planes[0]
    val uPlane = image.planes[1]
    val vPlane = image.planes[2]

    var pos = 0
    val yBuf = yPlane.buffer
    for (row in 0 until h) {
        val rowStart = row * yPlane.rowStride
        for (col in 0 until w) {
            out[pos++] = yBuf.get(rowStart + col * yPlane.pixelStride)
        }
    }
    val uBuf = uPlane.buffer
    for (row in 0 until h / 2) {
        val rowStart = row * uPlane.rowStride
        for (col in 0 until w / 2) {
            out[pos++] = uBuf.get(rowStart + col * uPlane.pixelStride)
        }
    }
    val vBuf = vPlane.buffer
    for (row in 0 until h / 2) {
        val rowStart = row * vPlane.rowStride
        for (col in 0 until w / 2) {
            out[pos++] = vBuf.get(rowStart + col * vPlane.pixelStride)
        }
    }
    return out
}

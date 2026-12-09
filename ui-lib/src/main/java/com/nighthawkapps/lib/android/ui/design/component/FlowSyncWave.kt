package com.nighthawkapps.lib.android.ui.design.component

import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Dots per row. */
const val FLOW_DOTS = 8

/** Seconds of history each row is normalized against. */
const val FLOW_WINDOW = 30

/** Samples a peak stays tinted. */
const val FLOW_PEAK_HOLD = 3

private const val SAMPLE_POLL_INTERVAL_MS = 1000L
private const val FLOW_GRID_HEIGHT_DP = 64
private const val FLOW_STEP_NS = 1_000_000_000L
private const val NS_PER_SECOND = 1e9
private const val MIN_DELTA_SECONDS = 0.05
private const val MS_PER_SECOND = 1000.0
private const val MAX_HASH_DRAIN = 0.45
private const val HASH_DRAIN_WINDOW_SECONDS = 0.9
private const val MAX_DECRYPT_DRAIN = 0.6
private const val DECRYPT_DRAIN_WINDOW_SECONDS = 0.7
private const val OMR_ACTIVE_WEIGHT = 0.75
private const val OMR_IDLE_WEIGHT = 0.4
private const val OMR_DECRYPT_SHARE = 0.6
private const val NORMALIZE_EPSILON = 1e-9
private const val ESTIMATED_COMPACT_BLOCK_BYTES = 768.0
private const val PEDERSEN_HASHES_PER_BLOCK = 8
private const val OUTPUTS_PER_BLOCK = 2

private const val EMPTY_ALPHA = 0.28f
private const val PEAK_ALPHA = 0.38f
private const val SCAN_ALPHA = 0.6f
private const val GROWING_MIN = 0.05f
private const val GROWING_GAIN = 0.6f
private const val EASE_SECONDS = 0.25
private const val BREATH_SECONDS = 1.6
private const val BREATH_DEPTH = 0.12f
private const val MAX_FRAME_SECONDS = 0.25
private const val MAX_PITCH_DP = 18
private const val PITCH_ASPECT = 1.35f
private const val DOT_FILL = 0.3f
private const val MIN_RADIUS_DP = 1.5f

private val OMR_STATUS_KEYWORDS =
    listOf("digest", "pir", "clue", "2/2", "det-key", "unifomr")

/** One row per sync stage, top to bottom. */
enum class FlowRowName {
    /** Bytes per second of compact blocks. */
    Network,

    /** Trial decryption of new outputs. */
    Decrypt,

    /** Merkle (Pedersen) hashing of new commitments. */
    Tree,

    /** UnifOMR clue and PIR work; empty in trial-decrypt sync. */
    Omr,
}

/** A row's current rate and held peak, both 0..1 of its recent peak. */
data class FlowRow(
    val level: Float,
    val peak: Float,
)

/** One frame of the grid. [flight] is the startup scan position, null once real progress arrives. */
data class FlowGrid(
    val rows: Map<FlowRowName, FlowRow>,
    val flight: Int?,
)

data class FlowSyncWaveColors(
    val networkColor: Color,
    val decryptColor: Color,
    val treeColor: Color,
    val omrColor: Color,
) {
    fun of(row: FlowRowName): Color =
        when (row) {
            FlowRowName.Network -> networkColor
            FlowRowName.Decrypt -> decryptColor
            FlowRowName.Tree -> treeColor
            FlowRowName.Omr -> omrColor
        }
}

/** Four theme roles, so every Nighthawk theme gets its own set of row colors. */
@Composable
fun defaultFlowSyncWaveColors(): FlowSyncWaveColors =
    FlowSyncWaveColors(
        networkColor = MaterialTheme.colorScheme.primary,
        decryptColor = MaterialTheme.colorScheme.tertiary,
        treeColor = WalletTheme.colors.reference,
        omrColor = MaterialTheme.colorScheme.secondary,
    )

/** Warmer order while DarkIRC is still handshaking (peers / DAG / history). */
@Composable
fun connectingFlowSyncWaveColors(): FlowSyncWaveColors =
    FlowSyncWaveColors(
        networkColor = WalletTheme.colors.reference,
        decryptColor = MaterialTheme.colorScheme.tertiary,
        treeColor = MaterialTheme.colorScheme.primary,
        omrColor = MaterialTheme.colorScheme.secondary,
    )

/**
 * Sync flow grid in the active Nighthawk theme: four rows (network, decrypt,
 * tree, UnifOMR) of eight dots, each row in its theme color. A dot is empty (a
 * light outline), tinted (the row's held peak) or filled (its current rate).
 * Levels ease between the once-a-second samples, the next dot fades in as a row
 * climbs, and the leading filled dot breathes.
 *
 * [startupFlight]: until [scannedBlocks] moves, a tinted scan sweeps the rows. It
 * is never filled, so it cannot be mistaken for work.
 */
@Composable
fun FlowSyncWave(
    scannedBlocks: Long,
    unifomr: Boolean,
    statusMessage: String,
    isActive: Boolean,
    modifier: Modifier = Modifier,
    colors: FlowSyncWaveColors = defaultFlowSyncWaveColors(),
    startupFlight: Boolean = true,
) {
    val sampler = remember { FlowStreamSampler() }
    val shown = remember { FlowRowName.entries.associateWith { floatArrayOf(0f, 0f) } }
    var grid by remember { mutableStateOf(sampler.snapshot()) }
    var frameNs by remember { mutableLongStateOf(0L) }
    var lastFrameNs by remember { mutableLongStateOf(0L) }
    val latestHeight by rememberUpdatedState(scannedBlocks)
    val latestUnifomr by rememberUpdatedState(unifomr)
    val latestMessage by rememberUpdatedState(statusMessage)
    val latestFlight by rememberUpdatedState(startupFlight)
    val reduceMotion =
        Settings.Global.getFloat(
            LocalContext.current.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) == 0f

    fun sample() {
        grid =
            sampler.ingest(
                scannedHeight = latestHeight,
                unifomr = latestUnifomr,
                statusMessage = latestMessage,
                nowMs = System.currentTimeMillis().toDouble(),
                startupFlight = latestFlight,
            )
    }

    LaunchedEffect(isActive, reduceMotion) {
        if (!isActive) {
            sampler.reset()
            grid = sampler.snapshot()
            return@LaunchedEffect
        }
        if (reduceMotion) {
            while (true) {
                sample()
                delay(SAMPLE_POLL_INTERVAL_MS)
            }
        }
        val start = System.nanoTime()
        var lastSecond = -1L
        while (true) {
            withFrameNanos { frame ->
                frameNs = frame - start
                val second = frameNs / FLOW_STEP_NS
                if (second != lastSecond) {
                    lastSecond = second
                    sample()
                }
            }
        }
    }

    Canvas(
        modifier =
            Modifier
                .semantics {
                    contentDescription =
                        "Sync activity: four rows for network, decryption, Merkle tree and UnifOMR work. " +
                        "Filled dots show the current rate, tinted dots the recent peak."
                }.then(modifier)
                .fillMaxWidth()
                .height(FLOW_GRID_HEIGHT_DP.dp),
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val dt =
            if (lastFrameNs == 0L) 1.0 else min(MAX_FRAME_SECONDS, (frameNs - lastFrameNs) / NS_PER_SECOND)
        lastFrameNs = frameNs
        val ease = if (reduceMotion) 1f else (1.0 - exp(-max(0.0, dt) / EASE_SECONDS)).toFloat()
        val rows = FlowRowName.entries
        val pitchY = h / rows.size
        val pitchX = min(MAX_PITCH_DP.dp.toPx(), min(w / FLOW_DOTS, pitchY * PITCH_ASPECT))
        val x0 = (w - pitchX * FLOW_DOTS) / 2f + pitchX / 2f
        val radius = max(MIN_RADIUS_DP.dp.toPx(), min(pitchX, pitchY) * DOT_FILL)
        val stroke = Stroke(width = 1.dp.toPx())
        val seconds = frameNs / NS_PER_SECOND
        val flight = grid.flight

        rows.forEachIndexed { row, name ->
            val color = colors.of(name)
            val target = grid.rows.getValue(name)
            val state = shown.getValue(name)
            state[0] += (target.level - state[0]) * ease
            state[1] += (max(target.peak, target.level) - state[1]) * ease
            val filled = state[0] * FLOW_DOTS
            val full = floor(filled + 1e-4f).toInt()
            val growing = filled - full
            val peakDots = (state[1] * FLOW_DOTS).roundToInt()
            val cy = pitchY * (row + 0.5f)
            for (dot in 0 until FLOW_DOTS) {
                val center = Offset(x0 + dot * pitchX, cy)
                var r = radius
                var alpha = EMPTY_ALPHA
                var solid = false
                if (flight != null) {
                    val head = (flight + row * 2) % FLOW_DOTS
                    val tail = (head + FLOW_DOTS - 1) % FLOW_DOTS
                    if (dot == head) {
                        alpha = SCAN_ALPHA
                        solid = true
                    } else if (dot == tail) {
                        alpha = SCAN_ALPHA / 2f
                        solid = true
                    }
                } else if (dot < full) {
                    alpha = 1f
                    solid = true
                    if (dot == full - 1 && !reduceMotion) {
                        r *= 1f + BREATH_DEPTH * sin((seconds / BREATH_SECONDS + row / 4.0) * 2 * PI).toFloat()
                    }
                } else if (dot == full && growing > GROWING_MIN) {
                    alpha = PEAK_ALPHA + (1f - PEAK_ALPHA) * growing * GROWING_GAIN
                    solid = true
                } else if (dot < peakDots) {
                    alpha = PEAK_ALPHA
                    solid = true
                }
                if (solid) {
                    drawCircle(color = color.copy(alpha = alpha), radius = r, center = center)
                } else {
                    drawCircle(color = color.copy(alpha = alpha), radius = r, center = center, style = stroke)
                }
            }
        }
    }
}

/**
 * Turns the wallet's scanned height, sampled about once a second, into per-row
 * rates. Work rows drain a backlog so decryption and hashing trail a download
 * burst; each row is normalized against its own peak over [FLOW_WINDOW] samples.
 */
class FlowStreamSampler {
    private var history = ArrayDeque(List(FLOW_WINDOW) { Sample.ZERO })
    private var lastHeight: Long? = null
    private var lastMs: Double? = null
    private var pendingHashes = 0.0
    private var pendingDecrypts = 0.0
    private var sawProgress = false
    private var flightStep = 0

    /** True while the grid shows the startup scan instead of measured rates. */
    val inStartupFlight: Boolean
        get() = !sawProgress

    fun reset() {
        history = ArrayDeque(List(FLOW_WINDOW) { Sample.ZERO })
        lastHeight = null
        lastMs = null
        pendingHashes = 0.0
        pendingDecrypts = 0.0
        sawProgress = false
        flightStep = 0
    }

    /**
     * Re-anchor the height baseline without touching the scan or history, e.g. when the first
     * real wallet snapshot replaces a placeholder height, so the hand-off is not progress.
     */
    fun rebase(
        scannedHeight: Long,
        nowMs: Double,
    ) {
        lastHeight = scannedHeight
        lastMs = nowMs
    }

    fun snapshot(flight: Int? = null): FlowGrid = gridFromHistory(history, flight)

    private fun nextFlight(): FlowGrid {
        val position = flightStep % FLOW_DOTS
        flightStep += 1
        return snapshot(position)
    }

    fun ingest(
        scannedHeight: Long,
        unifomr: Boolean,
        statusMessage: String,
        nowMs: Double,
        startupFlight: Boolean = false,
    ): FlowGrid {
        val previousHeight = lastHeight
        val previousMs = lastMs
        lastHeight = scannedHeight
        lastMs = nowMs
        if (previousHeight == null || previousMs == null) {
            return if (startupFlight) nextFlight() else snapshot()
        }
        val dt = max(MIN_DELTA_SECONDS, (nowMs - previousMs) / MS_PER_SECOND)
        val blocks = max(0L, scannedHeight - previousHeight)
        if (blocks > 0) sawProgress = true
        if (startupFlight && !sawProgress) return nextFlight()

        pendingHashes += blocks * PEDERSEN_HASHES_PER_BLOCK
        pendingDecrypts += blocks * OUTPUTS_PER_BLOCK
        val hashes = pendingHashes * min(MAX_HASH_DRAIN, dt / HASH_DRAIN_WINDOW_SECONDS)
        val decrypts = pendingDecrypts * min(MAX_DECRYPT_DRAIN, dt / DECRYPT_DRAIN_WINDOW_SECONDS)
        pendingHashes -= hashes
        pendingDecrypts -= decrypts
        val weight = omrWeight(unifomr, statusMessage)
        history.removeFirst()
        history.addLast(
            Sample(
                network = blocks * ESTIMATED_COMPACT_BLOCK_BYTES / dt,
                // UnifOMR only trial-decrypts the heights its clues match.
                decrypt = decrypts / dt * (1 - weight * OMR_DECRYPT_SHARE),
                tree = hashes / dt,
                omr = hashes / dt * weight,
            ),
        )
        return snapshot()
    }

    data class Sample(
        val network: Double,
        val decrypt: Double,
        val tree: Double,
        val omr: Double,
    ) {
        fun of(row: FlowRowName): Double =
            when (row) {
                FlowRowName.Network -> network
                FlowRowName.Decrypt -> decrypt
                FlowRowName.Tree -> tree
                FlowRowName.Omr -> omr
            }

        companion object {
            val ZERO = Sample(0.0, 0.0, 0.0, 0.0)
        }
    }

    companion object {
        fun omrWeight(
            unifomr: Boolean,
            statusMessage: String,
        ): Double {
            if (!unifomr) return 0.0
            val message = statusMessage.lowercase()
            return if (OMR_STATUS_KEYWORDS.any { message.contains(it) }) OMR_ACTIVE_WEIGHT else OMR_IDLE_WEIGHT
        }

        /** Normalize the newest sample of each row against that row's window peak. */
        fun gridFromHistory(
            history: List<Sample>,
            flight: Int?,
        ): FlowGrid {
            val rows =
                FlowRowName.entries.associateWith { name ->
                    val peak = max(history.maxOfOrNull { it.of(name) } ?: 0.0, NORMALIZE_EPSILON)
                    val recent = history.takeLast(FLOW_PEAK_HOLD).map { min(1.0, it.of(name) / peak).toFloat() }
                    val level = recent.lastOrNull() ?: 0f
                    FlowRow(level = level, peak = max(level, recent.maxOrNull() ?: 0f))
                }
            return FlowGrid(rows = rows, flight = flight)
        }
    }
}

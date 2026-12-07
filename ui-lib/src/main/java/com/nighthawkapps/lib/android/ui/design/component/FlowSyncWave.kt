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
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val SAMPLE_POLL_INTERVAL_MS = 1000L
private const val FLOW_WAVE_HEIGHT_DP = 59
private const val FLOW_DOT_COLS = 2
private const val FLOW_DOT_ROWS = 8
private const val FLOW_HALF_ROWS = 4
private const val FLOW_LEVELS = 8
private const val FLOW_STEP_NS = 1_000_000_000L
private const val DOT_CENTER_OFFSET = 0.5f
private const val MIN_DELTA_SECONDS = 0.05
private const val MS_PER_SECOND = 1000.0
private const val MAX_DRAIN_FRACTION = 0.45
private const val DRAIN_WINDOW_SECONDS = 0.9
private const val OMR_ACTIVE_WEIGHT = 0.75
private const val OMR_IDLE_WEIGHT = 0.4
private const val NORMALIZE_EPSILON = 1e-6

/** Light "in flight" fill (out of 8 dots) while only the handshake is running. */
private val STARTUP_FLIGHT_LEVELS = intArrayOf(1, 2, 3, 2)

private val OMR_STATUS_KEYWORDS =
    listOf("digest", "pir", "clue", "2/2", "det-key", "unifomr")

data class FlowSyncWaveColors(
    val downloadColor: Color,
    val decryptColor: Color,
    val omrColor: Color,
    val axisColor: Color,
)

@Composable
fun defaultFlowSyncWaveColors(): FlowSyncWaveColors =
    FlowSyncWaveColors(
        downloadColor = MaterialTheme.colorScheme.primary,
        decryptColor = WalletTheme.colors.reference,
        omrColor = MaterialTheme.colorScheme.onSecondaryContainer,
        axisColor = WalletTheme.colors.secondaryTitleText,
    )

/** Warmer theme tint while DarkIRC is still handshaking (peers / DAG / history). */
@Composable
fun connectingFlowSyncWaveColors(): FlowSyncWaveColors =
    FlowSyncWaveColors(
        downloadColor = WalletTheme.colors.reference,
        decryptColor = MaterialTheme.colorScheme.tertiary,
        omrColor = MaterialTheme.colorScheme.secondary,
        axisColor = WalletTheme.colors.secondaryTitleText,
    )

/**
 * Flow graph in the active Nighthawk theme. Every dot starts as a light
 * outline. Columns that have stepped left are a solid darker shade of the
 * theme color, at the same size. The newest column is
 * solid, and how many dots are solid follows bytes per second. The strip
 * glides left once a second.
 *
 * [startupFlight]: while a connection is coming up and [scannedBlocks] has not
 * moved yet, the upper half steps through a light "in flight" fill so the strip
 * never sits blank. The lower (work) half stays empty, so it never looks like
 * chain height moved. The first real progress switches to rate-following.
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
    var columns by remember { mutableStateOf(sampler.snapshot()) }
    var spinNs by remember { mutableLongStateOf(0L) }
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

    LaunchedEffect(isActive, reduceMotion) {
        if (!isActive) {
            sampler.reset()
            columns = sampler.snapshot()
            spinNs = 0L
            return@LaunchedEffect
        }
        if (reduceMotion) {
            while (true) {
                columns =
                    sampler.ingest(
                        scannedHeight = latestHeight,
                        unifomr = latestUnifomr,
                        statusMessage = latestMessage,
                        nowMs = System.currentTimeMillis().toDouble(),
                        startupFlight = latestFlight,
                    )
                delay(SAMPLE_POLL_INTERVAL_MS)
            }
        }
        val start = System.nanoTime()
        var lastSecond = -1L
        while (true) {
            withFrameNanos { frame ->
                val elapsed = frame - start
                spinNs = elapsed
                val second = elapsed / FLOW_STEP_NS
                if (second != lastSecond) {
                    lastSecond = second
                    columns =
                        sampler.ingest(
                            scannedHeight = latestHeight,
                            unifomr = latestUnifomr,
                            statusMessage = latestMessage,
                            nowMs = System.currentTimeMillis().toDouble(),
                            startupFlight = latestFlight,
                        )
                }
            }
        }
    }

    Canvas(
        modifier =
            Modifier
                .semantics {
                    contentDescription =
                        "Sync graph in the current theme. Light outlines, a darker fill on columns that have moved left, and the theme color on the live byte rate."
                }.then(modifier)
                .fillMaxWidth()
                .height(FLOW_WAVE_HEIGHT_DP.dp),
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f || columns.isEmpty()) return@Canvas
        val inset = 2.dp.toPx()
        val pitchX = w / columns.size
        val cellW = max(8f, pitchX - 2.dp.toPx())
        val cellH = h - inset * 2f
        val radius = min(1.6.dp.toPx(), min(cellW * 0.14f, cellH / FLOW_DOT_ROWS * 0.32f))
        val stroke = Stroke(width = 1.dp.toPx())
        val frac = if (reduceMotion) 0f else (spinNs % FLOW_STEP_NS) / FLOW_STEP_NS.toFloat()
        val liveIndex = columns.lastIndex
        columns.forEachIndexed { index, column ->
            val x = (index + DOT_CENTER_OFFSET - frac) * pitchX
            if (x < -cellW || x > w + cellW) return@forEachIndexed
            val downloadFilled = (column.download * FLOW_LEVELS).roundToInt().coerceIn(0, FLOW_LEVELS)
            val work = min(1f, column.pedersen + column.unifomr)
            val workFilled = (work * FLOW_LEVELS).roundToInt().coerceIn(0, FLOW_LEVELS)
            val workColor = if (column.unifomr > column.pedersen) colors.omrColor else colors.decryptColor
            val live = index == liveIndex
            for (row in 0 until FLOW_DOT_ROWS) {
                for (col in 0 until FLOW_DOT_COLS) {
                    val downloadHalf = row < FLOW_HALF_ROWS
                    val localRow = row % FLOW_HALF_ROWS
                    val outward = if (downloadHalf) FLOW_HALF_ROWS - 1 - localRow else localRow
                    val level = outward * 2 + col
                    val filledCount = if (downloadHalf) downloadFilled else workFilled
                    val color = if (downloadHalf) colors.downloadColor else workColor
                    val cx = x + cellW * if (col == 0) -0.18f else 0.18f
                    val cy = inset + cellH * (row + 0.5f) / FLOW_DOT_ROWS
                    if (level < filledCount) {
                        drawCircle(
                            color = if (live) color else color.deepened(),
                            radius = radius,
                            center = Offset(cx, cy),
                        )
                    } else {
                        drawCircle(
                            color = color.copy(alpha = 0.28f),
                            radius = radius,
                            center = Offset(cx, cy),
                            style = stroke,
                        )
                    }
                }
            }
        }
    }
}

private fun Color.deepened(amount: Float = 0.55f): Color =
    copy(
        red = red * (1f - amount),
        green = green * (1f - amount),
        blue = blue * (1f - amount),
        alpha = 1f,
    )

data class FlowStreamColumn(
    val download: Float,
    val pedersen: Float,
    val unifomr: Float,
)

class FlowStreamSampler {
    private val history = ArrayList<Sample>(COLUMN_COUNT)
    private var lastHeight: Long? = null
    private var lastMs: Double? = null
    private var pendingHashes = 0.0
    private var sawProgress = false
    private var flightStep = 0

    init {
        repeat(COLUMN_COUNT) { history.add(Sample.ZERO) }
    }

    fun reset() {
        history.clear()
        repeat(COLUMN_COUNT) { history.add(Sample.ZERO) }
        lastHeight = null
        lastMs = null
        pendingHashes = 0.0
        sawProgress = false
        flightStep = 0
    }

    /** True while the strip shows the startup "in flight" fill instead of a measured rate. */
    val inStartupFlight: Boolean
        get() = !sawProgress

    fun snapshot(): List<FlowStreamColumn> = normalize(history)

    fun ingest(
        scannedHeight: Long,
        unifomr: Boolean,
        statusMessage: String,
        nowMs: Double,
        startupFlight: Boolean = false,
    ): List<FlowStreamColumn> {
        val previousHeight = lastHeight
        val previousMs = lastMs
        lastHeight = scannedHeight
        lastMs = nowMs
        if (previousHeight == null || previousMs == null) {
            if (startupFlight) pushFlight()
            return snapshot()
        }
        val dt = max(MIN_DELTA_SECONDS, (nowMs - previousMs) / MS_PER_SECOND)
        val blocks = max(0L, scannedHeight - previousHeight).toDouble()
        if (blocks > 0) sawProgress = true
        if (startupFlight && !sawProgress) {
            pushFlight()
            return snapshot()
        }
        val download = blocks * ESTIMATED_COMPACT_BLOCK_BYTES / dt
        pendingHashes += blocks * PEDERSEN_HASHES_PER_BLOCK
        val drainFrac = min(MAX_DRAIN_FRACTION, dt / DRAIN_WINDOW_SECONDS)
        val drained = pendingHashes * drainFrac
        pendingHashes -= drained
        val hashRate = drained / dt
        val omrWeight = omrWeight(unifomr, statusMessage)
        if (history.isNotEmpty()) history.removeAt(0)
        history.add(
            Sample(
                download = download,
                pedersen = hashRate * (1 - omrWeight),
                unifomr = hashRate * omrWeight,
            ),
        )
        return snapshot()
    }

    private fun pushFlight() {
        val level = STARTUP_FLIGHT_LEVELS[flightStep % STARTUP_FLIGHT_LEVELS.size]
        flightStep += 1
        if (history.isNotEmpty()) history.removeAt(0)
        history.add(Sample.ZERO.copy(flight = level.toDouble() / FLOW_LEVELS))
    }

    companion object {
        const val COLUMN_COUNT = 27
        const val ESTIMATED_COMPACT_BLOCK_BYTES = 768.0
        const val PEDERSEN_HASHES_PER_BLOCK = 8.0

        fun omrWeight(
            unifomr: Boolean,
            statusMessage: String,
        ): Double {
            if (!unifomr) return 0.0
            val message = statusMessage.lowercase()
            return if (OMR_STATUS_KEYWORDS.any { message.contains(it) }) {
                OMR_ACTIVE_WEIGHT
            } else {
                OMR_IDLE_WEIGHT
            }
        }

        fun normalize(samples: List<Sample>): List<FlowStreamColumn> {
            val downloadPeak = max(samples.maxOfOrNull { it.download } ?: 0.0, NORMALIZE_EPSILON)
            val lowerPeak = max(samples.maxOfOrNull { it.pedersen + it.unifomr } ?: 0.0, NORMALIZE_EPSILON)
            return samples.map { sample ->
                val lower = sample.pedersen + sample.unifomr
                val height = lower / lowerPeak
                val omrShare = if (lower > 0) sample.unifomr / lower else 0.0
                FlowStreamColumn(
                    download = max(sample.flight, min(1.0, sample.download / downloadPeak)).toFloat(),
                    pedersen = min(1.0, height * (1 - omrShare)).toFloat(),
                    unifomr = min(1.0, height * omrShare).toFloat(),
                )
            }
        }
    }

    data class Sample(
        val download: Double,
        val pedersen: Double,
        val unifomr: Double,
        /** Absolute startup-flight fill (0..1); not normalized against measured peaks. */
        val flight: Double = 0.0,
    ) {
        companion object {
            val ZERO = Sample(0.0, 0.0, 0.0)
        }
    }
}

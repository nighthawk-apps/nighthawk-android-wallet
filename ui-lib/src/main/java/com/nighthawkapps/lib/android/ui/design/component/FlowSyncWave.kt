package com.nighthawkapps.lib.android.ui.design.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val SAMPLE_POLL_INTERVAL_MS = 200L
private const val FLOW_WAVE_HEIGHT_DP = 56
private const val FLOW_WAVE_ROWS = 5
private const val HALF_HEIGHT_FACTOR = 0.5f
private const val MIN_PITCH_Y_PX = 3f
private const val VERTICAL_PADDING_DP = 4
private const val MAX_DOT_RADIUS_DP = 2.1f
private const val DOT_RADIUS_PITCH_RATIO = 0.22f
private const val AXIS_DOT_RADIUS_DP = 1.1f
private const val AXIS_DOT_ALPHA = 0.45f
private const val DOT_CENTER_OFFSET = 0.5f
private const val DOT_BASE_ALPHA = 0.38f
private const val DOT_DEPTH_ALPHA_SCALE = 0.62f
private const val MIN_DELTA_SECONDS = 0.05
private const val MS_PER_SECOND = 1000.0
private const val MAX_DRAIN_FRACTION = 0.45
private const val DRAIN_WINDOW_SECONDS = 0.9
private const val OMR_ACTIVE_WEIGHT = 0.75
private const val OMR_IDLE_WEIGHT = 0.4
private const val NORMALIZE_EPSILON = 1e-6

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

private data class DotColumnMetrics(
    val x: Float,
    val midY: Float,
    val rows: Int,
    val pitchY: Float,
    val radius: Float,
)

/**
 * Dotted sync stream in the style of Flow v0.3.5. Download sits above the axis
 * in the theme primary color. Pedersen decrypt sits below in the theme secondary
 * accent. UnifOMR, when on, takes a share of that lower half.
 */
@Composable
fun FlowSyncWave(
    scannedBlocks: Long,
    unifomr: Boolean,
    statusMessage: String,
    isActive: Boolean,
    modifier: Modifier = Modifier,
    colors: FlowSyncWaveColors = defaultFlowSyncWaveColors(),
) {
    val sampler = remember { FlowStreamSampler() }
    var columns by remember { mutableStateOf(sampler.snapshot()) }
    val latestHeight by rememberUpdatedState(scannedBlocks)
    val latestUnifomr by rememberUpdatedState(unifomr)
    val latestMessage by rememberUpdatedState(statusMessage)

    LaunchedEffect(isActive) {
        if (!isActive) {
            sampler.reset()
            columns = sampler.snapshot()
            return@LaunchedEffect
        }
        while (true) {
            columns =
                sampler.ingest(
                    scannedHeight = latestHeight,
                    unifomr = latestUnifomr,
                    statusMessage = latestMessage,
                    nowMs = System.currentTimeMillis().toDouble(),
                )
            delay(SAMPLE_POLL_INTERVAL_MS)
        }
    }

    Canvas(
        modifier =
            Modifier
                .semantics { contentDescription = "Sync progress stream" }
                .then(modifier)
                .fillMaxWidth()
                .height(FLOW_WAVE_HEIGHT_DP.dp),
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f || columns.isEmpty()) return@Canvas
        val midY = h * HALF_HEIGHT_FACTOR
        val pitchX = w / columns.size
        val pitchY = max(MIN_PITCH_Y_PX, (midY - VERTICAL_PADDING_DP.dp.toPx()) / FLOW_WAVE_ROWS)
        val radius = min(MAX_DOT_RADIUS_DP.dp.toPx(), pitchX * DOT_RADIUS_PITCH_RATIO)
        val axisRadius = AXIS_DOT_RADIUS_DP.dp.toPx()
        columns.forEachIndexed { index, column ->
            val x = (index + DOT_CENTER_OFFSET) * pitchX
            val metrics =
                DotColumnMetrics(
                    x = x,
                    midY = midY,
                    rows = FLOW_WAVE_ROWS,
                    pitchY = pitchY,
                    radius = radius,
                )
            drawCircle(
                color = colors.axisColor.copy(alpha = AXIS_DOT_ALPHA),
                radius = axisRadius,
                center = Offset(x, midY),
            )
            val downloadRows = (column.download * FLOW_WAVE_ROWS).roundToInt()
            val pedersenRows = (column.pedersen * FLOW_WAVE_ROWS).roundToInt()
            val omrRows = (column.unifomr * FLOW_WAVE_ROWS).roundToInt()
            drawDotRange(metrics, upward = true, startRow = 0, count = downloadRows, color = colors.downloadColor)
            drawDotRange(metrics, upward = false, startRow = 0, count = pedersenRows, color = colors.decryptColor)
            drawDotRange(metrics, upward = false, startRow = pedersenRows, count = omrRows, color = colors.omrColor)
        }
    }
}

private fun DrawScope.drawDotRange(
    metrics: DotColumnMetrics,
    upward: Boolean,
    startRow: Int,
    count: Int,
    color: Color,
) {
    val start = startRow.coerceAtLeast(0)
    val end = min(metrics.rows, start + count)
    if (end <= start) return
    for (row in start until end) {
        val distance = (row + 1).toFloat()
        val y = if (upward) metrics.midY - distance * metrics.pitchY else metrics.midY + distance * metrics.pitchY
        val alpha = DOT_BASE_ALPHA + DOT_DEPTH_ALPHA_SCALE * (distance / metrics.rows)
        drawCircle(color = color.copy(alpha = alpha), radius = metrics.radius, center = Offset(metrics.x, y))
    }
}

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

    init {
        repeat(COLUMN_COUNT) { history.add(Sample.ZERO) }
    }

    fun reset() {
        history.clear()
        repeat(COLUMN_COUNT) { history.add(Sample.ZERO) }
        lastHeight = null
        lastMs = null
        pendingHashes = 0.0
    }

    fun snapshot(): List<FlowStreamColumn> = normalize(history)

    fun ingest(
        scannedHeight: Long,
        unifomr: Boolean,
        statusMessage: String,
        nowMs: Double,
    ): List<FlowStreamColumn> {
        val previousHeight = lastHeight
        val previousMs = lastMs
        lastHeight = scannedHeight
        lastMs = nowMs
        if (previousHeight == null || previousMs == null) return snapshot()
        val dt = max(MIN_DELTA_SECONDS, (nowMs - previousMs) / MS_PER_SECOND)
        val blocks = max(0L, scannedHeight - previousHeight).toDouble()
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

    companion object {
        const val COLUMN_COUNT = 42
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
                    download = min(1.0, sample.download / downloadPeak).toFloat(),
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
    ) {
        companion object {
            val ZERO = Sample(0.0, 0.0, 0.0)
        }
    }
}

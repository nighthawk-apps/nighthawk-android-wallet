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
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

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
    downloadColor: Color = MaterialTheme.colorScheme.primary,
    decryptColor: Color = WalletTheme.colors.reference,
    omrColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    axisColor: Color = WalletTheme.colors.secondaryTitleText,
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
            delay(200)
        }
    }

    Canvas(
        modifier =
            modifier
                .fillMaxWidth()
                .height(56.dp),
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f || columns.isEmpty()) return@Canvas
        val midY = h * 0.5f
        val rows = 5
        val pitchX = w / columns.size
        val pitchY = max(3f, (h * 0.5f - 4.dp.toPx()) / rows)
        val radius = min(2.1.dp.toPx(), pitchX * 0.22f)
        columns.forEachIndexed { index, column ->
            val x = (index + 0.5f) * pitchX
            drawCircle(color = axisColor.copy(alpha = 0.45f), radius = 1.1.dp.toPx(), center = Offset(x, midY))
            drawHalf(x, midY, rows, pitchY, radius, upward = true, fraction = column.download, rowOffset = 0f, color = downloadColor)
            drawHalf(x, midY, rows, pitchY, radius, upward = false, fraction = column.pedersen, rowOffset = 0f, color = decryptColor)
            val pedersenRows = column.pedersen
            drawHalf(
                x,
                midY,
                rows,
                pitchY,
                radius,
                upward = false,
                fraction = column.unifomr,
                rowOffset = pedersenRows,
                color = omrColor,
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawHalf(
    x: Float,
    midY: Float,
    rows: Int,
    pitchY: Float,
    radius: Float,
    upward: Boolean,
    fraction: Float,
    rowOffset: Float,
    color: Color,
) {
    val start = (rowOffset * rows).toInt()
    val end = min(rows, start + (fraction * rows).roundToInt())
    if (end <= start) return
    for (row in start until end) {
        val distance = (row + 1).toFloat()
        val y = if (upward) midY - distance * pitchY else midY + distance * pitchY
        val alpha = 0.38f + 0.62f * (distance / rows)
        drawCircle(color = color.copy(alpha = alpha), radius = radius, center = Offset(x, y))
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
        val dt = max(0.05, (nowMs - previousMs) / 1000.0)
        val blocks = max(0L, scannedHeight - previousHeight).toDouble()
        val download = blocks * ESTIMATED_COMPACT_BLOCK_BYTES / dt
        pendingHashes += blocks * PEDERSEN_HASHES_PER_BLOCK
        val drainFrac = min(0.45, dt / 0.9)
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

        fun omrWeight(unifomr: Boolean, statusMessage: String): Double {
            if (!unifomr) return 0.0
            val message = statusMessage.lowercase()
            return if (
                message.contains("digest") ||
                message.contains("pir") ||
                message.contains("clue") ||
                message.contains("2/2") ||
                message.contains("det-key") ||
                message.contains("unifomr")
            ) {
                0.75
            } else {
                0.4
            }
        }

        fun normalize(samples: List<Sample>): List<FlowStreamColumn> {
            val downloadPeak = max(samples.maxOfOrNull { it.download } ?: 0.0, 1e-6)
            val lowerPeak = max(samples.maxOfOrNull { it.pedersen + it.unifomr } ?: 0.0, 1e-6)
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

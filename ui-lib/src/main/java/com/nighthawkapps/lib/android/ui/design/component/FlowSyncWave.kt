package com.nighthawkapps.lib.android.ui.design.component

import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.sketch.drawSketchDab
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Dots per row of the startup scan (the scan steps through this many positions). */
const val FLOW_DOTS = 8

/** Columns of history, oldest on the left. */
const val FLOW_WINDOW = 60

/** Milliseconds per column: the wave samples this often and keeps flowing while work moves. */
const val FLOW_COLUMN_MS = 100L

/** How long the last measured rate keeps the wave flowing after an update; then it pauses. */
const val FLOW_ACTIVE_HOLD_MS = 1500.0

/** Seconds the window spans, for the left-hand label. */
const val FLOW_WINDOW_SECONDS = (FLOW_WINDOW * FLOW_COLUMN_MS / 1000L).toInt()

/** Samples a peak stays tinted. */
const val FLOW_PEAK_HOLD = 3

private const val SAMPLE_POLL_INTERVAL_MS = FLOW_COLUMN_MS
private const val FLOW_STEP_NS = FLOW_COLUMN_MS * 1_000_000L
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

// Timeline look (after the `flow` terminal monitor): dot columns scroll from
// -60s on the left to now on the right, network above a dashed midline and
// sync work below it.
private const val SIDE_PADDING_DP = 12
private const val GRAPH_HEIGHT_DP = 60
private const val DOT_ROWS = 4

// The window spreads across the full width, within this column pitch range.
private const val MIN_PITCH_DP = 5f
private const val MAX_PITCH_DP = 12f
private const val MIDLINE_GAP_DP = 8f
private const val EMPTY_ALPHA = 0.22f
private const val EMPTY_DAB_ALPHA = 0.16f
private const val OLD_ALPHA = 0.78f
private const val SCAN_ALPHA = 0.55f
private const val SCAN_TAIL = 4
private const val SCAN_COLUMNS_PER_SECOND = 14.0
private const val CURSOR_BLINK_SECONDS = 1.2
private const val MIDLINE_ALPHA = 0.35f
private const val LABEL_ALPHA = 0.6f
private const val KILO = 1024.0

private val OMR_STATUS_KEYWORDS =
    listOf("digest", "pir", "clue", "2/2", "det-key", "unifomr", "compact", "session")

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

/** The active theme's four flow colors: distinct, and readable on light and paper themes. */
@Composable
fun defaultFlowSyncWaveColors(): FlowSyncWaveColors =
    FlowSyncWaveColors(
        networkColor = WalletTheme.colors.flowNetwork,
        decryptColor = WalletTheme.colors.flowDecrypt,
        treeColor = WalletTheme.colors.flowTree,
        omrColor = WalletTheme.colors.flowOmr,
    )

/** Same palette while DarkIRC is still handshaking; the startup scan is tinted, never filled. */
@Composable
fun connectingFlowSyncWaveColors(): FlowSyncWaveColors = defaultFlowSyncWaveColors()

/** `2 KB/s`-style rate. */
internal fun formatRate(bytesPerSecond: Double): String =
    when {
        bytesPerSecond >= KILO * KILO -> "%.1f MB/s".format(bytesPerSecond / (KILO * KILO))
        bytesPerSecond >= KILO -> "${(bytesPerSecond / KILO).roundToInt()} KB/s"
        else -> "${bytesPerSecond.roundToInt()} B/s"
    }

/**
 * Sync activity as a scrolling timeline in the active Nighthawk theme, styled
 * after the `flow` network monitor: one dot column per second, oldest (-60s)
 * on the left and now on the right. Network download grows up from a dashed
 * midline; sync work (trial decryption, Merkle hashing and UnifOMR) grows down
 * from it. Each half is scaled to its own peak over the window. Columns glide
 * left between samples and the newest column is brightest.
 *
 * [startupFlight]: until [scannedBlocks] moves, a tinted scan sweeps along the
 * midline. It is never filled, so it cannot be mistaken for work.
 * [showRates]: the header rates (bytes and notes per second); off where the
 * input is not block progress, such as chat.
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
    showRates: Boolean = true,
) {
    val sampler = remember { FlowStreamSampler() }
    var grid by remember { mutableStateOf(sampler.snapshot()) }
    var frameNs by remember { mutableLongStateOf(0L) }
    var sampleNs by remember { mutableLongStateOf(0L) }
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

    fun sample(atNs: Long) {
        val advancedBefore = sampler.advances
        grid =
            sampler.ingest(
                scannedHeight = latestHeight,
                unifomr = latestUnifomr,
                statusMessage = latestMessage,
                nowMs = System.currentTimeMillis().toDouble(),
                startupFlight = latestFlight,
            )
        // Glide only when a column was added; an idle sample leaves the timeline still.
        if (sampler.advances != advancedBefore) sampleNs = atNs
    }

    LaunchedEffect(isActive, reduceMotion) {
        if (!isActive) {
            sampler.reset()
            grid = sampler.snapshot()
            return@LaunchedEffect
        }
        if (reduceMotion) {
            while (true) {
                sample(0L)
                delay(SAMPLE_POLL_INTERVAL_MS)
            }
        }
        val start = System.nanoTime()
        var lastStep = -1L
        while (true) {
            withFrameNanos { frame ->
                frameNs = frame - start
                val step = frameNs / FLOW_STEP_NS
                if (step != lastStep) {
                    lastStep = step
                    sample(frameNs)
                }
            }
        }
    }

    val columns = remember(grid) { sampler.columns() }
    val latest = remember(grid) { sampler.recentRates() }
    val mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    val small = mono.copy(fontSize = 10.sp, fontWeight = FontWeight.Normal)
    val upColor = colors.networkColor
    val downColor = colors.decryptColor

    val sketch = LocalSketch.current
    val emptyColor = WalletTheme.colors.secondaryTitleText
    val flowDescription = stringResource(R.string.ns_flow_sync_description)
    Column(
        modifier =
            modifier
                .semantics {
                    contentDescription = flowDescription
                }.padding(horizontal = SIDE_PADDING_DP.dp),
    ) {
        if (showRates) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("↓ ${formatRate(latest.network)}", style = mono, color = upColor)
                Text(
                    stringResource(R.string.ns_flow_sync_notes_rate, latest.decrypt.roundToInt()),
                    style = mono,
                    color = downColor,
                )
            }
        }
        Canvas(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(GRAPH_HEIGHT_DP.dp),
        ) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas
            val pitch = (w / columns.size).coerceIn(MIN_PITCH_DP.dp.toPx(), MAX_PITCH_DP.dp.toPx())
            val gap = MIDLINE_GAP_DP.dp.toPx()
            val rowPitch = (h - gap) / (2 * DOT_ROWS)
            val radius = min(pitch, rowPitch) * 0.32f
            val stroke = Stroke(width = 1.dp.toPx())
            val midY = h / 2f
            val count = min(columns.size, max(1, (w / pitch).toInt()))
            val shown = columns.takeLast(count)
            val seconds = frameNs / NS_PER_SECOND
            // Glide one column left after each active sample, then hold until the next one.
            val sinceSample =
                if (reduceMotion || sampleNs == 0L) {
                    0f
                } else {
                    ((frameNs - sampleNs).toDouble() / FLOW_STEP_NS).coerceIn(0.0, 1.0).toFloat()
                }
            val rightX = w - pitch / 2f
            val flight = grid.flight
            val scanHead =
                if (flight == null) {
                    null
                } else if (reduceMotion) {
                    (flight * count / FLOW_DOTS)
                } else {
                    ((seconds * SCAN_COLUMNS_PER_SECOND) % count).toInt()
                }

            drawLine(
                color = upColor.copy(alpha = MIDLINE_ALPHA),
                start = Offset(0f, midY),
                end = Offset(w, midY),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())),
            )

            shown.forEachIndexed { i, column ->
                val age = shown.size - 1 - i
                val x = rightX - (age + sinceSample) * pitch
                if (x < pitch / 2f - pitch) return@forEachIndexed
                val newest = age == 0
                val upDots = ceil(column.first * DOT_ROWS - 1e-4).toInt()
                val downDots = ceil(column.second * DOT_ROWS - 1e-4).toInt()
                val scanned =
                    scanHead?.let { head ->
                        val behind = (head - (count - 1 - age) + count) % count
                        if (behind < SCAN_TAIL) SCAN_ALPHA * (1f - behind.toFloat() / SCAN_TAIL) else 0f
                    } ?: 0f
                for (r in 0 until DOT_ROWS) {
                    val dy = gap / 2f + rowPitch * (r + 0.5f)
                    for ((color, filled, y) in listOf(
                        Triple(upColor, r < upDots && flight == null, midY - dy),
                        Triple(downColor, r < downDots && flight == null, midY + dy),
                    )) {
                        val center = Offset(x, y)
                        if (sketch != null) {
                            // Short dabs of chalk or pencil instead of dots.
                            val alpha =
                                when {
                                    filled -> if (newest) 1f else OLD_ALPHA
                                    r == 0 && scanned > 0f -> scanned
                                    else -> 0f
                                }
                            drawSketchDab(
                                sketch = sketch,
                                center = center,
                                length = pitch * 0.36f,
                                width = min(rowPitch * 0.5f, pitch * 0.46f),
                                color = if (alpha > 0f) color else emptyColor,
                                alpha = if (alpha > 0f) alpha else EMPTY_DAB_ALPHA,
                            )
                            continue
                        }
                        when {
                            filled -> {
                                drawCircle(
                                    color = color.copy(alpha = if (newest) 1f else OLD_ALPHA),
                                    radius = if (newest) radius * 1.15f else radius,
                                    center = center,
                                )
                            }

                            r == 0 && scanned > 0f -> {
                                drawCircle(color = color.copy(alpha = scanned), radius = radius, center = center)
                            }

                            else -> {
                                drawCircle(
                                    color = color.copy(alpha = EMPTY_ALPHA),
                                    radius = radius,
                                    center = center,
                                    style = stroke,
                                )
                            }
                        }
                    }
                }
            }

            // "now" cursor just right of the newest column.
            val blink =
                if (reduceMotion) 1f else (0.55f + 0.45f * sin(seconds / CURSOR_BLINK_SECONDS * 2 * PI).toFloat())
            drawLine(
                color = upColor.copy(alpha = blink),
                start = Offset(w - 1.dp.toPx(), midY - h * 0.3f),
                end = Offset(w - 1.dp.toPx(), midY + h * 0.3f),
                strokeWidth = 1.5.dp.toPx(),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("-${FLOW_WINDOW_SECONDS}s", style = small, color = upColor.copy(alpha = LABEL_ALPHA))
            Text(stringResource(R.string.ns_flow_sync_now), style = small, color = upColor.copy(alpha = LABEL_ALPHA))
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
    private var lastColumnMs: Double? = null
    private var lastActiveMs: Double? = null
    private var heldNetwork = 0.0

    /** Counts columns added; unchanged after an idle sample, so the view knows to hold still. */
    var advances = 0L
        private set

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
        lastColumnMs = null
        lastActiveMs = null
        heldNetwork = 0.0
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

    /** Raw rates (bytes, outputs and hashes per second) averaged over the last [FLOW_PEAK_HOLD] seconds. */
    fun recentRates(): Sample {
        val recent = history.takeLast(FLOW_PEAK_HOLD)
        return Sample(
            network = recent.sumOf { it.network } / recent.size,
            decrypt = recent.sumOf { it.decrypt } / recent.size,
            tree = recent.sumOf { it.tree } / recent.size,
            omr = recent.sumOf { it.omr } / recent.size,
        )
    }

    /**
     * One `(network, work)` pair per second of history, oldest first, each
     * scaled 0..1 against its own peak over the window. Work is decryption,
     * Merkle hashing and UnifOMR combined.
     */
    fun columns(): List<Pair<Float, Float>> {
        val work = history.map { it.decrypt + it.tree + it.omr }
        val netPeak = max(history.maxOf { it.network }, NORMALIZE_EPSILON)
        val workPeak = max(work.maxOrNull() ?: 0.0, NORMALIZE_EPSILON)
        return history.mapIndexed { i, sample ->
            Pair(
                min(1.0, sample.network / netPeak).toFloat(),
                min(1.0, work[i] / workPeak).toFloat(),
            )
        }
    }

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
        if (previousHeight == null || previousMs == null) {
            lastHeight = scannedHeight
            lastMs = nowMs
            return if (startupFlight) nextFlight() else snapshot()
        }
        val blocks = max(0L, scannedHeight - previousHeight)
        if (blocks > 0) sawProgress = true
        if (startupFlight && !sawProgress) {
            lastHeight = scannedHeight
            lastMs = nowMs
            return nextFlight()
        }
        // Height moved: measure the rate over the time since the last move.
        // Within FLOW_ACTIVE_HOLD_MS of that, keep flowing at the measured rate (sample and hold,
        // as the sync reports in bursts); after it, drain any work backlog, then pause.
        val lastActive = lastActiveMs
        val holding = lastActive != null && nowMs - lastActive <= FLOW_ACTIVE_HOLD_MS
        val draining = pendingHashes >= 1.0 || pendingDecrypts >= 1.0
        if (blocks == 0L && !holding && !draining) return snapshot()
        if (blocks > 0) {
            val sinceMove = max(MIN_DELTA_SECONDS, (nowMs - previousMs) / MS_PER_SECOND)
            heldNetwork = blocks * ESTIMATED_COMPACT_BLOCK_BYTES / sinceMove
            lastHeight = scannedHeight
            lastMs = nowMs
            lastActiveMs = nowMs
            pendingHashes += blocks * PEDERSEN_HASHES_PER_BLOCK
            pendingDecrypts += blocks * OUTPUTS_PER_BLOCK
        }
        val network = if (blocks > 0 || holding) heldNetwork else 0.0
        val dt = max(MIN_DELTA_SECONDS, (nowMs - (lastColumnMs ?: previousMs)) / MS_PER_SECOND)
        lastColumnMs = nowMs

        val hashes = pendingHashes * min(MAX_HASH_DRAIN, dt / HASH_DRAIN_WINDOW_SECONDS)
        val decrypts = pendingDecrypts * min(MAX_DECRYPT_DRAIN, dt / DECRYPT_DRAIN_WINDOW_SECONDS)
        pendingHashes -= hashes
        pendingDecrypts -= decrypts
        val weight = omrWeight(unifomr, statusMessage)
        history.removeFirst()
        history.addLast(
            Sample(
                network = network,
                // UnifOMR only trial-decrypts the heights its clues match.
                decrypt = decrypts / dt * (1 - weight * OMR_DECRYPT_SHARE),
                tree = hashes / dt,
                omr = hashes / dt * weight,
            ),
        )
        advances += 1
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

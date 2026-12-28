package com.nighthawkapps.lib.android.sdk.mesh

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min

private const val FRAME_LEN_BYTES: Int = 4
private const val ASSEMBLER_INITIAL_BYTES: Int = 256

/** ATT write payload = MTU − opcode − handle. Cap matches Rust `FRAGMENT_CHUNK`. */
object MeshAttPolicy {
    const val ATT_OVERHEAD: Int = 3
    const val DEFAULT_ATT_MTU: Int = 23

    /** Smallest ATT payload Android will write (default MTU minus opcode and handle). */
    const val MIN_ATT_PAYLOAD: Int = 20

    fun writePayloadCap(mtu: Int): Int {
        val raw = max(MIN_ATT_PAYLOAD, mtu - ATT_OVERHEAD)
        return min(MeshGattConstants.DEFAULT_FRAGMENT_BYTES, raw)
    }
}

/**
 * Length-prefixed ATT stream. Each logical mesh frame is `u32 BE len || bytes`,
 * then sliced to the current ATT payload cap.
 * The largest frame is 65_826 bytes: `EVENT_INNER_MAX + NOISE_ENC_OVERHEAD` in `mesh/types.rs` and the header.
 */
class AttFrameAssembler(
    private val maxFrame: Int = MAX_WIRE_FRAME_BYTES,
) {
    private var buf = ByteArray(ASSEMBLER_INITIAL_BYTES)
    private var head = 0
    private var tail = 0

    private val available: Int get() = tail - head

    fun reset() {
        head = 0
        tail = 0
    }

    fun ingest(chunk: ByteArray): List<ByteArray> {
        if (chunk.isEmpty()) return emptyList()
        val cap = FRAME_LEN_BYTES + maxFrame
        if (chunk.size > cap || available + chunk.size > cap) {
            reset()
            return emptyList()
        }
        ensureCapacity(chunk.size)
        System.arraycopy(chunk, 0, buf, tail, chunk.size)
        tail += chunk.size
        return drainFrames()
    }

    private fun ensureCapacity(extra: Int) {
        if (tail + extra <= buf.size) return
        val avail = available
        if (avail + extra <= buf.size && head > 0) {
            System.arraycopy(buf, head, buf, 0, avail)
            head = 0
            tail = avail
            return
        }
        val cap = FRAME_LEN_BYTES + maxFrame
        val needed = avail + extra
        var nextSize = buf.size
        while (nextSize < needed) nextSize = (nextSize * 2).coerceAtMost(cap)
        val grown = ByteArray(nextSize)
        if (avail > 0) System.arraycopy(buf, head, grown, 0, avail)
        buf = grown
        head = 0
        tail = avail
    }

    private fun drainFrames(): List<ByteArray> {
        val out = ArrayList<ByteArray>()
        var take = nextFrame()
        while (take is FrameTake.Ready) {
            out.add(take.bytes)
            take = nextFrame()
        }
        if (take is FrameTake.Invalid) reset()
        return out
    }

    private fun nextFrame(): FrameTake {
        val len = pendingLen() ?: return FrameTake.NeedMore
        return frameForLen(len)
    }

    private fun pendingLen(): Int? {
        if (available < FRAME_LEN_BYTES) return null
        return readLen()
    }

    private fun frameForLen(len: Int): FrameTake {
        if (len < 0 || len > maxFrame) return FrameTake.Invalid
        return readyOrNeedMore(len)
    }

    private fun readyOrNeedMore(len: Int): FrameTake {
        if (available < FRAME_LEN_BYTES + len) return FrameTake.NeedMore
        return FrameTake.Ready(copyFrame(len))
    }

    private fun readLen(): Int =
        ByteBuffer
            .wrap(buf, head, FRAME_LEN_BYTES)
            .order(ByteOrder.BIG_ENDIAN)
            .int

    private fun copyFrame(len: Int): ByteArray {
        val frame = buf.copyOfRange(head + FRAME_LEN_BYTES, head + FRAME_LEN_BYTES + len)
        head += FRAME_LEN_BYTES + len
        if (head == tail) {
            head = 0
            tail = 0
        }
        return frame
    }

    private sealed class FrameTake {
        data object NeedMore : FrameTake()

        data object Invalid : FrameTake()

        class Ready(
            val bytes: ByteArray,
        ) : FrameTake()
    }

    companion object {
        const val MAX_WIRE_FRAME_BYTES: Int = 65_826
    }
}

object AttFrameSplitter {
    fun split(
        frame: ByteArray,
        attPayload: Int,
    ): List<ByteArray> {
        val cap = max(1, attPayload)
        val header =
            ByteBuffer
                .allocate(FRAME_LEN_BYTES)
                .order(ByteOrder.BIG_ENDIAN)
                .putInt(frame.size)
                .array()
        val stream = header + frame
        return stream.toList().chunked(cap).map { it.toByteArray() }
    }
}

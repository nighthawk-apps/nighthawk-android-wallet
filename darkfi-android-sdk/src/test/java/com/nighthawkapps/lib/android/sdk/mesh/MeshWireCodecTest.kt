package com.nighthawkapps.lib.android.sdk.mesh

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MeshWireCodecTest {
    @Test
    fun newestRadioReplacesARotatedAddress() {
        assertNull(MeshRedundantLink.radioToRetire(null, "AA:BB", sameDirection = true))
        assertNull(MeshRedundantLink.radioToRetire("AA:BB", "AA:BB", sameDirection = true))
        assertEquals("AA:BB", MeshRedundantLink.radioToRetire("AA:BB", "CC:DD", sameDirection = true))
    }

    /** Both phones dial each other. If either retired the other direction, both links could go. */
    @Test
    fun aLinkInTheOtherDirectionIsKept() {
        assertNull(MeshRedundantLink.radioToRetire("AA:BB", "CC:DD", sameDirection = false))
    }

    @Test
    fun goldenAnnounceMatchesRust() {
        val frame =
            byteArrayOf(
                0x4E,
                0x48,
                0x01,
                0xA1.toByte(),
                0x07,
                0x00,
                0x00,
                0x00,
                0x00,
                0x00,
                0x00,
                0x00,
                0x00,
                0x00,
                0x11,
                0x11,
                0x11,
                0x11,
                0x11,
                0x11,
                0x11,
                0x11,
                0x00,
                0x00,
                0x00,
                0x01,
                0x00,
            )
        val pkt = MeshWireCodec.decode(frame)
        assertNotNull(pkt)
        assertEquals(MeshWireCodec.NH_ANNOUNCE, pkt.type)
        assertEquals(7, pkt.ttl)
        assertEquals(0L, pkt.timestampMs)
        assertTrue(pkt.sender.all { it == 0x11.toByte() })
        assertEquals(1, pkt.payload.size)
        assertEquals(0.toByte(), pkt.payload[0])
        val round = MeshWireCodec.encode(pkt)
        assertNotNull(round)
        assertTrue(round.contentEquals(frame))
    }

    @Test
    fun rejectBitchatMagicAndOpcode() {
        val frame =
            MeshWireCodec.encode(
                MeshWirePacket(
                    type = MeshWireCodec.NH_PING,
                    ttl = 7,
                    flags = 0,
                    timestampMs = 1L,
                    sender = ByteArray(8),
                    recipient = null,
                    payload = byteArrayOf(1),
                ),
            )
        assertNotNull(frame)
        frame[0] = 0x00
        assertNull(MeshWireCodec.decode(frame))
        frame[0] = MeshWireCodec.MAGIC0
        frame[3] = 0x01
        assertNull(MeshWireCodec.decode(frame))
    }

    @Test
    fun rejectOversizedPayload() {
        val huge = ByteArray(MeshWireCodec.MAX_PAYLOAD + 1)
        assertNull(
            MeshWireCodec.encode(
                MeshWirePacket(
                    type = MeshWireCodec.NH_DAG_EVENT,
                    ttl = 7,
                    flags = 0,
                    timestampMs = 0,
                    sender = ByteArray(8),
                    recipient = null,
                    payload = huge,
                ),
            ),
        )
    }

    @Test
    fun fragmentStreamIdIsReadOnlyFromAFullFragmentHeader() {
        fun frame(
            type: Int,
            payload: ByteArray,
        ) = MeshWirePacket(
            type = type,
            ttl = 7,
            flags = 0,
            timestampMs = 1L,
            sender = ByteArray(8),
            recipient = null,
            payload = payload,
        )
        val stream = ByteArray(8) { (it + 1).toByte() }
        // stream id (8) + index (2) + total (2) + flags (1), then the chunk (mesh/fragment.rs).
        val header = stream + byteArrayOf(0, 0, 0, 2, 0)
        val id = MeshWireCodec.fragmentStreamId(frame(MeshWireCodec.NH_FRAGMENT, header + byteArrayOf(9)))
        assertNotNull(id)
        assertTrue(id.contentEquals(stream))
        assertNull(MeshWireCodec.fragmentStreamId(frame(MeshWireCodec.NH_FRAGMENT, header.copyOf(12))))
        assertNull(MeshWireCodec.fragmentStreamId(frame(MeshWireCodec.NH_PING, header)))
    }
}

class MeshLwdAllowlistTest {
    @Test
    fun rejectsAllV4OmrPirAndDirectoryMethods() {
        val forbidden =
            listOf(
                "GetOmrRangeCounts",
                "RegisterOmrSession",
                "GetOmrDigest",
                "FetchCompactPir",
                "RegisterCluePublicKey",
                "GetClueDirectoryInfo",
                "GetClueDirectorySnapshot",
                "GetBlockRange",
                "GetNoteCommitments",
                "GetNullifiers",
                "GetCompactBlocks",
            )
        forbidden.forEach { method ->
            assertFalse(MeshLwdAllowlist.isAllowed("$method\n".toByteArray()), "$method must be forbidden")
        }
        assertTrue(MeshLwdAllowlist.isAllowed("GetLightInfo\n".toByteArray()))
        assertTrue(MeshLwdAllowlist.isAllowed("GetOmrCapabilities\n".toByteArray()))
        assertTrue(MeshLwdAllowlist.isAllowed("SendTransaction\n".toByteArray()))
    }

    @Test
    fun rejectsOversizeCtrl() {
        val body = ByteArray(MeshLwdAllowlist.MAX_CTRL_BYTES + 8) { 'A'.code.toByte() }
        assertFalse(MeshLwdAllowlist.isAllowed(body))
    }
}

class AttFrameCodecTest {
    @Test
    fun splitAndReassemble() {
        val frame = ByteArray(800) { it.toByte() }
        val chunks = AttFrameSplitter.split(frame, 20)
        assertTrue(chunks.size > 1)
        val asm = AttFrameAssembler()
        val out = ArrayList<ByteArray>()
        for (c in chunks) out.addAll(asm.ingest(c))
        assertEquals(1, out.size)
        assertTrue(out[0].contentEquals(frame))
    }

    @Test
    fun attCapNeverExceedsFragmentChunk() {
        assertEquals(20, MeshAttPolicy.writePayloadCap(23))
        assertEquals(MeshGattConstants.DEFAULT_FRAGMENT_BYTES, MeshAttPolicy.writePayloadCap(517))
        assertEquals(MeshGattConstants.DEFAULT_FRAGMENT_BYTES, MeshAttPolicy.writePayloadCap(2000))
    }

    @Test
    fun oversizedLengthPrefixIsDropped() {
        val bad = byteArrayOf(0x7F, 0x00, 0x00, 0x00, 1)
        assertTrue(AttFrameAssembler().ingest(bad).isEmpty())
    }

    @Test
    fun theLargestFrameOfTheEngineFits() {
        val maxFrame = ByteArray(AttFrameAssembler.MAX_WIRE_FRAME_BYTES) { 0x5A }
        val asm = AttFrameAssembler()
        val out = ArrayList<ByteArray>()
        for (c in AttFrameSplitter.split(maxFrame, MeshGattConstants.DEFAULT_FRAGMENT_BYTES)) {
            out.addAll(asm.ingest(c))
        }
        assertEquals(1, out.size)
        assertEquals(65_826, out[0].size)
    }
}

class MeshPeerTableTest {
    @Test
    fun evictsOldestAtBudget() {
        val t = MeshPeerTable(maxPeers = 2)
        assertNull(t.admit("a", 1))
        assertNull(t.admit("b", 2))
        assertEquals("a", t.admit("c", 3))
        assertFalse(t.contains("a"))
        assertTrue(t.contains("b"))
        assertTrue(t.contains("c"))
    }

    @Test
    fun rssiFloorReservedFringeSlotsAndPendingPreemption() {
        // With free slots a weak or unknown signal still gets in: a weak link beats none.
        val roomy = MeshPeerTable(maxPeers = 2)
        assertEquals(
            MeshPeerTable.AdmitResult.Admitted(null),
            roomy.admitWithRssi("far", MeshPeerTable.RSSI_FLOOR_DBM - 5, 0, canConnectImmediately = true),
        )
        assertEquals(
            MeshPeerTable.AdmitResult.Admitted(null),
            roomy.admitWithRssi("unknown", MeshPeerTable.RSSI_INVALID, 0, canConnectImmediately = true),
        )

        val t = MeshPeerTable(maxPeers = 4)
        // Fill with 2 strong primary peers and 2 protected fringe peers.
        assertEquals(
            MeshPeerTable.AdmitResult.Admitted(null),
            t.admitWithRssi("p1", -60, 0, true, pending = false),
        )
        assertEquals(
            MeshPeerTable.AdmitResult.Admitted(null),
            t.admitWithRssi("p2", -65, 0, true, pending = false),
        )
        assertEquals(
            MeshPeerTable.AdmitResult.Admitted(null),
            t.admitWithRssi("f1", -88, 0, true, pending = false),
        )
        assertEquals(
            MeshPeerTable.AdmitResult.Admitted(null),
            t.admitWithRssi("f2", -90, 0, true, pending = false),
        )
        // A stronger primary peer must evict a weaker primary peer, protecting fringe slots.
        assertEquals(
            MeshPeerTable.AdmitResult.Admitted("p2"),
            t.admitWithRssi("p3", -50, 1_000, true, pending = true),
        )
        assertTrue(t.contains("f1"))
        assertTrue(t.contains("f2"))
        // Full table: below the floor is refused outright.
        assertEquals(
            MeshPeerTable.AdmitResult.Rejected,
            t.admitWithRssi("too-weak", MeshPeerTable.RSSI_FLOOR_DBM - 1, 1_500, canConnectImmediately = true),
        )
    }

    @Test
    fun pendingConnectIsPreemptedOnlyByANewcomerThatCanConnectNow() {
        // One strong connected peer and one weaker pending connect: only the pending slot
        // is in reach of a -60 dBm newcomer.
        val t = MeshPeerTable(maxPeers = 2)
        t.admitWithRssi("c1", -50, 0, canConnectImmediately = true, pending = false)
        t.admitWithRssi("pend", -70, 0, canConnectImmediately = true, pending = true)
        assertEquals(
            MeshPeerTable.AdmitResult.Rejected,
            t.admitWithRssi("n1", -60, 1_000, canConnectImmediately = false),
        )
        assertEquals(
            MeshPeerTable.AdmitResult.Admitted("pend"),
            t.admitWithRssi("n1", -60, 1_000, canConnectImmediately = true),
        )
        // A pending connect that timed out gives way even to a weaker newcomer.
        val stalled = MeshPeerTable(maxPeers = 1)
        stalled.admitWithRssi("slow", -50, 0, canConnectImmediately = true, pending = true)
        assertEquals(
            MeshPeerTable.AdmitResult.Admitted("slow"),
            stalled.admitWithRssi(
                "late",
                -75,
                MeshPeerTable.PENDING_CONNECT_TIMEOUT_MS,
                canConnectImmediately = true,
            ),
        )
        // Once connected, it is no longer preempted as a stalled connect.
        stalled.markConnected("late")
        assertEquals(
            MeshPeerTable.AdmitResult.Rejected,
            stalled.admitWithRssi("next", -75, 2 * MeshPeerTable.PENDING_CONNECT_TIMEOUT_MS, true),
        )
    }

    @Test
    fun reportsSizeChangesWithoutPolling() {
        val t = MeshPeerTable(maxPeers = 2)
        val sizes = mutableListOf<Int>()
        t.onSizeChanged = { sizes += it }
        t.admit("a", 1)
        t.admit("a", 2)
        t.admit("b", 3)
        t.forget("missing")
        t.forget("a")
        t.clear()
        t.clear()
        assertEquals(listOf(1, 2, 1, 0), sizes)
    }
}

class MeshHexTest {
    @Test
    fun matchesFormatEncoding() {
        val id = byteArrayOf(0x00, 0x0F, 0x10, 0x7F, 0x80.toByte(), 0xAB.toByte(), 0xFE.toByte(), 0xFF.toByte())
        assertEquals(id.joinToString("") { "%02x".format(it.toInt() and 0xFF) }, meshHex(id))
        assertEquals("", meshHex(ByteArray(0)))
    }
}

class MeshEnvironmentTest {
    @Test
    fun chargingRequiresPluggedExtra() {
        assertFalse(MeshEnvironment.isCharging(null))
    }
}

class MeshDagBridgeTest {
    @Test
    fun ignoresPlaintextDagEvent() {
        val bridge = MeshDagBridge()
        val pkt =
            MeshWirePacket(
                type = MeshWireCodec.NH_DAG_EVENT,
                ttl = 7,
                flags = 0,
                timestampMs = 0,
                sender = ByteArray(8) { 2 },
                recipient = null,
                payload = ByteArray(64) { 3 },
            )
        assertEquals(MeshDagAdmit.Ignored, bridge.consider(pkt))
        assertEquals(0, bridge.admittedCount)
    }

    @Test
    fun rejectsBlobOverReassemblyCap() {
        val bridge = MeshDagBridge()
        val pkt =
            MeshWirePacket(
                type = MeshWireCodec.NH_NOISE_ENC,
                ttl = 0,
                flags = 0,
                timestampMs = 0,
                sender = ByteArray(8) { 2 },
                recipient = ByteArray(8) { 3 },
                payload = ByteArray(MeshDagBridge.MAX_MESH_EVENT_BLOB + 1) { 1 },
            )
        assertEquals(MeshDagAdmit.RejectedOversized, bridge.consider(pkt))
        assertEquals(0, bridge.admittedCount)
    }
}

class MeshInboxDropsForbiddenLwd {
    @Test
    fun unifomrNeverQueued() {
        val inbox = MeshFrameInbox()
        val pkt =
            MeshWirePacket(
                type = MeshWireCodec.NH_LWD_CTRL,
                ttl = 0,
                flags = 0,
                timestampMs = 0,
                sender = ByteArray(8) { 1 },
                recipient = null,
                payload = "GetOmrDigest\n".toByteArray(),
            )
        val frame = MeshWireCodec.encode(pkt)
        assertNotNull(frame)
        inbox.onLinkFrame(frame)
        assertEquals(0, inbox.size)
    }

    @Test
    fun rejectDoesNotIngest() {
        val inbox = MeshFrameInbox()
        val pkt =
            MeshWirePacket(
                type = MeshWireCodec.NH_LWD_CTRL,
                ttl = 0,
                flags = 0,
                timestampMs = 0,
                sender = ByteArray(8) { 1 },
                recipient = null,
                payload = "FetchCompactPir\n".toByteArray(),
            )
        val frame = MeshWireCodec.encode(pkt)
        assertNotNull(frame)
        assertFalse(inbox.shouldIngest(frame!!))
    }

    @Test
    fun plaintextDagIsNotIngested() {
        val inbox = MeshFrameInbox()
        val pkt =
            MeshWirePacket(
                type = MeshWireCodec.NH_DAG_EVENT,
                ttl = 7,
                flags = 0,
                timestampMs = 0,
                sender = ByteArray(8) { 1 },
                recipient = null,
                payload = "channel\nnick\nbody".toByteArray(),
            )
        val frame = MeshWireCodec.encode(pkt)
        assertNotNull(frame)
        assertFalse(inbox.shouldIngest(frame!!))
    }
}

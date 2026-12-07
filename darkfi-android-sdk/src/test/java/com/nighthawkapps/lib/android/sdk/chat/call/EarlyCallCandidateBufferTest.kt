package com.nighthawkapps.lib.android.sdk.chat.call

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EarlyCallCandidateBufferTest {
    @Test
    fun takeReturnsOnlyMatchingPeerAndCallInOrder() {
        val buf = EarlyCallCandidateBuffer()
        buf.hold("alice", "aaaaaaaaaaaaaaaa", "NHCALL1:C|1", nowMs = 0)
        buf.hold("bob", "aaaaaaaaaaaaaaaa", "NHCALL1:C|2", nowMs = 1)
        buf.hold("alice", "bbbbbbbbbbbbbbbb", "NHCALL1:C|3", nowMs = 2)
        buf.hold("alice", "aaaaaaaaaaaaaaaa", "NHCALL1:C|4", nowMs = 3)

        assertEquals(listOf("NHCALL1:C|1", "NHCALL1:C|4"), buf.take("alice", "aaaaaaaaaaaaaaaa", nowMs = 10))
        assertTrue(buf.take("alice", "aaaaaaaaaaaaaaaa", nowMs = 10).isEmpty())
        assertEquals(2, buf.size())
    }

    @Test
    fun staleEntriesAreDropped() {
        val buf = EarlyCallCandidateBuffer(maxAgeMs = 1_000)
        buf.hold("alice", "aaaaaaaaaaaaaaaa", "NHCALL1:C|1", nowMs = 0)
        assertTrue(buf.take("alice", "aaaaaaaaaaaaaaaa", nowMs = 5_000).isEmpty())
    }

    @Test
    fun duplicatesAndOverflowAreBounded() {
        val buf = EarlyCallCandidateBuffer(maxEntries = 2)
        buf.hold("alice", "aaaaaaaaaaaaaaaa", "NHCALL1:C|1", nowMs = 0)
        buf.hold("alice", "aaaaaaaaaaaaaaaa", "NHCALL1:C|1", nowMs = 1)
        buf.hold("alice", "aaaaaaaaaaaaaaaa", "NHCALL1:C|2", nowMs = 2)
        buf.hold("alice", "aaaaaaaaaaaaaaaa", "NHCALL1:C|3", nowMs = 3)
        assertEquals(listOf("NHCALL1:C|2", "NHCALL1:C|3"), buf.take("alice", "aaaaaaaaaaaaaaaa", nowMs = 4))
    }
}

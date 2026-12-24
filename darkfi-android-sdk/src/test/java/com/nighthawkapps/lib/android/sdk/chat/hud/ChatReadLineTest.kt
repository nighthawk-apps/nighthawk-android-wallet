package com.nighthawkapps.lib.android.sdk.chat.hud

import com.nighthawkapps.lib.android.sdk.chat.ChatChannelMessage
import com.nighthawkapps.lib.android.sdk.chat.hud.ChatReadLine.Scroll
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChatReadLineTest {
    private fun msg(
        id: String,
        at: Long,
        own: Boolean = false,
    ) = ChatChannelMessage(eventId = id, channel = "#dev", nick = "x", text = id, timestampMs = at, isOutgoing = own)

    private val thread = listOf(msg("a", 10), msg("b", 20), msg("mine", 30, own = true), msg("c", 40), msg("d", 50))

    @Test
    fun theLineIsAtTheFirstMissedMessageOfSomeoneElse() {
        assertEquals("c", ChatReadLine.firstMissed(thread, ChatReadMark("b", 20), openedAtMs = 100))
        assertNull(ChatReadLine.firstMissed(thread, ChatReadMark("d", 50), openedAtMs = 100))
    }

    @Test
    fun aThreadThatWasNeverReadHasNoLine() {
        assertNull(ChatReadLine.firstMissed(thread, null, openedAtMs = 100))
    }

    /** Trimmed away, or our own line replaced by its echo. */
    @Test
    fun withoutTheMarkedMessageItsTimeDecides() {
        assertEquals("c", ChatReadLine.firstMissed(thread, ChatReadMark("local-1", 25), openedAtMs = 100))
    }

    @Test
    fun messagesOfThisVisitGetNoLine() {
        val mark = ChatReadMark("d", 50)
        assertNull(ChatReadLine.firstMissed(thread + msg("live", 100), mark, openedAtMs = 100))
        // Sent while away, but received after opening.
        assertEquals("late", ChatReadLine.firstMissed(thread + msg("late", 60), mark, openedAtMs = 100))
    }

    @Test
    fun theMarkOnlyMovesForward() {
        val mark = ChatReadMark("c", 40)
        assertEquals(ChatReadMark("d", 50), ChatReadLine.advance(thread, mark, "d", nowMs = 100))
        assertEquals(mark, ChatReadLine.advance(thread, mark, "a", nowMs = 100))
        assertEquals(mark, ChatReadLine.advance(thread, mark, "unknown", nowMs = 100))
        assertEquals(ChatReadMark("a", 10), ChatReadLine.advance(thread, null, "a", nowMs = 100))
        val gone = ChatReadMark("local-1", 45)
        assertEquals(gone, ChatReadLine.advance(thread, gone, "c", nowMs = 100))
        assertEquals(ChatReadMark("d", 50), ChatReadLine.advance(thread, gone, "d", nowMs = 100))
        // A sender's fast clock must not hide what comes next.
        assertEquals(ChatReadMark("d", 45), ChatReadLine.advance(thread, mark, "d", nowMs = 45))
    }

    @Test
    fun catchingUpStaysAtTheLineAndLiveMessagesFollowTheBottom() {
        fun scroll(
            line: Boolean,
            settled: Boolean = false,
            bottom: Boolean = true,
            live: Boolean = false,
            own: Boolean = false,
        ) = ChatReadLine.scrollFor(line, settled, bottom, live, own)

        assertEquals(Scroll.ToLine, scroll(line = true))
        assertEquals(Scroll.None, scroll(line = true, settled = true))
        assertEquals(Scroll.ToBottom, scroll(line = true, live = true))
        assertEquals(Scroll.ToBottom, scroll(line = false))
        assertEquals(Scroll.None, scroll(line = false, bottom = false, live = true))
        assertEquals(Scroll.ToBottom, scroll(line = true, settled = true, bottom = false, own = true))
    }

    /** The date stays with its messages, below the line. */
    @Test
    fun theLineComesBeforeTheDateOfTheFirstMissedMessage() {
        val nextDay = msg("next", 86_400_000L)
        val items = ChatTimeline.group(listOf(msg("a", 10), nextDay), ZoneOffset.UTC, firstMissedId = "next")
        assertEquals(ChatTimelineItem.NewMessages, items[2])
        assertEquals(1L, (items[3] as ChatTimelineItem.DateSeparator).epochDay)
        assertEquals(ChatTimelineItem.Message(nextDay), items[4])
    }
}

package com.nighthawkapps.lib.android.sdk.chat.hud

import com.nighthawkapps.lib.android.sdk.chat.ChatChannelMessage
import kotlinx.serialization.Serializable

/** The newest message of a thread that has been on screen. */
@Serializable
data class ChatReadMark(
    val eventId: String,
    val timestampMs: Long,
)

/** Where a chat thread shows the "New messages" line, and where it opens. */
object ChatReadLine {
    enum class Scroll { None, ToLine, ToBottom }

    /**
     * The first message that came in while the user was away: after [mark], and sent before this
     * visit began at [openedAtMs]. Null without a mark, or when nothing was missed.
     */
    fun firstMissed(
        messages: List<ChatChannelMessage>,
        mark: ChatReadMark?,
        openedAtMs: Long,
    ): String? {
        if (mark == null) return null
        val at = messages.indexOfLast { it.eventId == mark.eventId }
        // The marked message can be gone: trimmed, or our own line replaced by its echo.
        val after =
            if (at >= 0) messages.drop(at + 1) else messages.filter { it.timestampMs > mark.timestampMs }
        return after.firstOrNull { !it.isOutgoing && it.timestampMs < openedAtMs }?.eventId
    }

    /** [mark] moved to the message [seenId]. It never moves back. */
    fun advance(
        messages: List<ChatChannelMessage>,
        mark: ChatReadMark?,
        seenId: String,
        nowMs: Long,
    ): ChatReadMark? {
        val seenAt = messages.indexOfLast { it.eventId == seenId }
        if (seenAt < 0) return mark
        // A sender's clock can be ahead of ours.
        val seen = ChatReadMark(seenId, minOf(messages[seenAt].timestampMs, nowMs))
        if (mark == null) return seen
        val markAt = messages.indexOfLast { it.eventId == mark.eventId }
        val isNewer = if (markAt >= 0) seenAt > markAt else seen.timestampMs > mark.timestampMs
        return if (isNewer) seen else mark
    }

    /**
     * Messages that arrive while the thread catches up keep the view at the line. Following them
     * to the bottom would scroll past everything the user missed.
     *
     * @param settled the user has scrolled, or a live message has taken the view to the bottom.
     */
    fun scrollFor(
        hasLine: Boolean,
        settled: Boolean,
        nearBottom: Boolean,
        lastIsLive: Boolean,
        lastIsOwnNew: Boolean,
    ): Scroll =
        when {
            lastIsOwnNew -> Scroll.ToBottom
            lastIsLive && nearBottom -> Scroll.ToBottom
            hasLine && !settled -> Scroll.ToLine
            !hasLine && nearBottom -> Scroll.ToBottom
            else -> Scroll.None
        }
}

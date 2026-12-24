package com.nighthawkapps.lib.android.ui.screen.chat

import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.nighthawkapps.lib.android.sdk.chat.hud.ChatReadLine
import com.nighthawkapps.lib.android.sdk.chat.hud.ChatReadMark
import com.nighthawkapps.lib.android.sdk.chat.hud.ChatTimelineItem
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

/**
 * One stay in a thread: from opening it, or coming back to the app with it open, until leaving.
 * [mark] is how far the thread was read when the stay began, so the line does not move during it.
 */
internal class ChatVisit(
    val mark: ChatReadMark?,
    val openedAtMs: Long,
    val isReturn: Boolean,
) {
    /** The view is where the visit starts. Only what is on screen from then on counts as read. */
    var isPlaced by mutableStateOf(false)
    var isSettled = false
}

/**
 * Starts a visit whenever [threadKey] comes on screen. [onRead] gets the newest message on screen
 * while it is there, and [onLeave] is called when it goes.
 */
@Composable
internal fun rememberChatVisit(
    threadKey: String,
    listState: LazyListState,
    readMarks: StateFlow<Map<String, ChatReadMark>?>,
    onRead: (eventId: String) -> Unit,
    onLeave: () -> Unit,
): ChatVisit? {
    var visit by remember(threadKey) { mutableStateOf<ChatVisit?>(null) }
    val currentOnRead by rememberUpdatedState(onRead)
    val currentOnLeave by rememberUpdatedState(onLeave)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(threadKey, listState, lifecycle) {
        if (threadKey.isBlank()) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val openedAtMs = System.currentTimeMillis()
            val marks = readMarks.filterNotNull().first()
            val current = ChatVisit(marks[threadKey], openedAtMs, isReturn = visit?.isPlaced == true)
            visit = current
            try {
                snapshotFlow { if (current.isPlaced) listState.lastMessageOnScreen() else null }
                    .filterNotNull()
                    .distinctUntilChanged()
                    .collect { currentOnRead(it) }
            } finally {
                currentOnLeave()
            }
        }
    }
    LaunchedEffect(visit, listState) {
        listState.interactionSource.interactions.collect {
            if (it is DragInteraction.Start) visit?.isSettled = true
        }
    }
    return visit
}

/** Opens the thread at the line, or at the newest message, and follows new messages from there. */
@Composable
internal fun ChatVisitScroll(
    visit: ChatVisit?,
    timeline: List<ChatTimelineItem>,
    listState: LazyListState,
) {
    val lineIndex = timeline.indexOf(ChatTimelineItem.NewMessages)
    LaunchedEffect(visit, timeline.size, lineIndex) {
        if (visit == null || timeline.isEmpty()) return@LaunchedEffect
        val last = (timeline.last() as? ChatTimelineItem.Message)?.message
        // A thread opens at the bottom. Coming back to the app leaves it as it was.
        val nearBottom = if (visit.isPlaced) listState.isNearBottom() else !visit.isReturn
        val scroll =
            ChatReadLine.scrollFor(
                hasLine = lineIndex >= 0,
                settled = visit.isSettled,
                nearBottom = nearBottom,
                lastIsLive = visit.isPlaced && last != null && last.timestampMs >= visit.openedAtMs,
                lastIsOwnNew =
                    visit.isPlaced &&
                        last != null &&
                        (last.eventId.startsWith("local-") || last.eventId.startsWith("queued-")),
            )
        when (scroll) {
            // One up from the line, so the last message that was read stays in view.
            ChatReadLine.Scroll.ToLine -> {
                listState.scrollToItem((lineIndex - 1).coerceAtLeast(0))
            }

            ChatReadLine.Scroll.ToBottom -> {
                if (visit.isPlaced) {
                    if (lineIndex >= 0) visit.isSettled = true
                    listState.animateScrollToItem(timeline.lastIndex)
                } else {
                    listState.scrollToItem(timeline.lastIndex)
                }
            }

            ChatReadLine.Scroll.None -> {
                Unit
            }
        }
        visit.isPlaced = true
    }
}

private fun LazyListState.isNearBottom(): Boolean =
    shouldAutoScrollOnNewMessage(
        lastVisibleIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0,
        totalItemsCount = layoutInfo.totalItemsCount,
    )

/** The newest message with its end on screen, or the only one there is room for. */
private fun LazyListState.lastMessageOnScreen(): String? {
    val messages = layoutInfo.visibleItemsInfo.filter { it.contentType == ChatTimelineItem.Message::class }
    val whole = messages.lastOrNull { it.offset + it.size <= layoutInfo.viewportEndOffset }
    return (whole ?: messages.singleOrNull())?.key as? String
}

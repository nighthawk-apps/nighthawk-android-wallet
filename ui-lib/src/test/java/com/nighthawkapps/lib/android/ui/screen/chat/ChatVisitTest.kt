package com.nighthawkapps.lib.android.ui.screen.chat

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nighthawkapps.lib.android.sdk.chat.ChatChannelMessage
import com.nighthawkapps.lib.android.sdk.chat.hud.ChatReadLine
import com.nighthawkapps.lib.android.sdk.chat.hud.ChatReadMark
import com.nighthawkapps.lib.android.sdk.chat.hud.ChatTimeline
import com.nighthawkapps.lib.android.sdk.chat.hud.ChatTimelineItem
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A list with room for ten rows, driven the way the chat screen drives its own. */
@RunWith(RobolectricTestRunner::class)
class ChatVisitTest {
    @get:Rule
    val compose = createComposeRule()

    private val owner =
        object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this)
        }
    private val readMarks = MutableStateFlow<Map<String, ChatReadMark>?>(null)
    private var messages by mutableStateOf(emptyList<ChatChannelMessage>())
    private val start = System.currentTimeMillis() - 1_000_000L

    private fun old(range: IntRange) = range.map { message("m$it", start + it) }

    private fun live(id: String) = message(id, System.currentTimeMillis() + 60_000L)

    private fun message(
        id: String,
        at: Long,
    ) = ChatChannelMessage(eventId = id, channel = THREAD, nick = "x", text = id, timestampMs = at)

    private fun mark() = readMarks.value?.get(THREAD)?.eventId

    private fun open(state: Lifecycle.State = Lifecycle.State.RESUMED) {
        compose.runOnUiThread { owner.lifecycle.currentState = state }
        compose.waitForIdle()
    }

    private fun show() {
        open()
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                val listState = rememberLazyListState()
                val visit =
                    rememberChatVisit(
                        threadKey = THREAD,
                        listState = listState,
                        readMarks = readMarks,
                        onRead = { id ->
                            val marks = readMarks.value.orEmpty()
                            val next = ChatReadLine.advance(messages, marks[THREAD], id, System.currentTimeMillis())
                            readMarks.value = marks + (THREAD to next!!)
                        },
                        onLeave = {},
                    )
                val timeline =
                    ChatTimeline.group(
                        messages = messages,
                        firstMissedId = visit?.let { ChatReadLine.firstMissed(messages, it.mark, it.openedAtMs) },
                    )
                ChatVisitScroll(visit, timeline, listState)
                LazyColumn(state = listState, modifier = Modifier.height(200.dp).testTag("list")) {
                    items(
                        items = timeline,
                        key = { (it as? ChatTimelineItem.Message)?.message?.eventId ?: it.toString() },
                        contentType = { it::class },
                    ) { item ->
                        val label = (item as? ChatTimelineItem.Message)?.message?.text ?: item::class.simpleName!!
                        Text(label, Modifier.height(20.dp).fillMaxWidth())
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun opensAtTheLineWithTheLastReadMessageAboveIt() {
        messages = old(1..60)
        readMarks.value = mapOf(THREAD to ChatReadMark("m30", start + 30))
        show()
        compose.onNodeWithText("m30").assertIsDisplayed()
        compose.onNodeWithText("NewMessages").assertIsDisplayed()
        compose.onNodeWithText("m31").assertIsDisplayed()
        // Rows: m30, the line, then m31 to m38.
        assertEquals("m38", mark())
    }

    @Test
    fun opensAtTheNewestMessageWhenNothingWasMissed() {
        messages = old(1..60)
        readMarks.value = mapOf(THREAD to ChatReadMark("m60", start + 60))
        show()
        compose.onNodeWithText("m60").assertIsDisplayed()
        compose.onNodeWithText("NewMessages").assertDoesNotExist()
    }

    /** History arrives in pieces after launch. Following it down would skip what was missed. */
    @Test
    fun catchingUpAfterOpeningStaysAtTheLine() {
        messages = old(1..30)
        readMarks.value = mapOf(THREAD to ChatReadMark("m30", start + 30))
        show()
        listOf(32, 45, 60).forEach {
            messages = old(1..it)
            compose.waitForIdle()
        }
        compose.onNodeWithText("m30").assertIsDisplayed()
        compose.onNodeWithText("NewMessages").assertIsDisplayed()
        assertEquals("m38", mark())
    }

    @Test
    fun aLiveMessageIsFollowedAtTheBottomOnly() {
        messages = old(1..60)
        readMarks.value = mapOf(THREAD to ChatReadMark("m60", start + 60))
        show()
        messages = messages + live("live1")
        compose.waitForIdle()
        compose.onNodeWithText("live1").assertIsDisplayed()
        compose.onNodeWithText("NewMessages").assertDoesNotExist()
        assertEquals("live1", mark())
    }

    @Test
    fun messagesOfTheBackgroundAreUnreadAndGetTheLineOnReturn() {
        messages = old(1..60)
        readMarks.value = mapOf(THREAD to ChatReadMark("m60", start + 60))
        show()
        open(Lifecycle.State.CREATED)
        messages = messages + old(61..90)
        compose.waitForIdle()
        assertEquals("m60", mark())

        open()
        compose.onNodeWithText("m60").assertIsDisplayed()
        compose.onNodeWithText("NewMessages").assertIsDisplayed()
        assertEquals("m68", mark())
    }

    @Test
    fun scrollingByHandReadsOnAndIsNotUndone() {
        messages = old(1..60)
        readMarks.value = mapOf(THREAD to ChatReadMark("m30", start + 30))
        show()
        compose.onNodeWithTag("list").performTouchInput { swipeUp() }
        compose.waitForIdle()
        val reached = mark()!!.removePrefix("m").toInt()
        assert(reached > 38) { "scrolled to $reached" }
        messages = messages + live("live1")
        compose.waitForIdle()
        compose.onNodeWithText("m$reached").assertIsDisplayed()
    }

    private companion object {
        const val THREAD = "#dev"
    }
}

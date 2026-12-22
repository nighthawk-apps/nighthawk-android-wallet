package com.nighthawkapps.lib.android.sdk.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DarkircPhaseLabelsTest {
    @Test
    fun starting_neverEmbedsRawPhaseToken() {
        assertEquals(ChatText.STATUS_STARTING, DarkircPhaseLabels.progressMessage("starting"))
    }

    @Test
    fun connected_clearsProgressCopy() {
        assertNull(DarkircPhaseLabels.progressMessage("connected"))
    }
}

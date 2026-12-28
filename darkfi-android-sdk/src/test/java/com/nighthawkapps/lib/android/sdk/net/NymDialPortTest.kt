package com.nighthawkapps.lib.android.sdk.net

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NymDialPortTest {
    /** Another app holds port 1080, so Rust listens elsewhere. Price quotes and calls go there. */
    @Test
    fun nymTrafficFollowsTheProxyToAnotherPort() {
        val moved = """{"kind":"nym","phase":"ready","mesh":false,"socksPort":51234}"""
        assertEquals(51_234, TransportNative.nymDialPort(1080, moved))
    }

    @Test
    fun otherRoutesAndNoAnswerLeaveTheConfiguredPort() {
        val tor = """{"kind":"tor","phase":"ready","mesh":false,"socksPort":9050}"""
        val direct = """{"kind":"direct","phase":"ready","mesh":false,"socksPort":null}"""
        for (snapshot in listOf(tor, direct, "", "not json", null)) {
            assertEquals(1080, TransportNative.nymDialPort(1080, snapshot))
        }
    }
}

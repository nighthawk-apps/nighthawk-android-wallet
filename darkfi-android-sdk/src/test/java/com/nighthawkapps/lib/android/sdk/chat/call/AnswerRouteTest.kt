package com.nighthawkapps.lib.android.sdk.chat.call

import org.junit.Assert.assertEquals
import org.junit.Test

class AnswerRouteTest {
    @Test
    fun lockedAppNeverAnswersInPlaceEvenWithPermissions() {
        // The old notification answered here, past the app PIN.
        assertEquals(
            AnswerRoute.OpenApp,
            answerRoute(permissionsOk = true, needsUnlock = true, hasLaunchIntent = true),
        )
    }

    @Test
    fun lockedAppWithoutLaunchIntentHasNoAnswerButton() {
        assertEquals(
            AnswerRoute.None,
            answerRoute(permissionsOk = true, needsUnlock = true, hasLaunchIntent = false),
        )
        assertEquals(
            AnswerRoute.None,
            answerRoute(permissionsOk = false, needsUnlock = true, hasLaunchIntent = false),
        )
    }

    @Test
    fun unlockedWithPermissionsAnswersInPlace() {
        assertEquals(
            AnswerRoute.Broadcast,
            answerRoute(permissionsOk = true, needsUnlock = false, hasLaunchIntent = true),
        )
    }

    @Test
    fun missingPermissionOpensTheAppToAsk() {
        assertEquals(
            AnswerRoute.OpenApp,
            answerRoute(permissionsOk = false, needsUnlock = false, hasLaunchIntent = true),
        )
    }

    @Test
    fun missingPermissionWithoutLaunchIntentKeepsTheReceiverPath() {
        // The receiver re-checks the microphone permission and returns without answering.
        assertEquals(
            AnswerRoute.Broadcast,
            answerRoute(permissionsOk = false, needsUnlock = false, hasLaunchIntent = false),
        )
    }
}

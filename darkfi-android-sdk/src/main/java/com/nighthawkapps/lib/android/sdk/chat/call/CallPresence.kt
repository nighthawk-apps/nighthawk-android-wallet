package com.nighthawkapps.lib.android.sdk.chat.call

import android.content.Context

/** Keeps a call visible and alive outside the chat screen. */
internal interface CallPresence {
    fun show(
        peerLabel: String,
        video: Boolean,
        ringing: Boolean,
        incoming: Boolean,
    )

    fun hide()
}

/** The call notification and its foreground service. */
internal class CallServicePresence(
    private val context: Context,
) : CallPresence {
    override fun show(
        peerLabel: String,
        video: Boolean,
        ringing: Boolean,
        incoming: Boolean,
    ) = NhCallForegroundService.start(context, video, ringing = ringing, incoming = incoming, peerLabel = peerLabel)

    override fun hide() = NhCallForegroundService.stop(context)
}

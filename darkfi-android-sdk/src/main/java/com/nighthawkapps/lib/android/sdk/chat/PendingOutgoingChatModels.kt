package com.nighthawkapps.lib.android.sdk.chat

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class PendingOutgoingChatRecord(
    @SerialName("id") val id: String = UUID.randomUUID().toString(),
    /** Normalized `#channel`. */
    @SerialName("ch") val channelNormalized: String,
    @SerialName("t") val textSanitized: String,
    @SerialName("q") val queuedAtEpochMs: Long,
    /**
     * queued | sending | awaiting_ack | failed. A DM to a Nighthawk contact stays
     * `awaiting_ack` until the contact acknowledges it; anything else is removed
     * once relayed.
     */
    @SerialName("state") val delivery: String = "queued",
    /** blackhawk delivery id, set once sent to a contact that acknowledges. */
    @SerialName("did") val deliveryId: String? = null,
    /** Resends so far. */
    @SerialName("n") val attempts: Int = 0,
    /** Earliest time for the next resend. */
    @SerialName("next") val nextAttemptAtMs: Long = 0,
)

@Serializable
data class PendingOutgoingChatFile(
    @SerialName("v") val version: Int = 1,
    @SerialName("items") val items: List<PendingOutgoingChatRecord> = emptyList(),
)

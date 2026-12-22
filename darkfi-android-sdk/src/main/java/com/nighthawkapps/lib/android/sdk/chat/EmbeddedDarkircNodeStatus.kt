package com.nighthawkapps.lib.android.sdk.chat

/** State of the DarkIRC node that Blackhawk runs inside the app process. */
enum class EmbeddedDarkircNodeStatus {
    /** DarkIRC is turned off, or chat has not started. */
    NotUsed,

    /** The node is starting or still looking for peers. */
    Starting,

    /** The node has peers and a synced event graph. */
    Running,

    /** The node failed to start or stopped with an error. */
    Failed,
}

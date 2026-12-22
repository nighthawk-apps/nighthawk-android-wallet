package com.nighthawkapps.lib.android.sdk.chat.call

/**
 * Reads the header of an `NHCALL2:` frame: what it is, which call it belongs to and whether it is
 * still fresh. That is all the app needs to route it. The call engine writes every frame and checks
 * the rest of the ones it receives.
 */
object NhCallSignal {
    private const val VERSION = "2"

    /** What the frames of this version start with. */
    internal const val PREFIX = "NHCALL$VERSION:"
    private val ANY_FRAME = Regex("""\s*NHCALL(\d+):(.*)""", RegexOption.DOT_MATCHES_ALL)

    private const val OFFER_TTL_S = 45L
    private const val ANSWER_TTL_S = 30L
    private const val CONTROL_TTL_S = 120L
    private const val CLOCK_SKEW_S = 10L

    // kind|callId|unixS, then the fields of the kind. Offer and answer start theirs with video.
    // The first three are the same in every version.
    private const val F_KIND = 0
    private const val F_CALL_ID = 1
    private const val F_UNIX_S = 2
    private const val F_VIDEO = 3

    private val CALL_ID = Regex("[0-9a-f]{16}")
    private val DIGITS = Regex("[0-9]+")

    enum class Kind(
        internal val letter: String,
        internal val fields: Int,
        internal val ttlS: Long,
    ) {
        Offer("O", fields = 8, ttlS = OFFER_TTL_S),
        Answer("A", fields = 8, ttlS = ANSWER_TTL_S),
        Ringing("R", fields = 3, ttlS = CONTROL_TTL_S),
        Hangup("H", fields = 3, ttlS = CONTROL_TTL_S),
        Reject("X", fields = 3, ttlS = CONTROL_TTL_S),
        Candidate("C", fields = 6, ttlS = CONTROL_TTL_S),
    }

    data class Frame(
        val kind: Kind,
        val callId: String,
        val unixS: Long,
        val video: Boolean = false,
    )

    /** The header of [raw], or null when it is malformed or expired. */
    fun decode(
        raw: String,
        nowUnixS: Long
    ): Frame? {
        val (version, parts) = split(raw) ?: return null
        return header(parts, nowUnixS)?.takeIf { version == VERSION && it.kind.takes(parts) }
    }

    /** The call id of a fresh offer that another version of the app made. We cannot answer it. */
    fun callIdOfForeignOffer(
        raw: String,
        nowUnixS: Long
    ): String? {
        val (version, parts) = split(raw) ?: return null
        return header(parts, nowUnixS)?.takeIf { version != VERSION && it.kind == Kind.Offer }?.callId
    }

    /** Whether [text] is a call frame of any version. Never show those: candidates hold IP addresses. */
    fun isCallFrame(text: String): Boolean = split(text) != null

    private fun Kind.takes(parts: List<String>): Boolean {
        val videoIsFlag = parts.getOrNull(F_VIDEO) in setOf("0", "1")
        return parts.size == fields && (videoIsFlag || (this != Kind.Offer && this != Kind.Answer))
    }

    private fun split(raw: String): Pair<String, List<String>>? =
        ANY_FRAME.matchEntire(raw)?.destructured?.let { (version, fields) -> version to fields.trim().split('|') }

    private fun header(
        parts: List<String>,
        nowUnixS: Long
    ): Frame? {
        val kind = Kind.entries.firstOrNull { it.letter == parts[F_KIND] }
        // Digits only, as in the engine: a negative time would overflow the check below.
        val unixS = parts.getOrNull(F_UNIX_S)?.takeIf(DIGITS::matches)?.toLongOrNull()
        if (kind == null || unixS == null || !CALL_ID.matches(parts[F_CALL_ID])) return null
        val fresh = unixS - nowUnixS <= CLOCK_SKEW_S && nowUnixS - unixS <= kind.ttlS
        return Frame(kind, parts[F_CALL_ID], unixS, video = parts.getOrNull(F_VIDEO) == "1").takeIf { fresh }
    }
}

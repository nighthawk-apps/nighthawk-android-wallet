package com.nighthawkapps.lib.android.sdk.chat.call

/**
 * Compact `NHCALL1:` frames shared with `blackhawk-rtc` signaling.
 * Media (DTLS-SRTP) is negotiated later; these frames only set up the call.
 */
object NhCallSignal {
    const val PREFIX = "NHCALL1:"

    enum class Kind { Offer, Answer, Ringing, Hangup, Reject }

    data class Frame(
        val kind: Kind,
        val callId: String,
        val unixS: Long,
        val video: Boolean,
        val iceUfrag: String = "",
        val dtlsFpHex: String = "",
    )

    fun encode(frame: Frame): String? {
        if (!validCallId(frame.callId)) return null
        if (frame.iceUfrag.isNotEmpty() && !validUfrag(frame.iceUfrag)) return null
        if (frame.dtlsFpHex.isNotEmpty() && !validFp(frame.dtlsFpHex)) return null
        val letter = when (frame.kind) {
            Kind.Offer -> 'O'
            Kind.Answer -> 'A'
            Kind.Ringing -> 'R'
            Kind.Hangup -> 'H'
            Kind.Reject -> 'X'
        }
        val video = if (frame.video) '1' else '0'
        val ufrag = frame.iceUfrag.ifEmpty { "-" }
        val fp = frame.dtlsFpHex.ifEmpty { "-" }
        return "$PREFIX$letter|${frame.callId}|${frame.unixS}|$video|$ufrag|$fp"
    }

    fun decode(raw: String, nowUnixS: Long): Frame? {
        val rest = raw.trim().removePrefix(PREFIX)
        if (rest.length == raw.trim().length) return null
        val parts = rest.split('|')
        if (parts.size != 6 || parts[0].length != 1) return null
        val kind = when (parts[0][0]) {
            'O' -> Kind.Offer
            'A' -> Kind.Answer
            'R' -> Kind.Ringing
            'H' -> Kind.Hangup
            'X' -> Kind.Reject
            else -> return null
        }
        if (!validCallId(parts[1])) return null
        val unixS = parts[2].toLongOrNull() ?: return null
        val video = when (parts[3]) {
            "0" -> false
            "1" -> true
            else -> return null
        }
        val ufrag = if (parts[4] == "-") "" else parts[4].takeIf { validUfrag(it) } ?: return null
        val fp = if (parts[5] == "-") "" else parts[5].takeIf { validFp(it) } ?: return null
        val ttl = when (kind) {
            Kind.Offer -> 45L
            Kind.Answer -> 30L
            else -> 120L
        }
        if (unixS > nowUnixS + 10L) return null
        if (nowUnixS - unixS > ttl) return null
        return Frame(kind, parts[1], unixS, video, ufrag, fp)
    }

    fun isCallFrame(text: String): Boolean = text.trim().startsWith(PREFIX)

    private fun validCallId(id: String): Boolean =
        id.length == 16 && id.all { it.isDigit() || it in 'a'..'f' }

    private fun validUfrag(s: String): Boolean =
        s.length in 4..16 && s.all { it.isLetterOrDigit() }

    private fun validFp(s: String): Boolean =
        s.length == 64 && s.all { it.isDigit() || it in 'a'..'f' }
}

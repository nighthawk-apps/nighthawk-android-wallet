package com.nighthawkapps.lib.android.sdk.chat.call

import java.net.InetAddress
import java.security.MessageDigest
import java.util.Locale

/**
 * Compact `NHCALL1:` frames shared with `blackhawk-rtc` signaling.
 *
 * Covers both 6-field call lifecycle frames (`O`/`A`/`R`/`H`/`X`) and
 * 9-field ICE trickle candidate frames (`C`). Every frame stays well under
 * the 512-byte DarkIRC PRIVMSG cap.
 */
object NhCallSignal {
    const val PREFIX = "NHCALL1:"
    const val MAX_WIRE_BYTES = 512

    private const val OFFER_TTL_S = 45L
    private const val ANSWER_TTL_S = 30L
    private const val CONTROL_TTL_S = 120L
    private const val CANDIDATE_TTL_S = 120L
    private const val CLOCK_SKEW_S = 10L

    enum class Kind { Offer, Answer, Ringing, Hangup, Reject }

    enum class IceCandidateType(
        val wire: Char
    ) {
        Relay('r'),
        ServerReflexive('s'),
        Host('h'),
        ;

        companion object {
            fun parse(ch: Char): IceCandidateType? = entries.firstOrNull { it.wire == ch }
        }
    }

    enum class IceTransport(
        val wire: Char
    ) {
        Udp('u'),
        Tcp('t'),
        ;

        companion object {
            fun parse(ch: Char): IceTransport? = entries.firstOrNull { it.wire == ch }
        }
    }

    data class Frame(
        val kind: Kind,
        val callId: String,
        val unixS: Long,
        val video: Boolean,
        val iceUfrag: String = "",
        val dtlsFpHex: String = "",
    )

    data class IceCandidate(
        val callId: String,
        val unixS: Long,
        val candidateType: IceCandidateType,
        val transport: IceTransport,
        val address: String,
        val port: Int,
        val iceUfrag: String = "",
        val icePwd: String = "",
    )

    fun encode(frame: Frame): String? {
        if (!validCallId(frame.callId)) return null
        if (frame.iceUfrag.isNotEmpty() && !validUfrag(frame.iceUfrag)) return null
        if (frame.dtlsFpHex.isNotEmpty() && !validFp(frame.dtlsFpHex)) return null
        val letter =
            when (frame.kind) {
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

    fun decode(
        raw: String,
        nowUnixS: Long
    ): Frame? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith(PREFIX)) return null
        val rest = trimmed.removePrefix(PREFIX)
        val parts = rest.split('|')
        if (parts.size != 6 || parts[0].length != 1) return null
        val kind =
            when (parts[0][0]) {
                'O' -> Kind.Offer
                'A' -> Kind.Answer
                'R' -> Kind.Ringing
                'H' -> Kind.Hangup
                'X' -> Kind.Reject
                else -> return null
            }
        if (!validCallId(parts[1])) return null
        val unixS = parts[2].toLongOrNull() ?: return null
        val video =
            when (parts[3]) {
                "0" -> false
                "1" -> true
                else -> return null
            }
        val ufrag = if (parts[4] == "-") "" else parts[4].takeIf { validUfrag(it) } ?: return null
        val fp = if (parts[5] == "-") "" else parts[5].takeIf { validFp(it) } ?: return null
        val ttl =
            when (kind) {
                Kind.Offer -> OFFER_TTL_S
                Kind.Answer -> ANSWER_TTL_S
                else -> CONTROL_TTL_S
            }
        if (unixS > nowUnixS + CLOCK_SKEW_S) return null
        if (nowUnixS - unixS > ttl) return null
        return Frame(kind, parts[1], unixS, video, ufrag, fp)
    }

    fun encodeCandidate(candidate: IceCandidate): String? {
        if (!validCallId(candidate.callId)) return null
        if (candidate.port !in 1..65535) return null
        if (!isValidIpLiteral(candidate.address)) return null
        if (candidate.iceUfrag.isNotEmpty() && !validUfrag(candidate.iceUfrag)) return null
        if (candidate.icePwd.isNotEmpty() && !validIcePwd(candidate.icePwd)) return null
        val ufrag = candidate.iceUfrag.ifEmpty { "-" }
        val pwd = candidate.icePwd.ifEmpty { "-" }
        val wire =
            "${PREFIX}C|${candidate.callId}|${candidate.unixS}|" +
                "${candidate.candidateType.wire}|${candidate.transport.wire}|" +
                "${candidate.address.trim()}|${candidate.port}|$ufrag|$pwd"
        return wire.takeIf { it.toByteArray(Charsets.UTF_8).size <= MAX_WIRE_BYTES }
    }

    fun decodeCandidate(
        raw: String,
        nowUnixS: Long
    ): IceCandidate? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith(PREFIX)) return null
        val rest = trimmed.removePrefix(PREFIX)
        val parts = rest.split('|')
        if (parts.size != 9 || parts[0] != "C") return null
        if (!validCallId(parts[1])) return null
        val unixS = parts[2].toLongOrNull() ?: return null
        if (parts[3].length != 1 || parts[4].length != 1) return null
        val type = IceCandidateType.parse(parts[3][0]) ?: return null
        val transport = IceTransport.parse(parts[4][0]) ?: return null
        val address = parts[5].trim()
        if (!isValidIpLiteral(address)) return null
        val port = parts[6].toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
        val ufrag = if (parts[7] == "-") "" else parts[7].takeIf { validUfrag(it) } ?: return null
        val pwd = if (parts[8] == "-") "" else parts[8].takeIf { validIcePwd(it) } ?: return null
        if (unixS > nowUnixS + CLOCK_SKEW_S) return null
        if (nowUnixS - unixS > CANDIDATE_TTL_S) return null
        return IceCandidate(
            callId = parts[1],
            unixS = unixS,
            candidateType = type,
            transport = transport,
            address = address,
            port = port,
            iceUfrag = ufrag,
            icePwd = pwd,
        )
    }

    /**
     * Symmetric 6-digit Short Authentication String (`"123 456"`) matching `blackhawk-rtc::derive_call_sas`.
     * Returns `null` when either fingerprint is absent, invalid, or an all-zero placeholder.
     */
    fun deriveSas(
        callId: String,
        fpA: String,
        fpB: String
    ): String? {
        if (!validCallId(callId) || !validFp(fpA) || !validFp(fpB)) return null
        if (fpA.all { it == '0' } || fpB.all { it == '0' }) return null
        val (first, second) = if (fpA <= fpB) fpA to fpB else fpB to fpA
        val digest =
            MessageDigest
                .getInstance("SHA-256")
                .digest("nh-call-sas-v1|$callId|$first|$second".toByteArray(Charsets.UTF_8))
        val value =
            (
                ((digest[0].toLong() and 0xffL) shl 24) or
                    ((digest[1].toLong() and 0xffL) shl 16) or
                    ((digest[2].toLong() and 0xffL) shl 8) or
                    (digest[3].toLong() and 0xffL)
            ) % 1_000_000L
        return "%03d %03d".format(Locale.US, value / 1_000L, value % 1_000L)
    }

    fun isCallFrame(text: String): Boolean = text.trim().startsWith(PREFIX)

    private fun validCallId(id: String): Boolean = id.length == 16 && id.all { it in '0'..'9' || it in 'a'..'f' }

    private fun validUfrag(s: String): Boolean = s.length in 4..16 && s.all { it in '0'..'9' || it in 'a'..'z' || it in 'A'..'Z' }

    private fun validFp(s: String): Boolean = s.length == 64 && s.all { it in '0'..'9' || it in 'a'..'f' }

    private fun validIcePwd(s: String): Boolean =
        s.length in 16..64 &&
            s.all { it in '0'..'9' || it in 'a'..'z' || it in 'A'..'Z' || it == '+' || it == '/' }

    private fun isValidIpLiteral(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() || it == '|' }) return false
        val ipv4Chars = trimmed.all { it in '0'..'9' || it == '.' } && trimmed.count { it == '.' } == 3
        val ipv6Chars =
            trimmed.contains(':') && trimmed.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }
        if (!ipv4Chars && !ipv6Chars) return false
        return runCatching { InetAddress.getByName(trimmed) != null }.getOrDefault(false)
    }
}

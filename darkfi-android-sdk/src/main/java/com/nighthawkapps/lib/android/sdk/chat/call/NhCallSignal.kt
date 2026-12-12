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

    // Lifecycle frame fields: kind|callId|unixS|video|ufrag|fp
    private const val FRAME_FIELDS = 6
    private const val F_KIND = 0
    private const val F_CALL_ID = 1
    private const val F_UNIX_S = 2
    private const val F_VIDEO = 3
    private const val F_UFRAG = 4
    private const val F_FP = 5

    // Candidate frame fields: C|callId|unixS|type|transport|address|port|ufrag|pwd
    private const val CANDIDATE_FIELDS = 9
    private const val C_TYPE = 3
    private const val C_TRANSPORT = 4
    private const val C_ADDRESS = 5
    private const val C_PORT = 6
    private const val C_UFRAG = 7
    private const val C_PWD = 8

    private const val MAX_PORT = 65_535
    private const val CALL_ID_HEX_LEN = 16
    private const val UFRAG_MIN_LEN = 4
    private const val UFRAG_MAX_LEN = 16
    private const val FP_HEX_LEN = 64
    private const val ICE_PWD_MIN_LEN = 16
    private const val ICE_PWD_MAX_LEN = 64
    private const val IPV4_DOTS = 3

    // SAS: first SAS_BYTES of the digest, big-endian, mod 10^6, shown as two 3-digit halves.
    private const val SAS_BYTES = 4
    private const val SAS_MODULUS = 1_000_000L
    private const val SAS_HALF = 1_000L
    private const val BYTE_MASK = 0xffL
    private const val BITS_PER_BYTE = 8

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
        if (parts.size != FRAME_FIELDS || parts[F_KIND].length != 1) return null
        val kind =
            when (parts[F_KIND][0]) {
                'O' -> Kind.Offer
                'A' -> Kind.Answer
                'R' -> Kind.Ringing
                'H' -> Kind.Hangup
                'X' -> Kind.Reject
                else -> return null
            }
        if (!validCallId(parts[F_CALL_ID])) return null
        val unixS = parts[F_UNIX_S].toLongOrNull() ?: return null
        val video =
            when (parts[F_VIDEO]) {
                "0" -> false
                "1" -> true
                else -> return null
            }
        val ufrag = if (parts[F_UFRAG] == "-") "" else parts[F_UFRAG].takeIf { validUfrag(it) } ?: return null
        val fp = if (parts[F_FP] == "-") "" else parts[F_FP].takeIf { validFp(it) } ?: return null
        val ttl =
            when (kind) {
                Kind.Offer -> OFFER_TTL_S
                Kind.Answer -> ANSWER_TTL_S
                else -> CONTROL_TTL_S
            }
        if (unixS > nowUnixS + CLOCK_SKEW_S) return null
        if (nowUnixS - unixS > ttl) return null
        return Frame(kind, parts[F_CALL_ID], unixS, video, ufrag, fp)
    }

    fun encodeCandidate(candidate: IceCandidate): String? {
        if (!validCallId(candidate.callId)) return null
        if (candidate.port !in 1..MAX_PORT) return null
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
        if (parts.size != CANDIDATE_FIELDS || parts[F_KIND] != "C") return null
        if (!validCallId(parts[F_CALL_ID])) return null
        val unixS = parts[F_UNIX_S].toLongOrNull() ?: return null
        if (parts[C_TYPE].length != 1 || parts[C_TRANSPORT].length != 1) return null
        val type = IceCandidateType.parse(parts[C_TYPE][0]) ?: return null
        val transport = IceTransport.parse(parts[C_TRANSPORT][0]) ?: return null
        val address = parts[C_ADDRESS].trim()
        if (!isValidIpLiteral(address)) return null
        val port = parts[C_PORT].toIntOrNull()?.takeIf { it in 1..MAX_PORT } ?: return null
        val ufrag = if (parts[C_UFRAG] == "-") "" else parts[C_UFRAG].takeIf { validUfrag(it) } ?: return null
        val pwd = if (parts[C_PWD] == "-") "" else parts[C_PWD].takeIf { validIcePwd(it) } ?: return null
        if (unixS > nowUnixS + CLOCK_SKEW_S) return null
        if (nowUnixS - unixS > CANDIDATE_TTL_S) return null
        return IceCandidate(
            callId = parts[F_CALL_ID],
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
            (0 until SAS_BYTES).fold(0L) { acc, i ->
                (acc shl BITS_PER_BYTE) or (digest[i].toLong() and BYTE_MASK)
            } % SAS_MODULUS
        return "%03d %03d".format(Locale.US, value / SAS_HALF, value % SAS_HALF)
    }

    fun isCallFrame(text: String): Boolean = text.trim().startsWith(PREFIX)

    private fun validCallId(id: String): Boolean {
        val hex = id.all { it in '0'..'9' || it in 'a'..'f' }
        return id.length == CALL_ID_HEX_LEN && hex
    }

    private fun validUfrag(s: String): Boolean {
        val alnum = s.all { it in '0'..'9' || it in 'a'..'z' || it in 'A'..'Z' }
        return s.length in UFRAG_MIN_LEN..UFRAG_MAX_LEN && alnum
    }

    private fun validFp(s: String): Boolean = s.length == FP_HEX_LEN && s.all { it in '0'..'9' || it in 'a'..'f' }

    private fun validIcePwd(s: String): Boolean =
        s.length in ICE_PWD_MIN_LEN..ICE_PWD_MAX_LEN &&
            s.all { it in '0'..'9' || it in 'a'..'z' || it in 'A'..'Z' || it == '+' || it == '/' }

    private fun isValidIpLiteral(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() || it == '|' }) return false
        val ipv4Chars = trimmed.all { it in '0'..'9' || it == '.' } && trimmed.count { it == '.' } == IPV4_DOTS
        val ipv6Chars =
            trimmed.contains(':') &&
                trimmed.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }
        if (!ipv4Chars && !ipv6Chars) return false
        return runCatching { InetAddress.getByName(trimmed) != null }.getOrDefault(false)
    }
}

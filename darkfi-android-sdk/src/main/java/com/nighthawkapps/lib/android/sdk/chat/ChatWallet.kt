package com.nighthawkapps.lib.android.sdk.chat

import com.nighthawkapps.lib.android.sdk.wallet.DarkfiAmountFormatter
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiAmountParser
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiPaymentMemo
import java.security.MessageDigest
import java.util.Base64
import java.util.Locale
import kotlin.math.abs

// Safety number: SAFETY_GROUPS groups of five digits, each from SAFETY_GROUP_BYTES digest bytes.
private const val SAFETY_GROUPS = 10
private const val SAFETY_GROUP_BYTES = 3
private const val SAFETY_GROUP_MODULUS = 100_000
private const val BITS_PER_BYTE = 8
private const val BYTE_MASK = 0xff

/** Delivery of an outgoing chat line. */
enum class ChatDeliveryState {
    Queued,
    Sending,
    Relayed,

    /** The contact acknowledged it (Nighthawk contacts only). */
    Delivered,
    Failed,
}

/** On-chain receipt posted into a thread. */
enum class ChatReceiptPhase {
    Pending,
    Broadcasted,
    Confirmed,
    Failed,
}

data class ChatInvoice(
    val uri: String,
    val address: String,
    val amount: String?,
    val memo: String?,
    val token: String?,
)

data class ChatReceipt(
    val id: String,
    val phase: ChatReceiptPhase,
    val amount: String,
    val address: String,
    val memo: String?,
    val txId: String?,
)

/**
 * One person: chat nickname, their DM public key, and an optional DRK address.
 * The DM secret stays in the existing keystore entry keyed by the same nickname.
 */
data class NighthawkContact(
    val id: String,
    val nickname: String,
    val dmPublicKey: String,
    val walletAddress: String?,
    val nhId: String? = null,
    val dmEpoch: Int? = null,
    val capabilities: List<String> = emptyList(),
    val signatureVerified: Boolean = false,
)

object ChatInvoices {
    private const val DRK = "DRK"
    private val TOKEN =
        Regex("""(?i)(?:drk|darkfi):[^\s<>"']+""")

    fun find(text: String): ChatInvoice? {
        val match = TOKEN.find(text) ?: return null
        val raw = match.value.trimEnd { it == '.' || it == ',' || it == ';' || it == ')' }
        return parse(raw)
    }

    /**
     * Null when Pay would refuse the link or send something else than the card says: it always pays
     * in DRK. Such a link stays plain text. Reads every field like `DeepLinkUtil` in ui-lib.
     */
    fun parse(raw: String): ChatInvoice? {
        val input = raw.trim()
        val lower = input.lowercase(Locale.ROOT)
        val schemeLen =
            when {
                lower.startsWith("drk:") -> 4
                lower.startsWith("darkfi:") -> 7
                else -> return null
            }
        var rest = input.substring(schemeLen)
        if (rest.startsWith("//")) rest = rest.substring(2)
        val q = rest.indexOf('?')
        val address = (if (q >= 0) rest.substring(0, q) else rest).trim()
        if (address.isEmpty() || address.length > 256) return null
        if (address.any { it.isWhitespace() || it.isISOControl() }) return null
        var amount: String? = null
        var memo: String? = null
        var token: String? = null
        val seen = mutableSetOf<String>()
        if (q >= 0) {
            for (pair in rest.substring(q + 1).split('&')) {
                if (pair.isEmpty()) continue
                val eq = pair.indexOf('=')
                val key = percentDecode(if (eq >= 0) pair.substring(0, eq) else pair).lowercase(Locale.ROOT)
                val value = percentDecode(if (eq >= 0) pair.substring(eq + 1) else "")
                if (!seen.add(key)) return null
                when (key) {
                    "amount" -> if (value.isNotBlank()) amount = payableAmount(value) ?: return null
                    "token" -> if (value.isNotBlank()) token = value
                    "memo" -> memo = decodeMemo(value)
                }
            }
        }
        if (token?.equals(DRK, ignoreCase = true) == false) return null
        return ChatInvoice(
            uri = input,
            address = address,
            amount = amount,
            memo = memo,
            token = token,
        )
    }

    /** The amount as Pay fills it in. */
    private fun payableAmount(value: String): String? =
        DarkfiAmountParser
            .parseDisplayAmountToAtomic(value)
            ?.takeIf { it <= DarkfiAmountParser.MAX_SUPPLY_ATOMIC }
            ?.let { DarkfiAmountParser.parseDisplayAmountToDrkString(value) }

    private fun decodeMemo(value: String): String? {
        // Some wallets use the alphabet for URLs.
        val standard = value.filterNot(Char::isWhitespace).replace('-', '+').replace('_', '/')
        return runCatching { Base64.getDecoder().decode(standard).decodeToString(throwOnInvalidSequence = true) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() && DarkfiPaymentMemo.utf8Size(it) <= DarkfiPaymentMemo.MAX_BYTES }
            ?.takeIf { it.none(Char::isISOControl) }
    }

    /** A `+` stays a `+`: it is part of the base64 of a memo. */
    private fun percentDecode(value: String): String =
        runCatching { java.net.URLDecoder.decode(value.replace("+", "%2B"), Charsets.UTF_8.name()) }.getOrDefault(value)
}

/** True when a payment card says all of [text], so the raw link or receipt line need not be shown. */
fun isOnlyChatPayment(text: String): Boolean =
    ChatWalletFrames.isPaymentNoticeFrame(text) ||
        ChatReceiptCodec.parse(text) != null ||
        (text.trim().none(Char::isWhitespace) && ChatInvoices.parse(text) != null)

/** Helpers for `NHCLUE1:` and `NHPAY1:` wallet frames carried inside Double Ratchet DMs. */
object ChatWalletFrames {
    const val CLUE_KEY_PREFIX = "NHCLUE1:"
    const val PAYMENT_NOTICE_PREFIX = "NHPAY1:"
    private const val OMR4_CAPABILITY = "omr4"
    private const val SHORT_TOKEN_LEN = 8
    private const val SHORT_TOKEN_MIN_LEN = 12

    fun isClueKeyFrame(text: String): Boolean = text.trimStart().startsWith(CLUE_KEY_PREFIX)

    fun isPaymentNoticeFrame(text: String): Boolean = text.trimStart().startsWith(PAYMENT_NOTICE_PREFIX)

    fun isReservedWalletFrame(text: String): Boolean = isClueKeyFrame(text) || isPaymentNoticeFrame(text)

    fun contactSupportsWalletFrames(
        contact: NighthawkContact?,
        ratchetCapable: Boolean,
    ): Boolean =
        contact != null &&
            contact.signatureVerified &&
            ratchetCapable &&
            contact.capabilities.any { it.equals(OMR4_CAPABILITY, ignoreCase = true) }

    fun formatNoticeAmount(
        valueAtomic: Long,
        tokenId: String,
        tokenLabel: String?,
    ): String {
        val label =
            tokenLabel?.trim()?.takeIf { it.isNotEmpty() }
                ?: if (tokenId.length > SHORT_TOKEN_MIN_LEN) {
                    "${tokenId.take(SHORT_TOKEN_LEN)}…"
                } else {
                    tokenId
                }
        return "${DarkfiAmountFormatter.formatAtomic(valueAtomic)} $label"
    }
}

object ChatReceiptCodec {
    const val PREFIX = "nh-receipt:v1"

    /** Desktop's limit too: a longer line is not relayed as one message. */
    private const val MAX_BYTES = 512

    /** A memo that makes the line too long is left out. */
    fun encode(receipt: ChatReceipt): String =
        line(receipt).takeIf { it.toByteArray().size <= MAX_BYTES } ?: line(receipt.copy(memo = null))

    private fun line(receipt: ChatReceipt): String {
        val memo =
            receipt.memo
                ?.takeIf { it.isNotBlank() }
                ?.let { Base64.getEncoder().encodeToString(it.toByteArray(Charsets.UTF_8)) }
                ?: "-"
        val tx = receipt.txId?.takeIf { it.isNotBlank() } ?: "-"
        return listOf(
            PREFIX,
            receipt.phase.name.lowercase(Locale.ROOT),
            sanitize(receipt.id),
            sanitize(receipt.amount),
            sanitize(receipt.address),
            memo,
            sanitize(tx),
        ).joinToString("|")
    }

    fun parse(text: String): ChatReceipt? {
        val trimmed = text.trim()
        if (!trimmed.startsWith("$PREFIX|")) return null
        val parts = trimmed.split('|')
        if (parts.size < 7) return null
        val phase =
            when (parts[1].lowercase(Locale.ROOT)) {
                "pending" -> ChatReceiptPhase.Pending
                "broadcasted" -> ChatReceiptPhase.Broadcasted
                "confirmed" -> ChatReceiptPhase.Confirmed
                "failed" -> ChatReceiptPhase.Failed
                else -> return null
            }
        val memo =
            if (parts[5] == "-") {
                null
            } else {
                runCatching {
                    String(Base64.getDecoder().decode(parts[5]), Charsets.UTF_8)
                }.getOrNull()
            }
        val tx = parts[6].takeIf { it.isNotBlank() && it != "-" }
        return ChatReceipt(
            id = parts[2],
            phase = phase,
            amount = parts[3],
            address = parts[4],
            memo = memo,
            txId = tx,
        )
    }

    private fun sanitize(value: String): String = value.replace("|", "").trim()
}

object ChatNotificationPolicy {
    const val EXTRA_THREAD = "nighthawk_chat_thread"
    const val FRESH_MS = 90_000L

    /**
     * True when a notification must not show the channel, sender or text, as when an app PIN
     * is set: the shade would otherwise show what the PIN keeps out of the app. The app
     * installs this; the SDK cannot see the PIN store.
     */
    @Volatile
    var hideMessagePreviews: () -> Boolean = { false }

    /**
     * True while an app PIN is set and has not been entered this session. A call cannot be
     * answered from the notification then: Answer opens the app, which asks for the PIN first.
     * The app installs this; the SDK cannot see the PIN store.
     */
    @Volatile
    var callAnswerNeedsUnlock: () -> Boolean = { true }

    fun shouldAlert(
        isOutgoing: Boolean,
        ownNick: String,
        nick: String,
        timestampMs: Long,
        nowMs: Long,
    ): Boolean {
        if (isOutgoing) return false
        if (ownNick.isNotBlank() && nick.equals(ownNick, ignoreCase = true)) return false
        if (nick.equals("System", ignoreCase = true)) return false
        if (timestampMs > 0L && nowMs - timestampMs > FRESH_MS) return false
        if (timestampMs > nowMs + 5_000L) return false
        return true
    }

    fun deepLink(thread: String): String = "nighthawk://chat?thread=" + java.net.URLEncoder.encode(thread, Charsets.UTF_8.name())
}

object ChatLinkGuard {
    fun isClearnetHttp(url: String): Boolean {
        val lower = url.trim().lowercase(Locale.ROOT)
        return lower.startsWith("http://") || lower.startsWith("https://")
    }
}

object ChatDeliveryLabel {
    /** Event-id prefix blackhawk gives every copy of an acknowledged DM. */
    const val ACKED_PREFIX = "nhmsg:"

    fun from(
        eventId: String,
        isOutgoing: Boolean,
        deliveredIds: Set<String> = emptySet(),
    ): ChatDeliveryState? {
        val acknowledged = eventId.startsWith(ACKED_PREFIX) && eventId.removePrefix(ACKED_PREFIX) in deliveredIds
        return when {
            eventId.startsWith("failed-") -> ChatDeliveryState.Failed
            eventId.startsWith("queued-") -> ChatDeliveryState.Queued
            eventId.startsWith("local-") -> ChatDeliveryState.Sending
            isOutgoing && acknowledged -> ChatDeliveryState.Delivered
            isOutgoing -> ChatDeliveryState.Relayed
            else -> null
        }
    }
}

object NighthawkContacts {
    fun safetyNumber(
        dmPublicKey: String,
        walletAddress: String?,
    ): String {
        val material = dmPublicKey.trim() + "|" + (walletAddress?.trim().orEmpty())
        val digest = MessageDigest.getInstance("SHA-256").digest(material.toByteArray(Charsets.UTF_8))
        return (0 until SAFETY_GROUPS).joinToString(" ") { idx ->
            val offset = idx * SAFETY_GROUP_BYTES
            val chunk =
                (0 until SAFETY_GROUP_BYTES).fold(0) { acc, j ->
                    (acc shl BITS_PER_BYTE) or (digest[offset + j].toInt() and BYTE_MASK)
                }
            "%05d".format(Locale.US, chunk % SAFETY_GROUP_MODULUS)
        }
    }

    /**
     * Wallet payments use a DarkFi standard address inside a `drk:` invoice.
     * DAO identity is a DarkFi bulla, not a separate address scheme.
     */
    fun inviteUri(contact: NighthawkContact): String? {
        val addr = contact.walletAddress?.trim().orEmpty()
        if (addr.isEmpty()) return null
        return "drk:$addr"
    }

    fun parseInvite(raw: String): NighthawkContact? {
        val invoice = ChatInvoices.parse(raw.trim()) ?: return null
        return NighthawkContact(
            id = invoice.address.lowercase(Locale.ROOT),
            nickname = "",
            dmPublicKey = "",
            walletAddress = invoice.address,
        )
    }
}

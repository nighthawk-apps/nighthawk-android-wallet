package com.nighthawkapps.lib.android.sdk.chat

import com.nighthawkapps.lib.android.sdk.chat.darkirc.DarkircContactCryptoConfig

/**
 * Resolves DM channel targets onto canonical contact labels and matches incoming
 * warm/diagnostic messages across `messagesByChannel`.
 */
object DmChannelMatcher {
    private val QUOTED_TARGET = Regex("^\"([^\"]+)\"\\s+(.*)$", RegexOption.DOT_MATCHES_ALL)

    fun resolveContactChannel(
        rawChannel: String,
        contacts: List<DarkircContactCryptoConfig>,
        storedContacts: List<NighthawkContact> = emptyList(),
    ): String {
        val trimmed = rawChannel.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("#")) {
            return trimmed
        }
        contacts.firstOrNull { it.nick == trimmed }?.let { return it.nick }
        contacts.firstOrNull { it.nick.equals(trimmed, ignoreCase = true) }?.let { return it.nick }
        contacts.firstOrNull { it.dmChachaPublicBase58 == trimmed }?.let { return it.nick }

        storedContacts.firstOrNull { it.nickname.equals(trimmed, ignoreCase = true) }?.let { return it.nickname }
        storedContacts
            .firstOrNull {
                !it.nhId.isNullOrBlank() && it.nhId.equals(trimmed, ignoreCase = true)
            }?.let { return it.nickname }
        storedContacts.firstOrNull { it.dmPublicKey == trimmed }?.let { return it.nickname }

        return trimmed
    }

    /**
     * The target and the text of `/msg`. A contact's name may have spaces: the longest name in
     * [contactNames] that [arg] starts with is the target. Any other target is one word, or in quotes.
     */
    fun splitMessageTarget(
        arg: String,
        contactNames: List<String>,
    ): Pair<String, String> {
        val input = arg.trim()
        QUOTED_TARGET.matchEntire(input)?.let { match ->
            return match.groupValues[1].trim() to match.groupValues[2].trim()
        }
        val target =
            contactNames
                .filter { name ->
                    name.isNotBlank() &&
                        input.startsWith(name, ignoreCase = true) &&
                        input.getOrNull(name.length)?.isWhitespace() != false
                }.maxByOrNull { it.length }
                ?: input.takeWhile { !it.isWhitespace() }
        return target to input.drop(target.length).trim()
    }

    /**
     * Returns the channel key where an incoming message containing [tokenSubstring] arrived,
     * preferring [preferredPeer] (exact, then case-insensitive) before falling back to any channel.
     */
    fun findIncomingTokenChannel(
        messagesByChannel: Map<String, List<ChatChannelMessage>>,
        preferredPeer: String,
        tokenSubstring: String,
    ): String? {
        if (tokenSubstring.isEmpty()) return null
        val cleanPeer = preferredPeer.trim()

        fun hasIncomingHit(msgs: List<ChatChannelMessage>): Boolean =
            msgs.any { !it.isOutgoing && it.nick != "System" && it.text.contains(tokenSubstring) }

        if (cleanPeer.isNotEmpty()) {
            messagesByChannel[cleanPeer]?.let { msgs ->
                if (hasIncomingHit(msgs)) return cleanPeer
            }
            messagesByChannel.entries
                .firstOrNull { (key, msgs) -> key.equals(cleanPeer, ignoreCase = true) && hasIncomingHit(msgs) }
                ?.let { return it.key }
        }
        messagesByChannel.entries
            .firstOrNull { (key, msgs) -> !key.startsWith("#") && hasIncomingHit(msgs) }
            ?.let { return it.key }
        return messagesByChannel.entries
            .firstOrNull { (_, msgs) -> hasIncomingHit(msgs) }
            ?.key
    }

    fun formatChannelSummary(messagesByChannel: Map<String, List<ChatChannelMessage>>): String {
        if (messagesByChannel.isEmpty()) return "<empty>"
        return messagesByChannel.entries.joinToString { (key, msgs) ->
            val incoming = msgs.count { !it.isOutgoing && it.nick != "System" }
            "$key:${msgs.size}(in=$incoming)"
        }
    }
}

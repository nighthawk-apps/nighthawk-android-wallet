package com.nighthawkapps.lib.android.ui.screen.home.model

/**
 * Restore-safe HD receive-address window. Matches blackhawk `HD_LOOKAHEAD`.
 * Restore scans that many unused HD indices past the last known address, so
 * deriving past the window makes funds sent to the extra address unrecoverable
 * from the seed phrase.
 */
internal object HdReceiveLookahead {
    /** How many extra HD addresses a seed restore can find past the default. */
    const val WINDOW = 5

    /** HD addresses already derived, excluding the default deposit address. */
    fun extraHdAddresses(
        listed: List<String>,
        primary: String?,
    ): List<String> {
        val normalized = uniqueNormalized(listed)
        val primaryNorm = normalizedAddress(primary) ?: normalized.firstOrNull() ?: return emptyList()
        return normalized.filter { it != primaryNorm }
    }

    /** True when another HD index can be derived and still sit inside the restore window. */
    fun canDeriveNewAddress(
        listed: List<String>,
        primary: String?,
    ): Boolean = extraHdAddresses(listed, primary).size < WINDOW

    /**
     * Next address inside the recoverable HD window. Never returns an index past [WINDOW].
     * Cycles to the next extra address after [current], wrapping to the first.
     */
    fun reuseAddress(
        listed: List<String>,
        primary: String?,
        current: String?,
    ): String? {
        val extras = extraHdAddresses(listed, primary)
        val recoverable = extras.take(WINDOW)
        if (recoverable.isEmpty()) {
            return normalizedAddress(primary) ?: uniqueNormalized(listed).firstOrNull()
        }
        val currentNorm = normalizedAddress(current)
        val index = currentNorm?.let { recoverable.indexOf(it) } ?: -1
        return if (index >= 0) {
            recoverable[(index + 1) % recoverable.size]
        } else {
            recoverable.first()
        }
    }

    /**
     * Derive the next HD address while the restore window has room. Once [WINDOW]
     * extra addresses exist, reuse one inside that window and do not derive further.
     */
    fun generateOrReuse(
        listed: List<String>,
        primary: String?,
        current: String?,
        deriveNewAddress: () -> String,
    ): HdReceiveAddressResult? {
        if (canDeriveNewAddress(listed, primary)) {
            val derived = deriveNewAddress().trim()
            return derived.takeIf { it.isNotEmpty() }?.let {
                HdReceiveAddressResult(address = it, reusedDueToLimit = false)
            }
        }
        val reused = reuseAddress(listed, primary, current) ?: return null
        return HdReceiveAddressResult(address = reused, reusedDueToLimit = true)
    }

    private fun uniqueNormalized(listed: List<String>): List<String> {
        val seen = LinkedHashSet<String>()
        for (address in listed) {
            val normalized = normalizedAddress(address) ?: continue
            seen.add(normalized)
        }
        return seen.toList()
    }

    private fun normalizedAddress(address: String?): String? {
        val trimmed = address?.trim().orEmpty()
        return trimmed.takeIf { it.isNotEmpty() }
    }
}

/** Address chosen by [HdReceiveLookahead.generateOrReuse] and whether the window was already full. */
internal data class HdReceiveAddressResult(
    val address: String,
    val reusedDueToLimit: Boolean,
)

package com.nighthawkapps.lib.android.sdk.chat

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One-shot `nighthawk://card` or `nighthawk://contact` URI from an OS deep link. */
object PendingContactCard {
    private val _pending = MutableStateFlow<String?>(null)
    val pending: StateFlow<String?> = _pending.asStateFlow()

    var raw: String?
        get() = _pending.value
        set(value) {
            _pending.value = value
        }

    fun consume(): String? {
        val value = _pending.value
        _pending.value = null
        return value
    }
}

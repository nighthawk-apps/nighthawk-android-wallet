package com.nighthawkapps.lib.android.sdk.chat

import android.content.Context
import androidx.annotation.VisibleForTesting
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Delivery ids the contact acknowledged, so "Delivered" survives a restart. Ids are
 * random and say nothing about content; the newest [MAX_IDS] are kept.
 */
object ChatDeliveryStore {
    private const val PREFS = "darkfi_chat_delivered"
    private const val KEY = "ids"
    private const val MAX_IDS = 2_000
    private val lock = Any()
    private val _delivered = MutableStateFlow<Set<String>>(emptySet())
    val delivered: StateFlow<Set<String>> = _delivered.asStateFlow()

    @Volatile
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            val raw = prefs(context).getString(KEY, null).orEmpty()
            _delivered.value = raw.split(',').filter { it.isNotBlank() }.toCollection(LinkedHashSet())
            loaded = true
        }
    }

    fun isDelivered(
        context: Context,
        deliveryId: String,
    ): Boolean {
        load(context)
        return synchronized(lock) { deliveryId in _delivered.value }
    }

    fun markDelivered(
        context: Context,
        deliveryId: String,
    ) {
        load(context)
        synchronized(lock) {
            if (deliveryId in _delivered.value) return
            val next = LinkedHashSet(_delivered.value).apply { add(deliveryId) }
            while (next.size > MAX_IDS) next.remove(next.first())
            _delivered.value = next
            prefs(context).edit().putString(KEY, next.joinToString(",")).apply()
        }
    }

    @VisibleForTesting
    internal fun resetForTesting(context: Context) {
        synchronized(lock) {
            _delivered.value = emptySet()
            loaded = false
            prefs(context).edit().clear().apply()
        }
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

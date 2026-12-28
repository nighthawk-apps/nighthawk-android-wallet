package com.nighthawkapps.lib.android.sdk.chat

import android.content.Context
import com.nighthawkapps.lib.android.sdk.util.keepUnreadableCopy
import com.nighthawkapps.lib.android.spackle.Twig
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Persist outgoing messages: typed while offline (drained after the next connect), and
 * DMs to Nighthawk contacts until the contact acknowledges them.
 *
 * Serialization uses **`kotlinx.serialization`** JSON (`PendingOutgoingChatFile`). A future **Room** layer
 * can mirror [PendingOutgoingChatRecord] as `@Entity` once KSP/Room is added to the project.
 */
class DarkfiChatOutgoingQueueStore internal constructor(
    private val queueFile: File,
    private val crypto: DarkfiChatOutgoingQueueCrypto? = null,
) {
    private val json =
        Json {
            ignoreUnknownKeys = true
            prettyPrint = false
        }

    private val lock = Any()

    fun loadAll(): List<PendingOutgoingChatRecord> = synchronized(lock) { loadAllUnlocked() }

    fun enqueue(record: PendingOutgoingChatRecord) {
        synchronized(lock) {
            val cur = loadAllUnlocked()
            val next = cur + record
            writeAllUnlocked(next)
        }
    }

    fun updateDelivery(
        id: String,
        delivery: String,
    ) {
        synchronized(lock) {
            val cur = loadAllUnlocked()
            writeAllUnlocked(cur.map { if (it.id == id) it.copy(delivery = delivery) else it })
        }
    }

    fun update(
        id: String,
        transform: (PendingOutgoingChatRecord) -> PendingOutgoingChatRecord,
    ) {
        synchronized(lock) {
            val cur = loadAllUnlocked()
            writeAllUnlocked(cur.map { if (it.id == id) transform(it) else it })
        }
    }

    /** Drop the message the contact acknowledged; true if it was queued. */
    fun removeByDeliveryId(deliveryId: String): Boolean =
        synchronized(lock) {
            val cur = loadAllUnlocked()
            val next = cur.filterNot { it.deliveryId == deliveryId }
            if (next.size != cur.size) writeAllUnlocked(next)
            next.size != cur.size
        }

    /**
     * Drop what still waits for a contact that was removed. It must not go to whoever is saved
     * next under that name.
     */
    fun removeByChannel(channel: String) {
        synchronized(lock) {
            val cur = loadAllUnlocked()
            val next = cur.filterNot { it.channelNormalized.equals(channel.trim(), ignoreCase = true) }
            if (next.size != cur.size) writeAllUnlocked(next)
        }
    }

    fun remove(id: String) {
        synchronized(lock) {
            val cur = loadAllUnlocked()
            writeAllUnlocked(cur.filterNot { it.id == id })
        }
    }

    fun clear() {
        synchronized(lock) {
            crypto?.delete() ?: runCatching { queueFile.delete() }
        }
    }

    private fun loadAllUnlocked(): List<PendingOutgoingChatRecord> {
        if (!queueFile.exists()) return emptyList()
        return runCatching {
            val raw = if (crypto != null) crypto.readText() else queueFile.readText()
            if (raw.isNullOrBlank()) emptyList() else json.decodeFromString<PendingOutgoingChatFile>(raw).items
        }.getOrElse { error ->
            Twig.warn(error) { "The outgoing chat queue cannot be read; keeping a copy and starting over" }
            queueFile.keepUnreadableCopy()
            emptyList()
        }
    }

    private fun writeAllUnlocked(items: List<PendingOutgoingChatRecord>) {
        val payload = json.encodeToString(PendingOutgoingChatFile(items = items))
        if (crypto != null) {
            crypto.writeText(payload)
            return
        }
        val parent = queueFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val bytes = payload.encodeToByteArray()
        val tmp = File(queueFile.parentFile, "${queueFile.name}.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(queueFile)) {
            queueFile.writeBytes(bytes)
            runCatching { tmp.delete() }
        }
    }

    companion object {
        private const val FILE_NAME = "darkfi_chat_outgoing_queue.json"

        fun create(context: Context): DarkfiChatOutgoingQueueStore {
            val crypto = DarkfiChatOutgoingQueueCrypto.create(context)
            return DarkfiChatOutgoingQueueStore(crypto.queueFile, crypto)
        }
    }
}

package com.nighthawkapps.lib.android.sdk.chat

import android.content.Context
import androidx.annotation.VisibleForTesting
import com.google.crypto.tink.Aead
import com.nighthawkapps.lib.android.sdk.util.SecureDataStoreSerializer
import com.nighthawkapps.lib.android.spackle.Twig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Capped, Tink-AEAD–encrypted on-disk chat history so a restart still shows the last lines
 * without exposing DM or channel plaintext on disk.
 */
object ChatHistoryStore {
    private const val ENC_FILE_NAME = "chat_history_v1.enc"
    private const val KEYSET_NAME = "darkfi_chat_history"
    private const val MAX_PER_THREAD = 200
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    private val lock = Any()

    @Volatile
    private var cachedAead: Aead? = null

    @VisibleForTesting
    internal var aeadOverride: Aead? = null

    @Serializable
    private data class FileModel(
        val lines: List<Line> = emptyList(),
    )

    @Serializable
    private data class Line(
        val eventId: String,
        val channel: String,
        val nick: String,
        val text: String,
        val timestampMs: Long,
        val isOutgoing: Boolean = false,
    )

    private sealed interface ReadResult {
        data class Ok(
            val model: FileModel,
        ) : ReadResult

        data object Unavailable : ReadResult
    }

    private fun aeadFor(context: Context): Aead? =
        aeadOverride ?: cachedAead ?: synchronized(lock) {
            aeadOverride ?: cachedAead ?: runCatching {
                SecureDataStoreSerializer.createAead(context.applicationContext, KEYSET_NAME)
            }.onSuccess {
                cachedAead = it
            }.onFailure { error ->
                Twig.warn(error) { "ChatHistoryStore: Tink AEAD unavailable" }
            }.getOrNull()
        }

    fun load(context: Context): Map<String, List<ChatChannelMessage>> =
        synchronized(lock) {
            val model =
                when (val result = read(context)) {
                    is ReadResult.Ok -> result.model
                    ReadResult.Unavailable -> return@synchronized emptyMap()
                }
            val lines =
                model.lines.filterNot {
                    com.nighthawkapps.lib.android.sdk.chat.call.NhCallSignal
                        .isCallFrame(it.text)
                }
            lines.groupBy { it.channel }.mapValues { (_, rows) ->
                rows.takeLast(MAX_PER_THREAD).map { it.toMessage() }
            }
        }

    fun append(
        context: Context,
        message: ChatChannelMessage,
    ) {
        if (com.nighthawkapps.lib.android.sdk.chat.call.NhCallSignal
                .isCallFrame(message.text)
        ) {
            return
        }
        synchronized(lock) {
            val stored =
                when (val result = read(context)) {
                    is ReadResult.Ok -> {
                        result.model.lines
                    }

                    ReadResult.Unavailable -> {
                        Twig.warn { "ChatHistoryStore: refusing to overwrite unavailable history ciphertext" }
                        return
                    }
                }
            if (stored.any { it.eventId == message.eventId && it.channel == message.channel }) return
            // The real echo of our own send replaces its optimistic "local-"/"queued-" line, as it
            // does in memory; otherwise both come back after a restart.
            val current = withoutOptimisticCopy(stored, message).toMutableList()
            current +=
                Line(
                    eventId = message.eventId,
                    channel = message.channel,
                    nick = message.nick,
                    text = message.text,
                    timestampMs = message.timestampMs,
                    isOutgoing = message.isOutgoing,
                )
            val capped =
                current
                    .groupBy { it.channel }
                    .flatMap { (_, rows) -> rows.takeLast(MAX_PER_THREAD) }
            write(context, FileModel(capped))
        }
    }

    /** Forget the stored messages of one channel or contact. */
    fun removeThread(
        context: Context,
        channel: String,
    ) {
        synchronized(lock) {
            val stored = (read(context) as? ReadResult.Ok)?.model?.lines ?: return
            val kept = stored.filterNot { it.channel.equals(channel.trim(), ignoreCase = true) }
            if (kept.size != stored.size) write(context, FileModel(kept))
        }
    }

    private fun read(context: Context): ReadResult {
        val enc = encryptedFile(context)
        if (!enc.exists()) return ReadResult.Ok(FileModel())
        val ciphertext =
            runCatching { enc.readBytes() }
                .onFailure { error ->
                    Twig.warn(error) { "ChatHistoryStore: failed to read history ciphertext" }
                }.getOrNull()
        return when {
            ciphertext == null -> {
                ReadResult.Unavailable
            }

            ciphertext.isEmpty() -> {
                ReadResult.Ok(FileModel())
            }

            else -> {
                val aead = aeadFor(context)
                if (aead == null) {
                    ReadResult.Unavailable
                } else {
                    runCatching {
                        ReadResult.Ok(
                            json.decodeFromString<FileModel>(aead.decrypt(ciphertext, null).decodeToString()),
                        )
                    }.onFailure { error ->
                        Twig.warn(error) {
                            "ChatHistoryStore: failed to decrypt history; preserving existing ciphertext"
                        }
                    }.getOrDefault(ReadResult.Unavailable)
                }
            }
        }
    }

    private fun write(
        context: Context,
        model: FileModel,
    ): Boolean {
        val aead = aeadFor(context)
        val plaintextBytes = json.encodeToString(model).encodeToByteArray()
        val encryptedBytes =
            aead?.let {
                runCatching { it.encrypt(plaintextBytes, null) }
                    .onFailure { error -> Twig.warn(error) { "ChatHistoryStore: encrypt failed" } }
                    .getOrNull()
            }
        if (encryptedBytes != null) {
            val enc = encryptedFile(context)
            enc.parentFile?.mkdirs()
            val tmp = File(enc.parentFile, "${enc.name}.tmp")
            tmp.writeBytes(encryptedBytes)
            if (!tmp.renameTo(enc)) {
                enc.writeBytes(encryptedBytes)
                runCatching { tmp.delete() }
            }
        }
        return encryptedBytes != null
    }

    private fun withoutOptimisticCopy(
        stored: List<Line>,
        message: ChatChannelMessage,
    ): List<Line> {
        if (!message.isOutgoing || isOptimistic(message.eventId)) return stored
        val inThread = stored.filter { it.channel == message.channel }.map { it.toMessage() }
        val kept = pruneOptimisticMatch(inThread, message).map { it.eventId }.toSet()
        return stored.filter { it.channel != message.channel || it.eventId in kept }
    }

    private fun isOptimistic(eventId: String) =
        eventId.startsWith("local-") || eventId.startsWith("queued-") || eventId.startsWith("failed-")

    private fun encryptedFile(context: Context): File = File(context.applicationContext.filesDir, ENC_FILE_NAME)

    private fun Line.toMessage() =
        ChatChannelMessage(
            eventId = eventId,
            channel = channel,
            nick = nick,
            text = text,
            timestampMs = timestampMs,
            isOutgoing = isOutgoing,
        )
}

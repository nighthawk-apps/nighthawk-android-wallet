package com.nighthawkapps.lib.android.sdk.chat

import android.content.Context
import com.nighthawkapps.lib.android.sdk.util.SecureDataStoreSerializer
import java.io.File
import java.io.IOException

/**
 * AES-GCM file encryption for the offline chat outgoing queue.
 */
internal class DarkfiChatOutgoingQueueCrypto(
    private val context: Context,
    internal val queueFile: File,
) {
    private val aead by lazy {
        SecureDataStoreSerializer.createAead(context.applicationContext, "darkfi_chat_queue")
    }

    /** Throws when the file cannot be decrypted. */
    fun readText(): String? {
        if (!queueFile.exists()) return null
        val encryptedBytes = queueFile.readBytes()
        if (encryptedBytes.isEmpty()) return null
        return aead.decrypt(encryptedBytes, null).decodeToString()
    }

    fun writeText(text: String) {
        val parent = queueFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val encryptedBytes = aead.encrypt(text.encodeToByteArray(), null)
        // Written aside and moved, so that a crash does not leave half a queue.
        val tmp = File(parent, "${queueFile.name}.tmp")
        tmp.writeBytes(encryptedBytes)
        if (!tmp.renameTo(queueFile)) {
            tmp.delete()
            throw IOException("Could not replace the chat queue")
        }
    }

    fun delete() {
        runCatching { queueFile.delete() }
    }

    companion object {
        private const val ENC_FILE_NAME = "darkfi_chat_outgoing_queue.enc"

        fun create(context: Context): DarkfiChatOutgoingQueueCrypto {
            val app = context.applicationContext
            val encFile = File(app.filesDir, ENC_FILE_NAME)
            return DarkfiChatOutgoingQueueCrypto(app, encFile)
        }
    }
}

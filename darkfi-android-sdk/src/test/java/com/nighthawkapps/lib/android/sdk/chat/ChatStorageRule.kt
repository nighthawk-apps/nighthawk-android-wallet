package com.nighthawkapps.lib.android.sdk.chat

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.aead.AeadConfig
import org.junit.rules.ExternalResource
import org.robolectric.RuntimeEnvironment
import java.io.File

/** Storage of its own for each test, with a key that needs no keystore. */
class ChatStorageRule : ExternalResource() {
    private val app: Application
        get() = RuntimeEnvironment.getApplication() as Application

    private lateinit var queueFile: File
    private lateinit var secureFile: File
    internal lateinit var queueStore: DarkfiChatOutgoingQueueStore
        private set

    override fun before() {
        AeadConfig.register()
        val aead =
            KeysetHandle
                .generateNew(KeyTemplates.get("AES256_GCM"))
                .getPrimitive(Aead::class.java)
        ChatHistoryStore.aeadOverride = aead
        File(app.filesDir, "chat_history_v1.enc").delete()

        secureFile = File(app.filesDir, "test_controller_secure_${System.nanoTime()}.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(produceFile = { secureFile })
        DarkfiChatSecureStore.setDataStoreForTesting(dataStore)
        NighthawkContactStore.invalidate()
        ChatDeliveryStore.resetForTesting(app)
        app
            .getSharedPreferences("darkfi_chat_transport", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()

        queueFile = File.createTempFile("darkfi-controller-q-", ".json")
        queueStore = DarkfiChatOutgoingQueueStore(queueFile)
    }

    override fun after() {
        ChatHistoryStore.aeadOverride = null
        DarkfiChatSecureStore.setDataStoreForTesting(null)
        NighthawkContactStore.invalidate()
        ChatDeliveryStore.resetForTesting(app)
        runCatching { queueFile.delete() }
        runCatching { secureFile.delete() }
        runCatching { File(app.filesDir, "chat_history_v1.enc").delete() }
    }
}

package com.nighthawkapps.lib.android.ui.preference

import android.content.Context
import android.util.Log
import com.nighthawkapps.lib.android.preference.AndroidPreferenceProvider
import com.nighthawkapps.lib.android.preference.api.PreferenceProvider
import com.nighthawkapps.lib.android.spackle.SuspendingLazy

object EncryptedPreferenceSingleton {
    private const val PREF_FILENAME = "com.nighthawkapps.lib.android.encrypted"
    private const val TAG = "EncryptedPrefs"

    private val lazy =
        SuspendingLazy<Context, PreferenceProvider> { context ->
            // Emulator-only escape hatch — never newStandard in release.
            val allowPlaintext =
                try {
                    val debug =
                        (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
                    debug &&
                        context
                            .getSharedPreferences("nighthawk_debug", Context.MODE_PRIVATE)
                            .getBoolean("allow_plaintext_prefs", false)
                } catch (_: Exception) {
                    false
                }

            if (allowPlaintext) {
                Log.w(TAG, "DEBUG: using plaintext SharedPreferences (allow_plaintext_prefs)")
                return@SuspendingLazy AndroidPreferenceProvider.newStandard(context, PREF_FILENAME)
            }

            AndroidPreferenceProvider.newEncrypted(context, PREF_FILENAME)
        }

    suspend fun getInstance(context: Context) = lazy.getInstance(context)
}

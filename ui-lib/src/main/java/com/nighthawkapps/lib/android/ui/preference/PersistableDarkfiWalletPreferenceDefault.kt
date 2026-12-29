package com.nighthawkapps.lib.android.ui.preference

import com.nighthawkapps.lib.android.preference.api.PreferenceProvider
import com.nighthawkapps.lib.android.preference.model.entry.PreferenceDefault
import com.nighthawkapps.lib.android.preference.model.entry.PreferenceKey
import com.nighthawkapps.lib.android.sdk.wallet.PersistableDarkfiWallet
import org.json.JSONObject

data class PersistableDarkfiWalletPreferenceDefault(
    override val key: PreferenceKey,
) : PreferenceDefault<PersistableDarkfiWallet?> {
    override suspend fun getValue(preferenceProvider: PreferenceProvider) =
        preferenceProvider.getString(key)?.let { PersistableDarkfiWallet.fromJsonObject(JSONObject(it)) }

    override suspend fun putValue(
        preferenceProvider: PreferenceProvider,
        newValue: PersistableDarkfiWallet?,
    ) = preferenceProvider.putString(key, newValue?.let { PersistableDarkfiWallet.toJsonObject(it).toString() })

    /**
     * With birthday 0 and an empty database the engine starts at the chain tip, as for a wallet that
     * was just created. A recovered wallet would miss every earlier payment. Without a birthday the
     * engine scans the full history.
     */
    suspend fun clearZeroBirthday(preferenceProvider: PreferenceProvider) {
        val wallet = getValue(preferenceProvider)
        if (wallet?.birthdayHeight == 0L) {
            putValue(preferenceProvider, wallet.copy(birthdayHeight = null))
        }
    }
}

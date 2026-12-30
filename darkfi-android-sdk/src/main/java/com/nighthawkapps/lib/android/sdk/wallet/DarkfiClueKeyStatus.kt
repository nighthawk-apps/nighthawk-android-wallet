package com.nighthawkapps.lib.android.sdk.wallet

import com.nighthawkapps.lib.uniffi.blackhawk.ClueKeyStatus

/** Whether senders can find this wallet's UnifOMR v4 clue keys on the server. */
enum class DarkfiClueKeyStatus {
    UNKNOWN,
    REGISTERED,
    DIRECTORY_FULL,
    FAILED;

    companion object {
        fun fromRust(status: ClueKeyStatus): DarkfiClueKeyStatus =
            when (status.name.uppercase().replace("_", "")) {
                "REGISTERED" -> REGISTERED
                "DIRECTORYFULL" -> DIRECTORY_FULL
                "FAILED" -> FAILED
                else -> UNKNOWN
            }
    }
}

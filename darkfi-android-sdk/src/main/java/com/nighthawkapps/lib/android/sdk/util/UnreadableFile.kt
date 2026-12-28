package com.nighthawkapps.lib.android.sdk.util

import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.nighthawkapps.lib.android.spackle.Twig
import java.io.File

/**
 * Copies a file that cannot be decrypted or parsed next to itself, so that the store can start over
 * without destroying what was in it. The first copy stays: it holds the most.
 */
internal fun File.keepUnreadableCopy() {
    val copy = File(parentFile, "$name.unreadable")
    if (!exists() || copy.exists()) return
    runCatching { copyTo(copy) }.onFailure { Twig.warn(it) { "Could not keep a copy of $name" } }
}

/** Starts an encrypted store over when it cannot be read, and keeps the old file. */
internal fun startOverKeeping(file: File): ReplaceFileCorruptionHandler<Preferences> =
    ReplaceFileCorruptionHandler {
        file.keepUnreadableCopy()
        emptyPreferences()
    }

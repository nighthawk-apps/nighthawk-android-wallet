package com.nighthawkapps.lib.android.sdk.util

import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.nighthawkapps.lib.android.spackle.Twig
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Copies a file that cannot be decrypted or parsed next to itself, so that the store can start over
 * without destroying what was in it. The first copy stays: it holds the most.
 */
internal fun File.keepUnreadableCopy() {
    val copy = unreadableCopy()
    if (!exists() || copy.exists()) return
    runCatching { copyWholeTo(copy) }.onFailure { Twig.warn(it) { "Could not keep a copy of $name" } }
}

/**
 * Like [keepUnreadableCopy], but returns only when a copy holds the current bytes, and throws when
 * none can be made. Earlier copies with other bytes stay, and the new one gets a number.
 */
internal fun File.requireUnreadableCopy() {
    val bytes = readBytes()
    val copy =
        generateSequence(1) { it + 1 }
            .map { number -> unreadableCopy(if (number == 1) "" else ".$number") }
            .first { !it.isFile || it.readBytes().contentEquals(bytes) }
    if (!copy.isFile) copyWholeTo(copy)
}

private fun File.unreadableCopy(suffix: String = "") = File(parentFile, "$name.unreadable$suffix")

/** The copy appears under its name only when it is complete and on disk. */
private fun File.copyWholeTo(copy: File) {
    val partial = File(copy.path + ".tmp")
    try {
        FileOutputStream(partial).use { output ->
            output.write(readBytes())
            output.fd.sync()
        }
        if (!partial.renameTo(copy)) throw IOException("Could not keep a copy of $name as ${copy.name}")
    } finally {
        partial.delete()
    }
}

/**
 * Starts an encrypted store over when it cannot be read, and keeps the old file. With [copyRequired]
 * a failed copy is thrown to the reader and the store stays as it is, so a later read tries again.
 */
internal fun startOverKeeping(
    file: File,
    copyRequired: Boolean = false,
): ReplaceFileCorruptionHandler<Preferences> =
    ReplaceFileCorruptionHandler {
        if (copyRequired) file.requireUnreadableCopy() else file.keepUnreadableCopy()
        emptyPreferences()
    }

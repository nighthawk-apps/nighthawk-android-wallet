package com.nighthawkapps.lib.android.sdk.wallet

import android.content.Context
import com.nighthawkapps.lib.android.sdk.uniffi.DarkfiMobileFfiApi
import com.nighthawkapps.lib.android.spackle.Twig
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

/**
 * The way out for a user whose wallet database has lost its password. The old files are archived
 * in the app's private folder, because they may hold DAO and token keys that no seed phrase
 * restores. The archived password is encrypted with the Tink keyset `darkfi_wallet` in the
 * `secure_datastore_keyset` preferences, which a master key in the Android Keystore wraps. Both
 * stay as they are, because without them the archive can never be read.
 *
 * Nothing here runs by itself. The app has to ask the user first.
 */
object DrkWalletRecovery {
    private const val ARCHIVE_DIR = "archive"
    private const val PARTIAL_DIR = "partial"

    /** True when the wallet cannot be opened because its password is lost. False when that is not certain. */
    fun isNeeded(context: Context): Boolean =
        runCatching { DrkWalletPassStore.isPassLost(context) }
            .onFailure { Twig.warn(it) { "Could not check the wallet password" } }
            .getOrDefault(false)

    /**
     * Archives the wallet database, its side files and the unreadable password store, then removes
     * them so that the next open creates a new wallet database from the seed phrase.
     *
     * Nothing is removed before every copy is complete and verified. The database goes last: until
     * then [DrkWalletPassStore.getOrCreate] keeps refusing, so an interrupted reset can be repeated.
     *
     * @param confirmedByUser whether the user has just agreed to this.
     * @param beforeRemoval runs once the archive is complete and before anything is removed. When it
     * throws, the originals stay. The app uses it to make the new database scan the full history.
     * @return the folder with the archived files.
     * @throws IllegalArgumentException without the confirmation.
     * @throws IllegalStateException when the wallet is open or its password is readable.
     * @throws IOException when a file cannot be archived or removed.
     */
    fun archiveAndReset(
        context: Context,
        confirmedByUser: Boolean,
        beforeRemoval: () -> Unit = {},
    ): File {
        require(confirmedByUser) { "The user has not confirmed the wallet recovery" }
        return synchronized(DarkfiMobileFfiApi.openLock) {
            check(DarkfiMobileFfiApi.liveHandle?.uniffiIsDestroyed != false) { "The wallet is open" }
            synchronized(DrkWalletPassStore.accessLock) {
                check(DrkWalletPassStore.isPassLost(context)) { "The wallet needs no recovery" }
                val originals = walletFiles(context)
                val archive = archive(originals, File(DrkWalletPaths.root(context), ARCHIVE_DIR))
                beforeRemoval()
                // The cache holds the scan position. With it a new database would skip the old blocks.
                if (!DrkWalletPaths.cacheDir(context).deleteRecursively()) {
                    throw IOException("Could not clear the wallet cache")
                }
                DrkWalletPaths.ensureDirectories(context)
                originals.forEach { if (!it.delete()) throw IOException("Could not remove ${it.name}") }
                Twig.info { "Archived ${originals.size} wallet files" }
                archive
            }
        }
    }

    /** The database is last, see [archiveAndReset]. */
    private fun walletFiles(context: Context): List<File> {
        val db = DrkWalletPaths.walletDb(context)
        val sideFiles = DrkWalletPaths.root(context).filesStartingWith(db.name) - db
        return sideFiles + DrkWalletPassStore.unreadableCopies(context) + db
    }

    /** An archive gets its number only when it is complete, and never replaces an earlier one. */
    private fun archive(
        originals: List<File>,
        archives: File,
    ): File {
        val partial = File(archives, PARTIAL_DIR)
        try {
            // Left by a copy that was interrupted, so the originals are still there.
            partial.deleteRecursively()
            if (!partial.mkdirs()) throw IOException("Could not create the wallet archive")
            originals.forEach { it.copyVerified(File(partial, it.name)) }
            val archive =
                generateSequence(1) { it + 1 }
                    .map { File(archives, "$it") }
                    .first { !it.exists() }
            if (!partial.renameTo(archive)) throw IOException("Could not finish the wallet archive")
            return archive
        } finally {
            partial.deleteRecursively()
        }
    }

    private fun File.copyVerified(target: File) {
        FileOutputStream(target).use { output ->
            inputStream().use { it.copyTo(output) }
            output.fd.sync()
        }
        if (!sha256().contentEquals(target.sha256())) throw IOException("The copy of $name is not complete")
    }

    private fun File.sha256(): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        forEachBlock { buffer, size -> digest.update(buffer, 0, size) }
        return digest.digest()
    }
}

/** Fails when the folder cannot be listed, so that no file is missed. */
internal fun File.filesStartingWith(prefix: String): List<File> =
    if (exists()) {
        listFiles { file -> file.isFile && file.name.startsWith(prefix) }?.sorted()
            ?: throw IOException("Could not list $name")
    } else {
        emptyList()
    }

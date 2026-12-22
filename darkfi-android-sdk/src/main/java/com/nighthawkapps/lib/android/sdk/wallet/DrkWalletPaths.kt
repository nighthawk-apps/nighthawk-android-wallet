package com.nighthawkapps.lib.android.sdk.wallet

import android.content.Context
import java.io.File

/** App-private paths aligned with upstream **`bin/app/src/plugin/drk.rs`** on Android. */
object DrkWalletPaths {
    private const val ROOT = "drk"
    private const val DB_NAME = "wallet.db"
    private const val ASIDE_PREFIX = "set-aside-"

    fun root(context: Context): File = File(context.applicationContext.filesDir, ROOT)

    fun walletDb(context: Context): File = File(root(context), DB_NAME)

    fun cacheDir(context: Context): File = File(root(context), "cache")

    fun ensureDirectories(context: Context) {
        cacheDir(context).mkdirs()
        root(context).mkdirs()
    }

    /**
     * Moves the turso wallet DB and its sidecars into a new directory beside it, so the next
     * `Drk::new` starts a new DB and re-imports the keys from the mnemonic. The old files are kept:
     * DAO and token keys are in no seed phrase, and a failed open does not prove that the DB is
     * damaged. [restoreWalletDb] puts them back. Returns null when nothing was moved.
     */
    fun setWalletDbAside(context: Context): File? {
        val files = walletDbFiles(context)
        val aside = File(root(context), "$ASIDE_PREFIX${System.currentTimeMillis()}")
        if (files.isEmpty() || !aside.mkdirs()) return null
        val movedAll = files.all { it.renameTo(File(aside, it.name)) }
        if (!movedAll) restoreWalletDb(context, aside)
        return aside.takeIf { movedAll }
    }

    /** Undoes [setWalletDbAside], replacing whatever DB was started meanwhile. */
    fun restoreWalletDb(
        context: Context,
        aside: File,
    ) {
        val kept = aside.listFiles().orEmpty()
        if (kept.any { it.name == DB_NAME }) walletDbFiles(context).forEach { it.delete() }
        kept.forEach { it.renameTo(File(root(context), it.name)) }
        aside.delete()
    }

    /** Empties the kvdb cache, which a rescan fills again. */
    fun clearCache(context: Context) {
        cacheDir(context).deleteRecursively()
        ensureDirectories(context)
    }

    private fun walletDbFiles(context: Context): List<File> =
        root(context)
            .listFiles()
            .orEmpty()
            .filter { it.isFile && it.name.startsWith(DB_NAME) }
}

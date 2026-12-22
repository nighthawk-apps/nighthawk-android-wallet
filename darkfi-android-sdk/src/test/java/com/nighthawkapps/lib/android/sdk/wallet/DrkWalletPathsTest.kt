package com.nighthawkapps.lib.android.sdk.wallet

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class DrkWalletPathsTest {
    private val context: Application
        get() = RuntimeEnvironment.getApplication() as Application

    @Test
    fun paths_liveUnderFilesDir() {
        val root = DrkWalletPaths.root(context)
        val db = DrkWalletPaths.walletDb(context)
        val cache = DrkWalletPaths.cacheDir(context)
        assertTrue(root.absolutePath.contains(context.filesDir.absolutePath))
        assertTrue(db.name == "wallet.db")
        assertTrue(cache.name == "cache")
    }

    @Test
    fun ensureDirectories_createsDrkTree() {
        DrkWalletPaths.ensureDirectories(context)
        assertTrue(DrkWalletPaths.root(context).isDirectory)
        assertTrue(DrkWalletPaths.cacheDir(context).isDirectory)
    }

    @Test
    fun aWalletDbSetAsideKeepsItsFilesAndCanComeBack() {
        DrkWalletPaths.ensureDirectories(context)
        val db = DrkWalletPaths.walletDb(context)
        val wal = File(db.path + "-wal")
        db.writeText("keys")
        wal.writeText("wal")

        val aside = DrkWalletPaths.setWalletDbAside(context)!!

        assertFalse(db.exists())
        assertFalse(wal.exists())
        assertEquals("keys", File(aside, db.name).readText())

        db.writeText("new and empty")
        DrkWalletPaths.restoreWalletDb(context, aside)

        assertEquals("keys", db.readText())
        assertEquals("wal", wal.readText())
        assertFalse(aside.exists())
        db.delete()
        wal.delete()
    }

    @Test
    fun clearCacheEmptiesOnlyTheCache() {
        DrkWalletPaths.ensureDirectories(context)
        val db = DrkWalletPaths.walletDb(context).apply { writeText("keys") }
        File(DrkWalletPaths.cacheDir(context), "lock").writeText("x")

        DrkWalletPaths.clearCache(context)

        assertEquals(0, DrkWalletPaths.cacheDir(context).list()!!.size)
        assertEquals("keys", db.readText())
        db.delete()
    }
}

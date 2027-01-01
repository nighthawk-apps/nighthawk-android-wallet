package com.nighthawkapps.lib.android.ui.screen.scan

import android.net.Uri
import com.nighthawkapps.lib.android.global.DeepLinkUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class ScanQrRouteTest {
    private val sampleDmPubkey = "11111111111111111111111111111111"

    /** A signed-card URI must route to chat, not fail as an invalid DRK address. */
    @Test
    fun classify_routesNighthawkCardUri() {
        val uri = "nighthawk://card?v=2&id=nhid1bob&k=$sampleDmPubkey&sig=AbC-_9"
        val route = ScanQrRoute.classify(uri)
        assertTrue(route is ScanQrRoute.ContactCard)
        assertEquals(uri, (route as ScanQrRoute.ContactCard).uri)
        assertTrue(DeepLinkUtil.isNighthawkCard(Uri.parse(uri)))
    }

    /** An unsigned contact URI must also be accepted by the scan handler. */
    @Test
    fun classify_routesNighthawkContactUri() {
        val uri = "nighthawk://contact?k=$sampleDmPubkey&name=Carol&dr=1"
        val route = ScanQrRoute.classify("  $uri  ")
        assertTrue(route is ScanQrRoute.ContactCard)
        assertEquals(uri, (route as ScanQrRoute.ContactCard).uri)
        assertTrue(DeepLinkUtil.isNighthawkCard(Uri.parse(uri)))
    }

    /** A DarkFi address still fills Send. */
    @Test
    fun classify_routesDarkfiAddressAsPayment() {
        val address = "1".repeat(48)
        val route = ScanQrRoute.classify(address)
        assertTrue(route is ScanQrRoute.Payment)
        assertEquals(address, (route as ScanQrRoute.Payment).address)
        assertNull(route.amountAtomic)
    }

    /** A `drk:` invoice keeps amount and address. */
    @Test
    fun classify_routesDrkInvoiceAsPayment() {
        val address = "1".repeat(48)
        val route = ScanQrRoute.classify("drk:$address?amount=0.001")
        assertTrue(route is ScanQrRoute.Payment)
        val payment = route as ScanQrRoute.Payment
        assertEquals(address, payment.address)
        assertEquals(100_000L, payment.amountAtomic)
    }

    /** Unrelated payloads stay invalid. */
    @Test
    fun classify_rejectsUnrelatedPayload() {
        assertEquals(ScanQrRoute.Invalid, ScanQrRoute.classify("https://example.com"))
        assertEquals(ScanQrRoute.Invalid, ScanQrRoute.classify(""))
        assertFalse(DeepLinkUtil.isNighthawkCard(Uri.parse("https://example.com")))
    }

    /** Prefix matching covers card and contact even when the URI parser is picky. */
    @Test
    fun contactCardUri_acceptsCardAndContactPrefixes() {
        assertEquals(
            "nighthawk://card?k=$sampleDmPubkey",
            ScanQrRoute.contactCardUri("nighthawk://card?k=$sampleDmPubkey"),
        )
        assertEquals(
            "NIGHTHAWK://CONTACT?k=$sampleDmPubkey",
            ScanQrRoute.contactCardUri("NIGHTHAWK://CONTACT?k=$sampleDmPubkey"),
        )
        assertNull(ScanQrRoute.contactCardUri("drk:${"1".repeat(48)}"))
    }

    /** The scan screen must show a loader while the wallet is closed, and route contact URIs. */
    @Test
    fun androidScan_sourceShowsLoaderAndRoutesContactCards() {
        val source =
            listOf(File("src/main"), File("ui-lib/src/main"))
                .first(File::isDirectory)
                .resolve("java/com/nighthawkapps/lib/android/ui/screen/scan/AndroidScan.kt")
                .readText()
        assertTrue(source.contains("CircularProgressIndicator"))
        assertTrue(source.contains("ScanQrRoute.classify"))
        assertTrue(source.contains("onScanContactCard"))
        assertFalse(source.contains("// Display loading indicator"))
    }
}

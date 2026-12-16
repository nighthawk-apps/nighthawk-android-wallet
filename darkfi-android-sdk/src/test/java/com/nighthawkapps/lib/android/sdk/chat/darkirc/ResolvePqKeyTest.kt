package com.nighthawkapps.lib.android.sdk.chat.darkirc

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class ResolvePqKeyTest {
    private val key = ByteArray(ML_KEM_768_PUBLIC_KEY_LEN) { (it % 251).toByte() }

    @Test
    fun absentKeyIsAPlainContact() {
        assertEquals(PqKeyResult.Absent, resolvePqKey(null))
    }

    @Test
    fun validKeyDecodesPaddedOrUnpadded() {
        val padded = Base64.getUrlEncoder().encodeToString(key)
        val unpadded = Base64.getUrlEncoder().withoutPadding().encodeToString(key)
        for (b64 in listOf(padded, unpadded, " $unpadded\n")) {
            val r = resolvePqKey(b64)
            assertTrue(b64, r is PqKeyResult.Valid)
            assertArrayEquals(key, (r as PqKeyResult.Valid).bytes)
        }
    }

    @Test
    fun malformedKeyIsInvalidNotAbsent() {
        // The old decoder turned these into null, which registered the contact without PQ.
        assertEquals(PqKeyResult.Invalid, resolvePqKey("not base64url!!"))
        assertEquals(PqKeyResult.Invalid, resolvePqKey(""))
    }

    @Test
    fun wrongLengthKeyIsInvalid() {
        val short = Base64.getUrlEncoder().encodeToString(key.copyOf(ML_KEM_768_PUBLIC_KEY_LEN - 1))
        val long = Base64.getUrlEncoder().encodeToString(key.copyOf(ML_KEM_768_PUBLIC_KEY_LEN + 1))
        assertEquals(PqKeyResult.Invalid, resolvePqKey(short))
        assertEquals(PqKeyResult.Invalid, resolvePqKey(long))
    }
}

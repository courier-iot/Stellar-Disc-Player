package com.stellapp.disc

import com.stellapp.disc.net.NetGuard
import com.stellapp.disc.swap.SwapPairing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v3.7.0: Swap pairing codes and the network guard. */
class V37Test {

    private val key = ByteArray(32) { it.toByte() }

    @Test
    fun pairingCodeIsTheSameOnBothPhones() {
        val id = SwapPairing.newClientId()
        assertEquals(SwapPairing.code(key, id), SwapPairing.code(key.copyOf(), id))
    }

    @Test
    fun pairingCodeLooksLikeSixDigitsWithASpace() {
        repeat(50) {
            val code = SwapPairing.code(key, SwapPairing.newClientId())
            assertTrue(code, Regex("^\\d{3} \\d{3}$").matches(code))
        }
    }

    @Test
    fun differentPhonesOrSharesGetDifferentCodes() {
        val a = "0".repeat(32)
        val b = "1".repeat(32)
        assertNotEquals(SwapPairing.code(key, a), SwapPairing.code(key, b))
        assertNotEquals(SwapPairing.code(key, a), SwapPairing.code(ByteArray(32), a))
    }

    @Test
    fun onlyWellFormedIdsAreAccepted() {
        assertTrue(SwapPairing.validId(SwapPairing.newClientId()))
        assertFalse(SwapPairing.validId(null))
        assertFalse(SwapPairing.validId("abc"))
        assertFalse(SwapPairing.validId("Z".repeat(32)))
        assertFalse(SwapPairing.validId("0".repeat(32) + "&t=x"))
    }

    @Test
    fun guardAllowsOnlyListedSitesOverHttps() {
        assertTrue(NetGuard.allowed("https://lrclib.net/api/get?track_name=x"))
        assertTrue(NetGuard.allowed("https://api.lyrics.ovh/v1/a/b"))
        assertTrue(NetGuard.allowed("https://api.github.com/repos/courier-iot/Stellar-Disc-Player/releases/latest"))
        assertTrue(NetGuard.allowed("https://LRCLIB.NET/api/search?q=x"))
    }

    @Test
    fun guardBlocksEverythingElse() {
        assertFalse(NetGuard.allowed("http://lrclib.net/api/get"))
        assertFalse(NetGuard.allowed("https://lrclib.net.evil.example/api"))
        assertFalse(NetGuard.allowed("https://evil.example/?u=https://lrclib.net"))
        assertFalse(NetGuard.allowed("https://lrclib.net@evil.example/"))
        assertFalse(NetGuard.allowed("https://user@lrclib.net/"))
        assertFalse(NetGuard.allowed("https://lrclib.net:8443/"))
        assertFalse(NetGuard.allowed("ftp://lrclib.net/"))
        assertFalse(NetGuard.allowed("not a url"))
        assertFalse(NetGuard.allowed("https://github.com.evil.example/"))
    }
}

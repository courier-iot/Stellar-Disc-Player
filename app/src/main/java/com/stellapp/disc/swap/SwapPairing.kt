package com.stellapp.disc.swap

import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Pairing codes: scanning the QR code is no longer enough on its own. Each receiving phone gets a
 * random id, and both phones work out the same 6-digit code from it and the share's key. The
 * sharing phone shows "A phone wants to connect: 482 913" and only lets it in after you tap
 * Allow, so a photo of the QR code can't be used without you seeing it.
 */
object SwapPairing {
    private val idRe = Regex("^[0-9a-f]{32}$")

    /** A fresh id for this phone (one per app run). */
    fun newClientId(): String = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    fun validId(id: String?): Boolean = id != null && idRe.matches(id)

    /** "482 913": the same on both phones for the same key and id. */
    fun code(key: ByteArray, clientId: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        val h = mac.doFinal("stellar-disc-pair:$clientId".toByteArray(Charsets.UTF_8))
        val n = ((h[0].toInt() and 0x7F) shl 24) or ((h[1].toInt() and 0xFF) shl 16) or
            ((h[2].toInt() and 0xFF) shl 8) or (h[3].toInt() and 0xFF)
        val six = "%06d".format(n % 1_000_000)
        return six.substring(0, 3) + " " + six.substring(3)
    }
}

/** A phone that scanned the QR code and is waiting for you to tap Allow. */
data class PairRequest(val clientId: String, val code: String, val address: String)

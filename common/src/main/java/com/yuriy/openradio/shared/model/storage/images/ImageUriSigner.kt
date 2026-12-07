package com.yuriy.openradio.shared.model.storage.images

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Signs image URIs so that only URIs built by this app make the images provider download a URL.
 * The provider is exported (Android Auto and System UI read artwork from it), so any app can call it;
 * without a valid signature it only serves images already in the database.
 *
 * The key lives only in memory: after a restart old URIs stop downloading, and the media session
 * publishes new ones anyway.
 */
class ImageUriSigner(private val key: ByteArray = randomKey()) {

    fun sign(id: String, url: String): String {
        val mac = Mac.getInstance(ALGORITHM)
        mac.init(SecretKeySpec(key, ALGORITHM))
        // Length prefix keeps "ab"+"c" and "a"+"bc" apart.
        val data = "${id.length}:$id$url".toByteArray(Charsets.UTF_8)
        return mac.doFinal(data).joinToString("") { "%02x".format(it) }
    }

    fun isValid(id: String, url: String, signature: String?): Boolean {
        if (signature.isNullOrEmpty()) {
            return false
        }
        return MessageDigest.isEqual(
            sign(id, url).toByteArray(Charsets.US_ASCII),
            signature.toByteArray(Charsets.US_ASCII)
        )
    }

    companion object {
        private const val ALGORITHM = "HmacSHA256"

        private fun randomKey(): ByteArray = ByteArray(32).also { SecureRandom().nextBytes(it) }
    }
}

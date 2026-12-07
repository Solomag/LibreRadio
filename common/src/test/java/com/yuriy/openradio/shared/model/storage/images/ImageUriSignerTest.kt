package com.yuriy.openradio.shared.model.storage.images

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageUriSignerTest {

    private val signer = ImageUriSigner(ByteArray(32) { it.toByte() })

    @Test
    fun ownSignatureIsValid() {
        val sig = signer.sign("station-1", "https://example.com/logo.png")
        assertTrue(signer.isValid("station-1", "https://example.com/logo.png", sig))
    }

    @Test
    fun changedUrlOrIdIsRejected() {
        val sig = signer.sign("station-1", "https://example.com/logo.png")
        assertFalse(signer.isValid("station-1", "https://evil.example/x", sig))
        assertFalse(signer.isValid("station-2", "https://example.com/logo.png", sig))
        assertFalse(signer.isValid("station-1", "/data/data/app/shared_prefs/x.xml", sig))
    }

    @Test
    fun missingSignatureIsRejected() {
        assertFalse(signer.isValid("a", "b", null))
        assertFalse(signer.isValid("a", "b", ""))
    }

    @Test
    fun boundaryBetweenIdAndUrlMatters() {
        val sig = signer.sign("ab", "c")
        assertFalse(signer.isValid("a", "bc", sig))
    }

    @Test
    fun otherKeyIsRejected() {
        val sig = ImageUriSigner().sign("a", "b")
        assertFalse(signer.isValid("a", "b", sig))
    }
}

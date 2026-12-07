package com.yuriy.openradio.shared.model.net

import android.content.SharedPreferences
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.annotation.RequiresApi
import com.yuriy.openradio.shared.utils.AppLogger
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The proxy password in the settings file: encrypted with an Android Keystore key (AES-GCM), never as plain
 * text. The key never leaves the Keystore, so a copy of the file (a backup, another phone) cannot be read:
 * the password is then empty and has to be typed again.
 *
 * A plain password saved by an older version is encrypted on the first read. Android before 6.0 has no
 * Keystore AES keys ([cipher] is null there): the password stays as it was.
 */
class ProxyPasswordStore(private val prefs: Prefs, private val cipher: PasswordCipher?) {

    /**
     * The bits of SharedPreferences the store needs, so tests can use a map.
     */
    interface Prefs {
        fun getString(key: String): String?
        fun edit(block: Editor.() -> Unit)

        interface Editor {
            fun putString(key: String, value: String)
            fun remove(key: String)
        }
    }

    fun read(): String {
        val sealed = prefs.getString(KEY_SEALED)
        if (sealed != null && cipher != null) {
            return try {
                cipher.decrypt(sealed)
            } catch (e: Exception) {
                AppLogger.e("$TAG can't decrypt the proxy password, it has to be typed again", e)
                ""
            }
        }
        val plain = prefs.getString(KEY_PLAIN) ?: return ""
        if (cipher != null) {
            // Saved by an older version: encrypt it now.
            write(plain)
        }
        return plain
    }

    /**
     * Saves [password]; false when it could not be encrypted, and the file then keeps the previous one.
     */
    fun write(password: String): Boolean {
        val sealed = if (cipher != null && password.isNotEmpty()) {
            try {
                cipher.encrypt(password)
            } catch (e: Exception) {
                // Never write plain text where the Keystore should work; leave the file as it is.
                AppLogger.e("$TAG can't encrypt the proxy password, not saved", e)
                return false
            }
        } else {
            null
        }
        prefs.edit {
            remove(KEY_SEALED)
            remove(KEY_PLAIN)
            if (sealed != null) {
                putString(KEY_SEALED, sealed)
            } else if (cipher == null && password.isNotEmpty()) {
                putString(KEY_PLAIN, password)
            }
        }
        return true
    }

    /**
     * AES-GCM with a key [key] gives; the text is hex of the 12-byte IV followed by the ciphertext.
     */
    class PasswordCipher(private val key: () -> SecretKey) {

        fun encrypt(plain: String): String {
            val c = Cipher.getInstance(TRANSFORMATION)
            c.init(Cipher.ENCRYPT_MODE, key())
            return toHex(c.iv + c.doFinal(plain.toByteArray(Charsets.UTF_8)))
        }

        fun decrypt(sealed: String): String {
            val bytes = fromHex(sealed)
            require(bytes.size > IV_SIZE) { "too short" }
            val c = Cipher.getInstance(TRANSFORMATION)
            c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, bytes, 0, IV_SIZE))
            return String(c.doFinal(bytes, IV_SIZE, bytes.size - IV_SIZE), Charsets.UTF_8)
        }

        private fun toHex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

        private fun fromHex(text: String): ByteArray {
            require(text.length % 2 == 0) { "odd length" }
            return ByteArray(text.length / 2) { text.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        }
    }

    companion object {
        private const val TAG = "PPS"
        const val KEY_PLAIN = "password"
        const val KEY_SEALED = "password_sealed"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_SIZE = 12
        private const val TAG_BITS = 128
        private const val KEY_ALIAS = "libre_radio_proxy_password"
        private const val KEYSTORE = "AndroidKeyStore"

        fun of(prefs: SharedPreferences): ProxyPasswordStore {
            val cipher = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                PasswordCipher { keystoreKey() }
            } else {
                null
            }
            return ProxyPasswordStore(wrap(prefs), cipher)
        }

        private fun wrap(prefs: SharedPreferences) = object : Prefs {
            override fun getString(key: String): String? = prefs.getString(key, null)

            override fun edit(block: Prefs.Editor.() -> Unit) {
                val editor = prefs.edit()
                object : Prefs.Editor {
                    override fun putString(key: String, value: String) {
                        editor.putString(key, value)
                    }

                    override fun remove(key: String) {
                        editor.remove(key)
                    }
                }.block()
                // commit: the plain copy must be gone from the file before we go on.
                editor.commit()
            }
        }

        @RequiresApi(Build.VERSION_CODES.M)
        @Synchronized
        private fun keystoreKey(): SecretKey {
            val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
            (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
            generator.init(
                KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            return generator.generateKey()
        }
    }
}

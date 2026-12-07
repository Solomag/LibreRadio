package com.yuriy.openradio.shared.model.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class ProxyPasswordStoreTest {

    private class MapPrefs : ProxyPasswordStore.Prefs {
        val map = HashMap<String, String>()

        override fun getString(key: String): String? = map[key]

        override fun edit(block: ProxyPasswordStore.Prefs.Editor.() -> Unit) {
            object : ProxyPasswordStore.Prefs.Editor {
                override fun putString(key: String, value: String) {
                    map[key] = value
                }

                override fun remove(key: String) {
                    map.remove(key)
                }
            }.block()
        }
    }

    private val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val cipher = ProxyPasswordStore.PasswordCipher { key }

    @Test
    fun savedPasswordIsNotPlainTextAndReadsBack() {
        val prefs = MapPrefs()
        ProxyPasswordStore(prefs, cipher).write("s3cret-пароль")
        assertNull(prefs.map[ProxyPasswordStore.KEY_PLAIN])
        val sealed = prefs.map[ProxyPasswordStore.KEY_SEALED]!!
        assertFalse(sealed.contains("s3cret"))
        // A new store, as after a restart.
        assertEquals("s3cret-пароль", ProxyPasswordStore(prefs, cipher).read())
    }

    @Test
    fun plainPasswordOfOldVersionIsMigrated() {
        val prefs = MapPrefs()
        prefs.map[ProxyPasswordStore.KEY_PLAIN] = "old"
        assertEquals("old", ProxyPasswordStore(prefs, cipher).read())
        assertNull(prefs.map[ProxyPasswordStore.KEY_PLAIN])
        assertTrue(prefs.map.containsKey(ProxyPasswordStore.KEY_SEALED))
        assertEquals("old", ProxyPasswordStore(prefs, cipher).read())
    }

    @Test
    fun emptyPasswordClearsBoth() {
        val prefs = MapPrefs()
        val store = ProxyPasswordStore(prefs, cipher)
        store.write("x")
        store.write("")
        assertTrue(prefs.map.isEmpty())
        assertEquals("", store.read())
    }

    @Test
    fun otherKeyOrDamagedTextGivesEmptyPassword() {
        val prefs = MapPrefs()
        ProxyPasswordStore(prefs, cipher).write("x")
        val otherKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        assertEquals("", ProxyPasswordStore(prefs, ProxyPasswordStore.PasswordCipher { otherKey }).read())
        prefs.map[ProxyPasswordStore.KEY_SEALED] = "zz"
        assertEquals("", ProxyPasswordStore(prefs, cipher).read())
    }

    @Test
    fun withoutKeystoreThePasswordStaysAsBefore() {
        val prefs = MapPrefs()
        val store = ProxyPasswordStore(prefs, null)
        store.write("p")
        assertEquals("p", prefs.map[ProxyPasswordStore.KEY_PLAIN])
        assertEquals("p", store.read())
    }

    @Test
    fun failingKeystoreKeepsTheOldValue() {
        val prefs = MapPrefs()
        prefs.map[ProxyPasswordStore.KEY_PLAIN] = "old"
        val broken = ProxyPasswordStore.PasswordCipher { throw IllegalStateException("no keystore") }
        assertEquals("old", ProxyPasswordStore(prefs, broken).read())
        assertEquals("old", prefs.map[ProxyPasswordStore.KEY_PLAIN])
        assertFalse(ProxyPasswordStore(prefs, broken).write("new"))
        assertEquals("old", prefs.map[ProxyPasswordStore.KEY_PLAIN])
        assertTrue(ProxyPasswordStore(prefs, cipher).write("new"))
    }
}

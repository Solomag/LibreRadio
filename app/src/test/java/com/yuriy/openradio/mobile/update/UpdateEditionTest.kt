package com.yuriy.openradio.mobile.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateEditionTest {

    @Test
    fun editionComesFromTheVersionName() {
        assertEquals(null, UpdateManager.editionOf("15.15.4"))
        assertEquals("legacy", UpdateManager.editionOf("15.15.4-legacy"))
        assertEquals("legacy", UpdateManager.editionOf("15.15.4-legacy-debug"))
        assertEquals("foss", UpdateManager.editionOf("15.15.4-foss"))
        assertEquals("foss", UpdateManager.editionOf("15.15.4-foss-debug"))
        assertEquals(null, UpdateManager.editionOf("15.15.4-debug"))
    }

    @Test
    fun eachEditionTakesOnlyItsOwnApk() {
        val modern = "LibreRadio-15.15.4.apk"
        val legacy = "LibreRadio-15.15.4-legacy.apk"
        val foss = "LibreRadio-15.15.4-foss.apk"
        assertTrue(UpdateManager.isAssetOf(null, modern))
        assertFalse(UpdateManager.isAssetOf(null, legacy))
        assertFalse(UpdateManager.isAssetOf(null, foss))
        assertTrue(UpdateManager.isAssetOf("legacy", legacy))
        assertFalse(UpdateManager.isAssetOf("legacy", modern))
        assertTrue(UpdateManager.isAssetOf("foss", foss))
        assertFalse(UpdateManager.isAssetOf("foss", modern))
    }

    @Test
    fun otherDevicesAndFilesAreSkipped() {
        assertFalse(UpdateManager.isAssetOf(null, "LibreRadioTV-15.15.4.apk"))
        assertFalse(UpdateManager.isAssetOf(null, "LibreRadioAutomotive-15.15.4.apk"))
        assertFalse(UpdateManager.isAssetOf(null, "LibreRadio-15.15.4.apk.sha256"))
    }

    @Test
    fun debugBuildsAreNotUpdated() {
        assertTrue(UpdateManager.isUpdatable("io.github.solomag.libreradio"))
        assertFalse(UpdateManager.isUpdatable("io.github.solomag.libreradio.debug"))
    }
}

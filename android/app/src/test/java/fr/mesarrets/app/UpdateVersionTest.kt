package fr.mesarrets.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateVersionTest {

    @Test
    fun `une release plus récente est détectée`() {
        assertTrue(UpdateVersion.isNewer("v1.6.0", "1.5.1"))
        assertTrue(UpdateVersion.isNewer("v1.10.0", "1.9.9"))
        assertTrue(UpdateVersion.isNewer("v2.0.0", "1.99.99"))
    }

    @Test
    fun `une release identique ou plus ancienne est ignorée`() {
        assertFalse(UpdateVersion.isNewer("v1.5.1", "1.5.1"))
        assertFalse(UpdateVersion.isNewer("v1.5.0", "1.5.1"))
        assertFalse(UpdateVersion.isNewer("v1.9.0", "1.10.0"))
    }

    @Test
    fun `le préfixe v de la version courante est accepté`() {
        assertTrue(UpdateVersion.isNewer("v1.6.0", "v1.5.9"))
    }

    @Test
    fun `les tags non semver sont rejetés`() {
        assertFalse(UpdateVersion.isNewer("latest", "1.5.1"))
        assertFalse(UpdateVersion.isNewer("v1.6", "1.5.1"))
        assertFalse(UpdateVersion.isNewer("v1.6.0-beta", "1.5.1"))
        assertFalse(UpdateVersion.isNewer("v999999999999999999999.0.0", "1.5.1"))
    }

    @Test
    fun `un ecart uniquement sur le numero de patch est detecte`() {
        assertTrue(UpdateVersion.isNewer("v1.2.3", "1.2.0"))
        assertFalse(UpdateVersion.isNewer("v1.2.0", "1.2.3"))
        assertFalse(UpdateVersion.isNewer("v1.2.3", "v1.2.3"))
    }

    @Test
    fun `une version courante invalide est refusee`() {
        assertFalse(UpdateVersion.isNewer("v1.2.3", "not-a-version"))
        assertFalse(UpdateVersion.isNewer("v1.2.3", ""))
        assertFalse(UpdateVersion.isNewer("v1.2.3", "v1.2"))
    }

    @Test
    fun `le nom de asset reste celui de la release standard`() {
        assertEquals("mes-arrets-standard-v1.6.0.apk", UpdateVersion.assetName("v1.6.0"))
        assertNull(UpdateVersion.assetName("main"))
        assertNull(UpdateVersion.assetName("v1.2"))
    }
}

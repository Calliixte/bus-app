package fr.mesarrets.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverWindowGeometryTest {

    @Test
    fun flip7PortraitMatchesMeasuredGeometry() {
        val result = CoverWindowGeometry.compute(
            isSecondaryDisplay = true,
            isFullScreen = true,
            windowLeft = 0,
            windowTop = 0,
            windowRight = 948,
            windowBottom = 1048,
            cutoutLeft = 428,
            cutoutTop = 828,
            cutoutRight = 948,
            cutoutBottom = 1048,
            density = 2.625f
        )

        assertTrue(result.enabled)
        assertEquals(361.14285f, result.windowWidth, 0.001f)
        assertEquals(399.2381f, result.windowHeight, 0.001f)
        assertEquals(163.04762f, result.dockWidth, 0.001f)
        assertEquals(198.09525f, result.cameraWidth, 0.001f)
        assertEquals(83.809525f, result.cameraHeight, 0.001f)
        assertEquals(163.04762f, result.cameraLeft, 0.001f)
        assertEquals(315.42856f, result.cameraTop, 0.001f)
        assertEquals(311.42856f, result.mainContentBottom, 0.001f)
    }

    @Test
    fun convertsWithActualDisplayDensity() {
        val result = CoverWindowGeometry.compute(
            true, true, 0, 0, 948, 1048,
            428, 828, 948, 1048, 3f
        )

        assertTrue(result.enabled)
        assertEquals(316f, result.windowWidth, 0.001f)
        assertEquals(142.66667f, result.dockWidth, 0.001f)
        assertEquals(73.33333f, result.cameraHeight, 0.001f)
    }

    @Test
    fun supportsNonZeroWindowOrigin() {
        val result = CoverWindowGeometry.compute(
            true, true, 20, 30, 968, 1078,
            448, 858, 968, 1078, 2.625f
        )

        assertTrue(result.enabled)
        assertEquals(163.04762f, result.cameraLeft, 0.001f)
        assertEquals(315.42856f, result.cameraTop, 0.001f)
    }

    @Test
    fun rejectsInnerDisplay() {
        val result = CoverWindowGeometry.compute(
            false, true, 0, 0, 948, 1048,
            428, 828, 948, 1048, 2.625f
        )
        assertFalse(result.enabled)
    }

    @Test
    fun rejectsNonFullScreenWindow() {
        val result = CoverWindowGeometry.compute(
            true, false, 0, 0, 948, 1048,
            428, 828, 948, 1048, 2.625f
        )
        assertFalse(result.enabled)
    }

    @Test
    fun rejectsMissingCutout() {
        val result = CoverWindowGeometry.compute(
            true, true, 0, 0, 948, 1048,
            null, null, null, null, 2.625f
        )
        assertFalse(result.enabled)
    }

    @Test
    fun rejectsCutoutNotTouchingBottomRight() {
        val result = CoverWindowGeometry.compute(
            true, true, 0, 0, 948, 1048,
            0, 0, 100, 100, 2.625f
        )
        assertFalse(result.enabled)
    }

    @Test
    fun rejectsInvalidDensity() {
        val result = CoverWindowGeometry.compute(
            true, true, 0, 0, 948, 1048,
            428, 828, 948, 1048, 0f
        )
        assertFalse(result.enabled)
    }
}

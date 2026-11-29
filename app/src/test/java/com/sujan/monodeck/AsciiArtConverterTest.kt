package com.sujan.monodeck

import com.sujan.monodeck.data.AsciiArtStyle
import com.sujan.monodeck.data.AsciiColorMode
import com.sujan.monodeck.render.AsciiArtConverter
import com.sujan.monodeck.render.AsciiWidgetRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AsciiArtConverterTest {

    private fun gradientPixels(w: Int, h: Int): IntArray {
        return IntArray(w * h) { idx ->
            val x = idx % w
            val v = (x * 255) / (w - 1).coerceAtLeast(1)
            (0xFF shl 24) or (v shl 16) or ((v / 2) shl 8) or (255 - v)
        }
    }

    @Test
    fun blockShadeProducesExpectedGridAndColorModes() {
        val pixels = gradientPixels(8, 4)
        val mono = AsciiArtConverter.fromPixels(
            pixels = pixels,
            pixelWidth = 8,
            pixelHeight = 4,
            cols = 6,
            rows = 3,
            style = AsciiArtStyle.BLOCK_SHADE,
            colorMode = AsciiColorMode.MONOCHROME,
            isDarkSurface = true
        )
        assertEquals(3, mono.height)
        assertEquals(6, mono.width)
        assertNull(mono.rows[0][0].argb)

        val colored = AsciiArtConverter.fromPixels(
            pixels = pixels,
            pixelWidth = 8,
            pixelHeight = 4,
            cols = 6,
            rows = 3,
            style = AsciiArtStyle.BLOCK_SHADE,
            colorMode = AsciiColorMode.FULL_COLOR,
            isDarkSurface = true
        )
        assertNotNull(colored.rows[0][0].argb)
    }

    @Test
    fun brailleProducesValidUnicodeBrailleCells() {
        val pixels = gradientPixels(12, 12)
        val grid = AsciiArtConverter.fromPixels(
            pixels = pixels,
            pixelWidth = 12,
            pixelHeight = 12,
            cols = 6,
            rows = 3,
            style = AsciiArtStyle.BRAILLE,
            colorMode = AsciiColorMode.MONOCHROME,
            isDarkSurface = true
        )
        assertEquals(3, grid.height)
        assertEquals(6, grid.width)
        grid.rows.flatten().forEach { cell ->
            assertTrue("Expected Braille glyph, got ${cell.char}", cell.char.code in 0x2800..0x28FF)
        }
    }

    @Test
    fun hiddenStyleReturnsEmptyGrid() {
        val grid = AsciiArtConverter.fromPixels(
            pixels = gradientPixels(4, 4),
            pixelWidth = 4,
            pixelHeight = 4,
            cols = 4,
            rows = 4,
            style = AsciiArtStyle.HIDDEN,
            colorMode = AsciiColorMode.MONOCHROME,
            isDarkSurface = true
        )
        assertEquals(0, grid.height)
    }

    @Test
    fun halfBlockProduces2xVerticalPixelGrid() {
        val pixels = gradientPixels(10, 10)
        val grid = AsciiArtConverter.fromPixelsHalfBlock(
            pixels = pixels,
            pixelWidth = 10,
            pixelHeight = 10,
            cols = 8,
            rows = 4,
            colorMode = AsciiColorMode.FULL_COLOR,
            isDarkSurface = true
        )
        assertEquals(4, grid.height)
        assertEquals(8, grid.width)
        assertNotNull(grid.rows[0][0].topArgb)
        assertNotNull(grid.rows[0][0].bottomArgb)
    }

    @Test
    fun progressBarAndDurationFormatCleanly() {
        assertEquals("[█████░░░░░]", AsciiWidgetRenderer.buildAsciiProgressBar(0.5f, 10))
        assertEquals("[█████░░░░░]", AsciiWidgetRenderer.buildAsciiProgressBar(0.5f, 10, com.sujan.monodeck.data.ProgressBarStyle.BLOCKS))
        assertEquals("[━━━━━─────]", AsciiWidgetRenderer.buildAsciiProgressBar(0.5f, 10, com.sujan.monodeck.data.ProgressBarStyle.THIN_LINE))
        assertEquals("[====>-----]", AsciiWidgetRenderer.buildAsciiProgressBar(0.5f, 10, com.sujan.monodeck.data.ProgressBarStyle.CLI_ARROW))
        assertEquals("[●●●●●○○○○○]", AsciiWidgetRenderer.buildAsciiProgressBar(0.5f, 10, com.sujan.monodeck.data.ProgressBarStyle.DOTS))
        assertEquals("[██████████]", AsciiWidgetRenderer.buildAsciiProgressBar(1.2f, 10))
        assertEquals("02:14", AsciiWidgetRenderer.formatDuration(134_000L))
        assertEquals("42:50:52", AsciiWidgetRenderer.formatDuration(154_252_000L))
        assertEquals("-01:46", AsciiWidgetRenderer.formatTimeDisplay(134_000L, 240_000L, com.sujan.monodeck.data.TimeDisplayMode.REMAINING))
        assertEquals("56%", AsciiWidgetRenderer.formatTimeDisplay(134_000L, 240_000L, com.sujan.monodeck.data.TimeDisplayMode.PERCENT))
        val cfg = com.sujan.monodeck.data.DeckConfig(smartAudiobookMode = true)
        assertEquals("·1.6x", AsciiWidgetRenderer.formatSpeedBadge(1.6f, cfg))
        assertEquals("·1.25x", AsciiWidgetRenderer.formatSpeedBadge(1.25f, cfg))
        assertEquals("·2x", AsciiWidgetRenderer.formatSpeedBadge(2.0f, cfg))
        assertEquals("", AsciiWidgetRenderer.formatSpeedBadge(1.0f, cfg))
    }
}

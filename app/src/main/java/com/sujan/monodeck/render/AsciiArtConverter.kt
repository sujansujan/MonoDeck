package com.sujan.monodeck.render

import android.graphics.Bitmap
import com.sujan.monodeck.data.AsciiArtStyle
import com.sujan.monodeck.data.AsciiColorMode
import kotlin.math.roundToInt

data class AsciiCell(
    val char: Char,
    val argb: Int? = null,
    val intensity: Float = 1f
)

data class AsciiGrid(
    val rows: List<List<AsciiCell>>
) {
    val height: Int get() = rows.size
    val width: Int get() = rows.firstOrNull()?.size ?: 0
}

object AsciiArtConverter {

    private val BLOCK_RAMP = charArrayOf(' ', '·', '░', '▒', '▓', '█')
    private val CLASSIC_RAMP = charArrayOf(' ', '.', ':', '-', '=', '+', '*', '#', '%', '@')

    // Braille dot bit mapping for a 2x4 cell (col 0..1, row 0..3)
    private val BRAILLE_BITS = arrayOf(
        intArrayOf(0x01, 0x08),
        intArrayOf(0x02, 0x10),
        intArrayOf(0x04, 0x20),
        intArrayOf(0x40, 0x80)
    )

    fun fromBitmap(
        bitmap: Bitmap?,
        cols: Int,
        rows: Int,
        style: AsciiArtStyle,
        colorMode: AsciiColorMode,
        isDarkSurface: Boolean
    ): AsciiGrid {
        if (style == AsciiArtStyle.HIDDEN || cols <= 0 || rows <= 0) {
            return AsciiGrid(emptyList())
        }
        if (bitmap == null) {
            return fallbackEmblem(cols, rows, style)
        }

        val targetW = if (style == AsciiArtStyle.BRAILLE) cols * 2 else cols
        val targetH = if (style == AsciiArtStyle.BRAILLE) rows * 4 else rows

        val scaled = runCatching { Bitmap.createScaledBitmap(bitmap, targetW, targetH, true) }.getOrNull()
            ?: return fallbackEmblem(cols, rows, style)

        val pixels = IntArray(targetW * targetH)
        scaled.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
        if (scaled !== bitmap) scaled.recycle()

        return fromPixels(
            pixels = pixels,
            pixelWidth = targetW,
            pixelHeight = targetH,
            cols = cols,
            rows = rows,
            style = style,
            colorMode = colorMode,
            isDarkSurface = isDarkSurface
        )
    }

    /**
     * Pure JVM-testable converter from an ARGB pixel buffer to an [AsciiGrid].
     */
    fun fromPixels(
        pixels: IntArray,
        pixelWidth: Int,
        pixelHeight: Int,
        cols: Int,
        rows: Int,
        style: AsciiArtStyle,
        colorMode: AsciiColorMode,
        isDarkSurface: Boolean
    ): AsciiGrid {
        if (style == AsciiArtStyle.HIDDEN || cols <= 0 || rows <= 0 || pixelWidth <= 0 || pixelHeight <= 0) {
            return AsciiGrid(emptyList())
        }

        return when (style) {
            AsciiArtStyle.BLOCK_SHADE -> renderRamp(
                pixels, pixelWidth, pixelHeight, cols, rows, BLOCK_RAMP, colorMode, isDarkSurface
            )
            AsciiArtStyle.CLASSIC_ASCII -> renderRamp(
                pixels, pixelWidth, pixelHeight, cols, rows, CLASSIC_RAMP, colorMode, isDarkSurface
            )
            AsciiArtStyle.BRAILLE -> renderBraille(
                pixels, pixelWidth, pixelHeight, cols, rows, colorMode, isDarkSurface
            )
            AsciiArtStyle.HIDDEN -> AsciiGrid(emptyList())
        }
    }

    private fun renderRamp(
        pixels: IntArray,
        pixelWidth: Int,
        pixelHeight: Int,
        cols: Int,
        rows: Int,
        ramp: CharArray,
        colorMode: AsciiColorMode,
        isDarkSurface: Boolean
    ): AsciiGrid {
        val outRows = ArrayList<List<AsciiCell>>(rows)
        for (r in 0 until rows) {
            val py = ((r + 0.5f) * pixelHeight / rows).toInt().coerceIn(0, pixelHeight - 1)
            val line = ArrayList<AsciiCell>(cols)
            for (c in 0 until cols) {
                val px = ((c + 0.5f) * pixelWidth / cols).toInt().coerceIn(0, pixelWidth - 1)
                val argb = pixels[py * pixelWidth + px]
                val lum = luminance(argb)
                // On dark surfaces, bright art pixels get dense glyphs; on light surfaces, dark pixels get dense glyphs
                val density = if (isDarkSurface) lum else (1f - lum)
                val idx = (density * (ramp.size - 1)).roundToInt().coerceIn(0, ramp.size - 1)
                val boostedColor = if (colorMode == AsciiColorMode.FULL_COLOR) {
                    boostForSurface(argb, isDarkSurface)
                } else {
                    null
                }
                line.add(
                    AsciiCell(
                        char = ramp[idx],
                        argb = boostedColor,
                        intensity = density.coerceIn(0.25f, 1f)
                    )
                )
            }
            outRows.add(line)
        }
        return AsciiGrid(outRows)
    }

    private fun renderBraille(
        pixels: IntArray,
        pixelWidth: Int,
        pixelHeight: Int,
        cols: Int,
        rows: Int,
        colorMode: AsciiColorMode,
        isDarkSurface: Boolean
    ): AsciiGrid {
        // Compute average luminance threshold so Braille dots preserve contrast well
        var sumLum = 0f
        for (p in pixels) sumLum += luminance(p)
        val threshold = (sumLum / pixels.size.coerceAtLeast(1)).coerceIn(0.25f, 0.72f)

        val outRows = ArrayList<List<AsciiCell>>(rows)
        for (r in 0 until rows) {
            val line = ArrayList<AsciiCell>(cols)
            for (c in 0 until cols) {
                var mask = 0
                var rAcc = 0
                var gAcc = 0
                var bAcc = 0
                var count = 0
                var lumAcc = 0f

                for (dy in 0 until 4) {
                    val py = (((r * 4 + dy) + 0.5f) * pixelHeight / (rows * 4)).toInt().coerceIn(0, pixelHeight - 1)
                    for (dx in 0 until 2) {
                        val px = (((c * 2 + dx) + 0.5f) * pixelWidth / (cols * 2)).toInt().coerceIn(0, pixelWidth - 1)
                        val argb = pixels[py * pixelWidth + px]
                        val lum = luminance(argb)
                        lumAcc += lum
                        rAcc += (argb shr 16) and 0xFF
                        gAcc += (argb shr 8) and 0xFF
                        bAcc += argb and 0xFF
                        count++

                        val dotOn = if (isDarkSurface) lum >= threshold else lum <= threshold
                        if (dotOn) {
                            mask = mask or BRAILLE_BITS[dy][dx]
                        }
                    }
                }

                // Avoid completely blank Braille cells by leaving a subtle single dot if avg intensity > 0.15
                if (mask == 0) {
                    mask = 0x04
                }

                val avgColor = if (colorMode == AsciiColorMode.FULL_COLOR && count > 0) {
                    val raw = (0xFF shl 24) or ((rAcc / count) shl 16) or ((gAcc / count) shl 8) or (bAcc / count)
                    boostForSurface(raw, isDarkSurface)
                } else {
                    null
                }
                val avgDensity = if (count > 0) {
                    val avgLum = lumAcc / count
                    if (isDarkSurface) avgLum else (1f - avgLum)
                } else 0.7f

                line.add(
                    AsciiCell(
                        char = (0x2800 + mask).toChar(),
                        argb = avgColor,
                        intensity = avgDensity.coerceIn(0.35f, 1f)
                    )
                )
            }
            outRows.add(line)
        }
        return AsciiGrid(outRows)
    }

    fun fallbackEmblem(cols: Int, rows: Int, style: AsciiArtStyle): AsciiGrid {
        val pattern = when {
            rows <= 2 -> listOf(
                "░▓▒░",
                "▓♪░▓"
            )
            style == AsciiArtStyle.CLASSIC_ASCII -> listOf(
                "+----+",
                "| ## |",
                "| ♪♪ |",
                "+----+"
            )
            style == AsciiArtStyle.BRAILLE -> listOf(
                "⣿⣶⣤⣶⣿",
                "⣿⡏♪⢹⣿",
                "⣿⣷⣤⣾⣿"
            )
            else -> listOf(
                "░▒▓▒░",
                "▒▓♪▓▒",
                "░▒▓▒░"
            )
        }

        val out = ArrayList<List<AsciiCell>>(rows)
        for (r in 0 until rows) {
            val srcRow = pattern[r * pattern.size / rows]
            val line = ArrayList<AsciiCell>(cols)
            for (c in 0 until cols) {
                val ch = srcRow[c * srcRow.length / cols]
                line.add(AsciiCell(char = ch, argb = null, intensity = 0.85f))
            }
            out.add(line)
        }
        return AsciiGrid(out)
    }

    fun luminance(argb: Int): Float {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        return (0.299f * r + 0.587f * g + 0.114f * b).coerceIn(0f, 1f)
    }

    private fun boostForSurface(argb: Int, isDarkSurface: Boolean): Int {
        var r = (argb shr 16) and 0xFF
        var g = (argb shr 8) and 0xFF
        var b = argb and 0xFF
        val lum = luminance(argb)

        if (isDarkSurface && lum < 0.28f) {
            // Lift dark album colors gently so full-color ASCII stays visible on dark Material surfaces
            val lift = ((0.30f - lum) * 210f).toInt()
            r = (r + lift).coerceAtMost(255)
            g = (g + lift).coerceAtMost(255)
            b = (b + lift).coerceAtMost(255)
        } else if (!isDarkSurface && lum > 0.78f) {
            val drop = ((lum - 0.74f) * 200f).toInt()
            r = (r - drop).coerceAtLeast(0)
            g = (g - drop).coerceAtLeast(0)
            b = (b - drop).coerceAtLeast(0)
        }
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}

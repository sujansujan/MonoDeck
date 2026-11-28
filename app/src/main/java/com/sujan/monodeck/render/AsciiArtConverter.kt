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

data class HalfBlockCell(
    val topArgb: Int?,
    val bottomArgb: Int?,
    val topIntensity: Float,
    val bottomIntensity: Float
)

data class HalfBlockGrid(
    val rows: List<List<HalfBlockCell>>
) {
    val height: Int get() = rows.size
    val width: Int get() = rows.firstOrNull()?.size ?: 0
}

object AsciiArtConverter {

    private val BLOCK_RAMP = charArrayOf(' ', '·', '░', '▒', '▓', '█')
    private val CLASSIC_RAMP = charArrayOf(' ', '.', ',', ':', ';', '-', '=', '+', '*', '#', '%', '@')

    // Braille dot bit mapping for a 2x4 cell (col 0..1, row 0..3)
    private val BRAILLE_BITS = arrayOf(
        intArrayOf(0x01, 0x08),
        intArrayOf(0x02, 0x10),
        intArrayOf(0x04, 0x20),
        intArrayOf(0x40, 0x80)
    )

    private data class CacheKey(
        val bitmapId: Int,
        val bitmapW: Int,
        val bitmapH: Int,
        val cols: Int,
        val rows: Int,
        val style: AsciiArtStyle,
        val colorMode: AsciiColorMode,
        val isDark: Boolean
    )

    private val gridCache = LinkedHashMap<CacheKey, AsciiGrid>(8, 0.75f, true)
    private val halfBlockCache = LinkedHashMap<CacheKey, HalfBlockGrid>(8, 0.75f, true)

    fun fromBitmapHalfBlock(
        bitmap: Bitmap?,
        cols: Int,
        rows: Int,
        colorMode: AsciiColorMode,
        isDarkSurface: Boolean
    ): HalfBlockGrid {
        if (bitmap == null || cols <= 0 || rows <= 0) {
            return HalfBlockGrid(emptyList())
        }
        val key = CacheKey(
            bitmapId = System.identityHashCode(bitmap),
            bitmapW = bitmap.width,
            bitmapH = bitmap.height,
            cols = cols,
            rows = rows,
            style = AsciiArtStyle.HALF_BLOCK,
            colorMode = colorMode,
            isDark = isDarkSurface
        )
        synchronized(halfBlockCache) {
            halfBlockCache[key]?.let { return it }
        }

        val targetW = cols
        val targetH = rows * 2
        val scaled = runCatching { Bitmap.createScaledBitmap(bitmap, targetW, targetH, true) }.getOrNull()
            ?: return HalfBlockGrid(emptyList())

        val pixels = IntArray(targetW * targetH)
        scaled.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
        if (scaled !== bitmap) scaled.recycle()

        val result = fromPixelsHalfBlock(pixels, targetW, targetH, cols, rows, colorMode, isDarkSurface)
        synchronized(halfBlockCache) {
            halfBlockCache[key] = result
            if (halfBlockCache.size > 6) {
                halfBlockCache.keys.firstOrNull()?.let { halfBlockCache.remove(it) }
            }
        }
        return result
    }

    fun fromPixelsHalfBlock(
        pixels: IntArray,
        pixelWidth: Int,
        pixelHeight: Int,
        cols: Int,
        rows: Int,
        colorMode: AsciiColorMode,
        isDarkSurface: Boolean
    ): HalfBlockGrid {
        if (cols <= 0 || rows <= 0 || pixelWidth <= 0 || pixelHeight <= 0) {
            return HalfBlockGrid(emptyList())
        }
        var minLum = 1f
        var maxLum = 0f
        for (p in pixels) {
            val l = luminance(p)
            if (l < minLum) minLum = l
            if (l > maxLum) maxLum = l
        }
        val span = (maxLum - minLum).coerceAtLeast(0.25f)

        val outRows = ArrayList<List<HalfBlockCell>>(rows)
        for (r in 0 until rows) {
            val pyTop = (((r * 2) + 0.5f) * pixelHeight / (rows * 2)).toInt().coerceIn(0, pixelHeight - 1)
            val pyBot = (((r * 2 + 1) + 0.5f) * pixelHeight / (rows * 2)).toInt().coerceIn(0, pixelHeight - 1)
            val line = ArrayList<HalfBlockCell>(cols)
            for (c in 0 until cols) {
                val px = ((c + 0.5f) * pixelWidth / cols).toInt().coerceIn(0, pixelWidth - 1)
                val topPx = pixels[pyTop * pixelWidth + px]
                val botPx = pixels[pyBot * pixelWidth + px]
                val topNorm = ((luminance(topPx) - minLum) / span).coerceIn(0f, 1f)
                val botNorm = ((luminance(botPx) - minLum) / span).coerceIn(0f, 1f)
                val topDens = if (isDarkSurface) topNorm else (1f - topNorm)
                val botDens = if (isDarkSurface) botNorm else (1f - botNorm)
                val topCol = if (colorMode == AsciiColorMode.FULL_COLOR) boostForSurface(topPx, isDarkSurface) else null
                val botCol = if (colorMode == AsciiColorMode.FULL_COLOR) boostForSurface(botPx, isDarkSurface) else null
                line.add(HalfBlockCell(topCol, botCol, topDens, botDens))
            }
            outRows.add(line)
        }
        return HalfBlockGrid(outRows)
    }

    fun fromBitmap(
        bitmap: Bitmap?,
        cols: Int,
        rows: Int,
        style: AsciiArtStyle,
        colorMode: AsciiColorMode,
        isDarkSurface: Boolean
    ): AsciiGrid {
        if (style == AsciiArtStyle.HIDDEN ||
            style == AsciiArtStyle.ACTUAL_THUMBNAIL ||
            style == AsciiArtStyle.HALF_BLOCK ||
            cols <= 0 || rows <= 0
        ) {
            return AsciiGrid(emptyList())
        }
        if (bitmap == null) {
            return fallbackEmblem(cols, rows, style)
        }

        val key = CacheKey(
            bitmapId = System.identityHashCode(bitmap),
            bitmapW = bitmap.width,
            bitmapH = bitmap.height,
            cols = cols,
            rows = rows,
            style = style,
            colorMode = colorMode,
            isDark = isDarkSurface
        )
        synchronized(gridCache) {
            gridCache[key]?.let { return it }
        }

        val targetW = if (style == AsciiArtStyle.BRAILLE) cols * 2 else cols
        val targetH = if (style == AsciiArtStyle.BRAILLE) rows * 4 else rows

        val scaled = runCatching { Bitmap.createScaledBitmap(bitmap, targetW, targetH, true) }.getOrNull()
            ?: return fallbackEmblem(cols, rows, style)

        val pixels = IntArray(targetW * targetH)
        scaled.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
        if (scaled !== bitmap) scaled.recycle()

        val result = fromPixels(
            pixels = pixels,
            pixelWidth = targetW,
            pixelHeight = targetH,
            cols = cols,
            rows = rows,
            style = style,
            colorMode = colorMode,
            isDarkSurface = isDarkSurface
        )

        synchronized(gridCache) {
            gridCache[key] = result
            if (gridCache.size > 6) {
                val oldest = gridCache.keys.firstOrNull()
                if (oldest != null) gridCache.remove(oldest)
            }
        }
        return result
    }

    /**
     * Pure JVM-testable converter from an ARGB pixel buffer to an [AsciiGrid].
     * Uses auto-contrast luminance normalization so fine album art details stand out clearly.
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
            AsciiArtStyle.HALF_BLOCK,
            AsciiArtStyle.ACTUAL_THUMBNAIL,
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
        // Auto-contrast stretch (5th..95th percentile approximation via min/max clamped span)
        var minLum = 1f
        var maxLum = 0f
        for (p in pixels) {
            val l = luminance(p)
            if (l < minLum) minLum = l
            if (l > maxLum) maxLum = l
        }
        val span = (maxLum - minLum).coerceAtLeast(0.28f)

        val outRows = ArrayList<List<AsciiCell>>(rows)
        for (r in 0 until rows) {
            val py = ((r + 0.5f) * pixelHeight / rows).toInt().coerceIn(0, pixelHeight - 1)
            val line = ArrayList<AsciiCell>(cols)
            for (c in 0 until cols) {
                val px = ((c + 0.5f) * pixelWidth / cols).toInt().coerceIn(0, pixelWidth - 1)
                val argb = pixels[py * pixelWidth + px]
                val normLum = ((luminance(argb) - minLum) / span).coerceIn(0f, 1f)
                val density = if (isDarkSurface) normLum else (1f - normLum)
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
                        intensity = density.coerceIn(0.22f, 1f)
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
        var minLum = 1f
        var maxLum = 0f
        var sumLum = 0f
        for (p in pixels) {
            val l = luminance(p)
            sumLum += l
            if (l < minLum) minLum = l
            if (l > maxLum) maxLum = l
        }
        val span = (maxLum - minLum).coerceAtLeast(0.28f)
        val globalMean = (((sumLum / pixels.size.coerceAtLeast(1)) - minLum) / span).coerceIn(0.32f, 0.68f)

        // Subtle ordered 2x2 Bayer dither matrix so gradients render with crisp, recognizable detail
        val dither = arrayOf(
            floatArrayOf(-0.08f, 0.06f),
            floatArrayOf(0.08f, -0.06f)
        )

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
                        val normLum = ((luminance(argb) - minLum) / span).coerceIn(0f, 1f)
                        lumAcc += normLum
                        rAcc += (argb shr 16) and 0xFF
                        gAcc += (argb shr 8) and 0xFF
                        bAcc += argb and 0xFF
                        count++

                        val threshold = (globalMean + dither[dy and 1][dx and 1]).coerceIn(0.18f, 0.82f)
                        val dotOn = if (isDarkSurface) normLum >= threshold else normLum <= threshold
                        if (dotOn) {
                            mask = mask or BRAILLE_BITS[dy][dx]
                        }
                    }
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
                        intensity = avgDensity.coerceIn(0.32f, 1f)
                    )
                )
            }
            outRows.add(line)
        }
        return AsciiGrid(outRows)
    }

    fun fallbackEmblem(cols: Int, rows: Int, style: AsciiArtStyle): AsciiGrid {
        val pattern = when {
            rows <= 3 -> listOf(
                "░▒▓▒░",
                "▒▓♪▓▒",
                "░▒▓▒░"
            )
            style == AsciiArtStyle.CLASSIC_ASCII -> listOf(
                "+--------+",
                "| .::::. |",
                "| ::##:: |",
                "| ::♪#:: |",
                "| '::::' |",
                "+--------+"
            )
            style == AsciiArtStyle.BRAILLE -> listOf(
                "⣀⣤⣶⣿⣿⣶⣤⣀",
                "⣴⣿⣿⣿⣿⣿⣿⣦",
                "⣿⣿⡿⠛⠛⢿⣿⣿",
                "⣿⣿⡇ ♪  ⢸⣿⣿",
                "⣿⣿⣷⣤⣤⣾⣿⣿",
                "⠙⠻⢿⣿⣿⡿⠟⠋"
            )
            else -> listOf(
                "░░▒▒▓▓▓▓▒▒░░",
                "░▒▒▓▓██▓▓▒▒░",
                "▒▒▓██░░██▓▒▒",
                "▒▒▓██♪░██▓▒▒",
                "░▒▒▓▓██▓▓▒▒░",
                "░░▒▒▓▓▓▓▒▒░░"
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

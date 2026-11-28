package com.sujan.monodeck.render

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import androidx.core.graphics.ColorUtils
import com.sujan.monodeck.data.BackgroundStyle
import com.sujan.monodeck.data.ColorSource
import com.sujan.monodeck.data.DeckConfig
import com.sujan.monodeck.data.ThemeMode

data class DeckPalette(
    val isDark: Boolean,
    val background: Int,
    val border: Int,
    val accent: Int,
    val secondaryAccent: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val controlHighlightBg: Int,
    val shadowColor: Int
)

object ThemePaletteResolver {

    fun resolve(
        context: Context,
        config: DeckConfig,
        albumArt: Bitmap? = null
    ): DeckPalette {
        val isDark = when (config.themeMode) {
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
            ThemeMode.SYSTEM -> {
                val nightFlags = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                nightFlags == Configuration.UI_MODE_NIGHT_YES
            }
        }

        val base = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            resolveMaterialYou(context, isDark)
        } else {
            resolveFallbackMaterial3(isDark)
        }

        val accentColor = if (config.colorSource == ColorSource.ALBUM_ACCENT && albumArt != null) {
            extractReadableAccent(albumArt, isDark) ?: base.accent
        } else {
            base.accent
        }

        val bgAlpha = config.backgroundStyle.alpha
        val finalBg = if (bgAlpha == 0) {
            Color.TRANSPARENT
        } else {
            ColorUtils.setAlphaComponent(base.background, bgAlpha)
        }

        val borderColor = if (config.backgroundStyle == BackgroundStyle.TRANSPARENT) {
            accentColor
        } else {
            ColorUtils.blendARGB(base.border, accentColor, 0.45f)
        }

        val controlBg = if (config.backgroundStyle == BackgroundStyle.TRANSPARENT) {
            ColorUtils.setAlphaComponent(accentColor, if (isDark) 42 else 34)
        } else {
            ColorUtils.setAlphaComponent(accentColor, if (isDark) 36 else 28)
        }

        // Subtle text shadow when transparent over arbitrary wallpapers
        val shadow = if (config.backgroundStyle == BackgroundStyle.TRANSPARENT) {
            if (isDark) Color.argb(165, 0, 0, 0) else Color.argb(110, 255, 255, 255)
        } else {
            Color.TRANSPARENT
        }

        return base.copy(
            background = finalBg,
            border = borderColor,
            accent = accentColor,
            controlHighlightBg = controlBg,
            shadowColor = shadow
        )
    }

    private fun resolveMaterialYou(context: Context, isDark: Boolean): DeckPalette {
        return if (isDark) {
            DeckPalette(
                isDark = true,
                background = context.getColor(android.R.color.system_neutral1_900),
                border = context.getColor(android.R.color.system_accent1_200),
                accent = context.getColor(android.R.color.system_accent1_200),
                secondaryAccent = context.getColor(android.R.color.system_accent2_200),
                textPrimary = context.getColor(android.R.color.system_neutral1_50),
                textSecondary = context.getColor(android.R.color.system_neutral2_200),
                controlHighlightBg = Color.TRANSPARENT,
                shadowColor = Color.TRANSPARENT
            )
        } else {
            DeckPalette(
                isDark = false,
                background = context.getColor(android.R.color.system_neutral1_50),
                border = context.getColor(android.R.color.system_accent1_600),
                accent = context.getColor(android.R.color.system_accent1_600),
                secondaryAccent = context.getColor(android.R.color.system_accent2_600),
                textPrimary = context.getColor(android.R.color.system_neutral1_900),
                textSecondary = context.getColor(android.R.color.system_neutral2_600),
                controlHighlightBg = Color.TRANSPARENT,
                shadowColor = Color.TRANSPARENT
            )
        }
    }

    private fun resolveFallbackMaterial3(isDark: Boolean): DeckPalette {
        return if (isDark) {
            DeckPalette(
                isDark = true,
                background = Color.parseColor("#1D1B20"),
                border = Color.parseColor("#D0BCFF"),
                accent = Color.parseColor("#D0BCFF"),
                secondaryAccent = Color.parseColor("#CCC2DC"),
                textPrimary = Color.parseColor("#E6E0E9"),
                textSecondary = Color.parseColor("#CAC4D0"),
                controlHighlightBg = Color.TRANSPARENT,
                shadowColor = Color.TRANSPARENT
            )
        } else {
            DeckPalette(
                isDark = false,
                background = Color.parseColor("#FEF7FF"),
                border = Color.parseColor("#6750A4"),
                accent = Color.parseColor("#6750A4"),
                secondaryAccent = Color.parseColor("#625B71"),
                textPrimary = Color.parseColor("#1D1B20"),
                textSecondary = Color.parseColor("#49454F"),
                controlHighlightBg = Color.TRANSPARENT,
                shadowColor = Color.TRANSPARENT
            )
        }
    }

    private fun extractReadableAccent(bitmap: Bitmap, isDark: Boolean): Int? {
        val sample = runCatching { Bitmap.createScaledBitmap(bitmap, 16, 16, true) }.getOrNull() ?: return null
        val hsv = FloatArray(3)
        var bestScore = -1f
        var bestColor: Int? = null

        for (y in 0 until sample.height) {
            for (x in 0 until sample.width) {
                val pixel = sample.getPixel(x, y)
                if (Color.alpha(pixel) < 128) continue
                Color.colorToHSV(pixel, hsv)
                val sat = hsv[1]
                val value = hsv[2]
                // Prefer colorful, non-black/non-white pixels
                val score = sat * 1.6f + (1f - kotlin.math.abs(value - 0.6f))
                if (score > bestScore && sat > 0.18f && value > 0.15f) {
                    bestScore = score
                    bestColor = pixel
                }
            }
        }
        if (sample !== bitmap) sample.recycle()

        val raw = bestColor ?: return null
        Color.colorToHSV(raw, hsv)
        if (isDark) {
            hsv[1] = hsv[1].coerceIn(0.32f, 0.78f)
            hsv[2] = hsv[2].coerceIn(0.76f, 0.96f)
        } else {
            hsv[1] = hsv[1].coerceIn(0.45f, 0.85f)
            hsv[2] = hsv[2].coerceIn(0.32f, 0.56f)
        }
        return Color.HSVToColor(hsv)
    }
}

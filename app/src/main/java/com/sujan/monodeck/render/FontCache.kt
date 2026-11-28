package com.sujan.monodeck.render

import android.content.Context
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import com.sujan.monodeck.R
import com.sujan.monodeck.data.WidgetFont

object FontCache {
    private val cache = HashMap<WidgetFont, Typeface>()

    fun get(context: Context, font: WidgetFont): Typeface {
        synchronized(cache) {
            cache[font]?.let { return it }
        }
        val resId = when (font) {
            WidgetFont.SYSTEM_MONO -> return Typeface.MONOSPACE
            WidgetFont.JETBRAINS_MONO -> R.font.jetbrains_mono
            WidgetFont.IBM_PLEX_MONO -> R.font.ibm_plex_mono
            WidgetFont.VT323_PIXEL -> R.font.vt323_pixel
        }
        val loaded = runCatching { ResourcesCompat.getFont(context, resId) }.getOrNull() ?: Typeface.MONOSPACE
        synchronized(cache) {
            cache[font] = loaded
        }
        return loaded
    }

    /**
     * VT323 lacks some Unicode box-drawing/Braille glyphs, so borders & Braille art use
     * JetBrains Mono / system monospace for guaranteed alignment while text uses VT323.
     */
    fun getFrameFont(context: Context, font: WidgetFont): Typeface {
        return if (font == WidgetFont.VT323_PIXEL) {
            get(context, WidgetFont.JETBRAINS_MONO)
        } else {
            get(context, font)
        }
    }

    fun textScaleFactor(font: WidgetFont): Float {
        return if (font == WidgetFont.VT323_PIXEL) 1.18f else 1.0f
    }
}

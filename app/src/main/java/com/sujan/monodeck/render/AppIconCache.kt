package com.sujan.monodeck.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build

object AppIconCache {
    private val cache = LinkedHashMap<String, Bitmap>(16, 0.75f, true)

    fun getIconBitmap(context: Context, packageName: String, sizePx: Int = 96): Bitmap? {
        if (packageName.isBlank()) return null
        val key = "$packageName:$sizePx"
        synchronized(cache) {
            cache[key]?.let { if (!it.isRecycled) return it }
        }

        val drawable: Drawable = runCatching {
            context.packageManager.getApplicationIcon(packageName)
        }.getOrNull() ?: return null

        val bmp = drawableToRoundedBitmap(drawable, sizePx)
        synchronized(cache) {
            cache[key] = bmp
            if (cache.size > 24) {
                val oldest = cache.keys.firstOrNull()
                if (oldest != null) cache.remove(oldest)
            }
        }
        return bmp
    }

    /**
     * Draws an app icon either in full color or with a detail-preserving Material You
     * monochrome duotone tint so adaptive icons keep their internal glyphs crisp.
     */
    fun drawIcon(
        canvas: Canvas,
        bitmap: Bitmap,
        dest: RectF,
        tinted: Boolean,
        tintColor: Int
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (tinted) {
            val r = Color.red(tintColor) / 255f
            val g = Color.green(tintColor) / 255f
            val b = Color.blue(tintColor) / 255f
            // Convert RGB to luminance and map onto the Material You accent color
            val matrix = ColorMatrix(
                floatArrayOf(
                    0.299f * r, 0.587f * r, 0.114f * r, 0f, 18f * r,
                    0.299f * g, 0.587f * g, 0.114f * g, 0f, 18f * g,
                    0.299f * b, 0.587f * b, 0.114f * b, 0f, 18f * b,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            paint.colorFilter = ColorMatrixColorFilter(matrix)
        }
        canvas.drawBitmap(bitmap, null, dest, paint)
    }

    private fun drawableToRoundedBitmap(drawable: Drawable, sizePx: Int): Bitmap {
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val clipPath = Path().apply {
            addRoundRect(
                RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()),
                sizePx * 0.24f,
                sizePx * 0.24f,
                Path.Direction.CW
            )
        }
        canvas.clipPath(clipPath)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && drawable is AdaptiveIconDrawable) {
            drawable.setBounds(0, 0, sizePx, sizePx)
            drawable.draw(canvas)
        } else {
            drawable.setBounds(0, 0, sizePx, sizePx)
            drawable.draw(canvas)
        }
        return out
    }
}

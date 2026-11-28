package com.sujan.monodeck.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.graphics.ColorUtils
import com.sujan.monodeck.data.AsciiArtStyle
import com.sujan.monodeck.data.AudioDeviceState
import com.sujan.monodeck.data.BackgroundStyle
import com.sujan.monodeck.data.BorderStyle
import com.sujan.monodeck.data.DeckConfig
import com.sujan.monodeck.data.MediaSnapshot
import com.sujan.monodeck.data.MusicAppInfo
import com.sujan.monodeck.data.ResolvedDeckMode
import kotlin.math.roundToInt

object AsciiWidgetRenderer {

    fun render(
        context: Context,
        config: DeckConfig,
        mode: ResolvedDeckMode,
        compact: Boolean,
        widthDp: Int,
        heightDp: Int,
        media: MediaSnapshot?,
        apps: List<MusicAppInfo>,
        audioDevice: AudioDeviceState,
        hasNotificationAccess: Boolean
    ): Bitmap {
        val density = context.resources.displayMetrics.density.coerceIn(1.5f, 3.5f)
        val safeW = widthDp.coerceIn(180, 540)
        val safeH = heightDp.coerceIn(48, 260)
        val pxW = (safeW * density).roundToInt()
        val pxH = (safeH * density).roundToInt()

        val bitmap = Bitmap.createBitmap(pxW, pxH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val palette = ThemePaletteResolver.resolve(
            context = context,
            config = config,
            albumArt = if (mode == ResolvedDeckMode.NOW_PLAYING) media?.albumArt else null
        )

        if (mode == ResolvedDeckMode.IDLE_STEALTH) {
            drawStealthIdle(canvas, pxW, pxH, density, palette)
            return bitmap
        }

        // Draw Material You card backdrop (solid / translucent / transparent)
        if (config.backgroundStyle != BackgroundStyle.TRANSPARENT) {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.background
                style = Paint.Style.FILL
            }
            val radius = 16f * density
            canvas.drawRoundRect(RectF(0f, 0f, pxW.toFloat(), pxH.toFloat()), radius, radius, bgPaint)
        }

        when (mode) {
            ResolvedDeckMode.NOW_PLAYING -> {
                val track = media ?: MediaSnapshot(
                    packageName = "",
                    appLabel = "MONODECK",
                    title = "No Active Media",
                    artist = "Play audio to begin",
                    isPlaying = false,
                    positionMs = 0L,
                    durationMs = 0L
                )
                if (compact) {
                    drawNowPlayingCompact(canvas, pxW, pxH, density, config, palette, track)
                } else {
                    drawNowPlayingFull(canvas, pxW, pxH, density, config, palette, track)
                }
            }
            ResolvedDeckMode.MUSIC_APPS -> {
                if (compact) {
                    drawMusicAppsCompact(canvas, pxW, pxH, density, config, palette, apps, audioDevice, media != null, hasNotificationAccess)
                } else {
                    drawMusicAppsFull(canvas, pxW, pxH, density, config, palette, apps, audioDevice, media != null, hasNotificationAccess)
                }
            }
            ResolvedDeckMode.IDLE_MINIMAL -> {
                drawMinimalIdle(canvas, pxW, pxH, density, config, palette, hasNotificationAccess)
            }
            ResolvedDeckMode.IDLE_STEALTH -> Unit
        }

        return bitmap
    }

    private fun drawNowPlayingFull(
        canvas: Canvas,
        w: Int,
        h: Int,
        density: Float,
        config: DeckConfig,
        palette: DeckPalette,
        media: MediaSnapshot
    ) {
        val b = config.borderStyle
        val pad = 8f * density
        val innerW = w - pad * 2f
        val innerH = h - pad * 2f

        val textSize = (innerH / 8.2f).coerceIn(10.5f * density, 14.5f * density)
        val monoPaint = createMonoPaint(textSize, palette.textPrimary, palette.shadowColor)
        val cellW = monoPaint.measureText("M")
        val cols = (innerW / cellW).toInt().coerceAtLeast(24)

        val originX = (w - cols * cellW) / 2f
        val topY = pad + textSize * 0.95f
        val bottomY = h - pad - textSize * 0.25f

        // Proportional bands matching widget_playing_full.xml (0.22 / 0.50 / 0.28)
        val headerTag = " ${if (media.isPlaying) "♪" else "▪"} ${media.appLabel.uppercase().take(12)} "
        val rightTag = " APPS "
        drawFrameHeader(canvas, originX, topY, cols, cellW, b, headerTag, rightTag, monoPaint, palette)

        val dividerY = h * 0.72f
        drawHorizontalDivider(canvas, originX, dividerY, cols, cellW, b, monoPaint, palette)
        drawFrameBottom(canvas, originX, bottomY, cols, cellW, b, monoPaint, palette)

        // Side vertical bars along the frame
        drawVerticalRails(canvas, originX, topY, bottomY, dividerY, cols, cellW, textSize, b, monoPaint, palette)

        // Middle content zone (from header down to divider)
        val bodyTop = topY + textSize * 0.65f
        val bodyBottom = dividerY - textSize * 0.55f
        val bodyH = (bodyBottom - bodyTop).coerceAtLeast(textSize * 2.4f)

        val showArt = config.asciiArtStyle != AsciiArtStyle.HIDDEN
        val artCols = if (showArt) ((cols - 4) * 0.24f).toInt().coerceIn(5, 9) else 0
        val artRows = if (showArt) (bodyH / (textSize * 0.92f)).toInt().coerceIn(3, 5) else 0

        if (showArt) {
            val grid = AsciiArtConverter.fromBitmap(
                bitmap = media.albumArt,
                cols = artCols,
                rows = artRows,
                style = config.asciiArtStyle,
                colorMode = config.asciiColorMode,
                isDarkSurface = palette.isDark
            )
            val artStartX = originX + cellW * 2f
            val artLineH = bodyH / artRows.toFloat()
            val artStartY = bodyTop + artLineH * 0.78f
            drawAsciiArt(canvas, grid, artStartX, artStartY, cellW, artLineH, textSize * 0.94f, palette)
        }

        val textStartCol = if (showArt) (artCols + 4) else 2
        val maxTextCols = (cols - textStartCol - 2).coerceAtLeast(8)
        val textX = originX + textStartCol * cellW

        val titlePaint = createMonoPaint(textSize * 1.06f, palette.textPrimary, palette.shadowColor, bold = true)
        val artistPaint = createMonoPaint(textSize * 0.94f, palette.textSecondary, palette.shadowColor)
        val metaPaint = createMonoPaint(textSize * 0.88f, palette.accent, palette.shadowColor)

        val showProg = config.showProgressBar && media.durationMs > 0L
        if (showProg) {
            canvas.drawText(truncate(media.title, maxTextCols), textX, bodyTop + bodyH * 0.26f, titlePaint)
            canvas.drawText(truncate(media.artist.ifBlank { media.appLabel }, maxTextCols), textX, bodyTop + bodyH * 0.56f, artistPaint)

            val timeLabel = formatDuration(media.positionMs)
            val barChars = (maxTextCols - timeLabel.length - 3).coerceIn(5, 16)
            val bar = buildAsciiProgressBar(media.progressFraction, barChars)
            canvas.drawText("$bar $timeLabel", textX, bodyTop + bodyH * 0.86f, metaPaint)
        } else {
            canvas.drawText(truncate(media.title, maxTextCols), textX, bodyTop + bodyH * 0.38f, titlePaint)
            canvas.drawText(truncate(media.artist.ifBlank { media.appLabel }, maxTextCols), textX, bodyTop + bodyH * 0.72f, artistPaint)
        }

        // Bottom control bar matching 3 equal columns (prev | play/pause | next)
        val controlsCenterY = (dividerY + bottomY) * 0.5f + textSize * 0.22f
        val ctrlPaint = createMonoPaint(textSize * 1.02f, palette.textPrimary, palette.shadowColor, bold = true)
        val activeCtrlPaint = createMonoPaint(textSize * 1.04f, palette.accent, palette.shadowColor, bold = true)

        val playLabel = if (media.isPlaying) "[ || ]" else "[ ▶  ]"
        val colW = w / 3f
        drawCentered(canvas, "[ << ]", colW * 0.5f, controlsCenterY, ctrlPaint)
        drawControlPill(canvas, colW * 1.5f, controlsCenterY - textSize * 0.32f, cellW * 7.2f, textSize * 1.25f, density, palette)
        drawCentered(canvas, playLabel, colW * 1.5f, controlsCenterY, activeCtrlPaint)
        drawCentered(canvas, "[ >> ]", colW * 2.5f, controlsCenterY, ctrlPaint)
    }

    private fun drawNowPlayingCompact(
        canvas: Canvas,
        w: Int,
        h: Int,
        density: Float,
        config: DeckConfig,
        palette: DeckPalette,
        media: MediaSnapshot
    ) {
        val b = config.borderStyle
        val pad = 6f * density
        val innerW = w - pad * 2f
        val innerH = h - pad * 2f

        val textSize = (innerH / 4.2f).coerceIn(10f * density, 13.5f * density)
        val monoPaint = createMonoPaint(textSize, palette.textPrimary, palette.shadowColor)
        val cellW = monoPaint.measureText("M")
        val cols = (innerW / cellW).toInt().coerceAtLeast(24)

        val originX = (w - cols * cellW) / 2f
        val topY = pad + textSize * 0.9f
        val bottomY = h - pad - textSize * 0.2f

        val headerTag = " ${if (media.isPlaying) "♪" else "▪"} ${media.appLabel.uppercase().take(10)} "
        drawFrameHeader(canvas, originX, topY, cols, cellW, b, headerTag, null, monoPaint, palette)
        drawFrameBottom(canvas, originX, bottomY, cols, cellW, b, monoPaint, palette)
        drawVerticalRails(canvas, originX, topY, bottomY, null, cols, cellW, textSize, b, monoPaint, palette)

        val contentTop = topY + textSize * 0.4f
        val contentBottom = bottomY - textSize * 0.5f
        val midY = (contentTop + contentBottom) * 0.5f

        // Left 56% matches widget_playing_compact.xml
        val leftEndPx = w * 0.56f
        val showArt = config.asciiArtStyle != AsciiArtStyle.HIDDEN && cols >= 28
        var textX = originX + cellW * 2f
        if (showArt) {
            val grid = AsciiArtConverter.fromBitmap(
                bitmap = media.albumArt,
                cols = 4,
                rows = 2,
                style = config.asciiArtStyle,
                colorMode = config.asciiColorMode,
                isDarkSurface = palette.isDark
            )
            val lineH = (contentBottom - contentTop) / 2f
            drawAsciiArt(canvas, grid, textX, contentTop + lineH * 0.78f, cellW, lineH, textSize * 0.9f, palette)
            textX += cellW * 5.2f
        }

        val maxLeftChars = ((leftEndPx - textX) / cellW).toInt().coerceAtLeast(6)
        val titlePaint = createMonoPaint(textSize * 0.98f, palette.textPrimary, palette.shadowColor, bold = true)
        val subPaint = createMonoPaint(textSize * 0.85f, palette.textSecondary, palette.shadowColor)

        canvas.drawText(truncate(media.title, maxLeftChars), textX, midY - textSize * 0.12f, titlePaint)
        val subLine = if (config.showProgressBar && media.durationMs > 0L) {
            val barLen = (maxLeftChars - 2).coerceIn(4, 10)
            buildAsciiProgressBar(media.progressFraction, barLen)
        } else {
            media.artist.ifBlank { media.appLabel }
        }
        canvas.drawText(truncate(subLine, maxLeftChars), textX, midY + textSize * 0.92f, subPaint)

        // Right 44% controls matching weights (1.0, 1.0, 1.0, 0.8) = 3.8 total
        val rightStart = w * 0.56f
        val rightW = w * 0.44f - cellW * 1.2f
        val unit = rightW / 3.8f
        val ctrlY = midY + textSize * 0.35f
        val ctrlPaint = createMonoPaint(textSize * 0.98f, palette.textPrimary, palette.shadowColor, bold = true)
        val accentCtrlPaint = createMonoPaint(textSize * 1.0f, palette.accent, palette.shadowColor, bold = true)

        drawCentered(canvas, "«", rightStart + unit * 0.5f, ctrlY, ctrlPaint)
        drawControlPill(canvas, rightStart + unit * 1.5f, ctrlY - textSize * 0.30f, unit * 0.92f, textSize * 1.3f, density, palette)
        drawCentered(canvas, if (media.isPlaying) "||" else "▶", rightStart + unit * 1.5f, ctrlY, accentCtrlPaint)
        drawCentered(canvas, "»", rightStart + unit * 2.5f, ctrlY, ctrlPaint)
        drawCentered(canvas, "::", rightStart + unit * 3.4f, ctrlY, subPaint)
    }

    private fun drawMusicAppsFull(
        canvas: Canvas,
        w: Int,
        h: Int,
        density: Float,
        config: DeckConfig,
        palette: DeckPalette,
        apps: List<MusicAppInfo>,
        audioDevice: AudioDeviceState,
        hasMediaSession: Boolean,
        hasNotificationAccess: Boolean
    ) {
        val b = config.borderStyle
        val pad = 8f * density
        val innerW = w - pad * 2f
        val innerH = h - pad * 2f

        val textSize = (innerH / 8.0f).coerceIn(10.5f * density, 14f * density)
        val monoPaint = createMonoPaint(textSize, palette.textPrimary, palette.shadowColor)
        val cellW = monoPaint.measureText("M")
        val cols = (innerW / cellW).toInt().coerceAtLeast(24)

        val originX = (w - cols * cellW) / 2f
        val topY = pad + textSize * 0.95f
        val bottomY = h - pad - textSize * 0.25f

        val headerTitle = when {
            !hasNotificationAccess -> " ! SETUP NEEDED "
            audioDevice.isExternalAudioConnected -> " ◈ ${audioDevice.deviceLabel.take(12)} "
            else -> " ♪ AUDIO DECK "
        }
        val rightTag = if (hasMediaSession) " ▶ NOW " else " CFG "
        drawFrameHeader(canvas, originX, topY, cols, cellW, b, headerTitle, rightTag, monoPaint, palette)
        drawFrameBottom(canvas, originX, bottomY, cols, cellW, b, monoPaint, palette)
        drawVerticalRails(canvas, originX, topY, bottomY, null, cols, cellW, textSize, b, monoPaint, palette)

        val visibleApps = apps.take(config.maxAppsShown.coerceIn(2, 6))
        if (visibleApps.isEmpty()) {
            val hintPaint = createMonoPaint(textSize, palette.textSecondary, palette.shadowColor)
            drawCentered(canvas, "> tap header to pick apps", w * 0.5f, h * 0.56f, hintPaint)
            return
        }

        // Matches widget_apps_full.xml header (0.24) + row0 (0.38) + row1 (0.38)
        val twoRows = visibleApps.size > 2
        val colsPerRow = if (visibleApps.size > 4) 3 else 2
        val appPaint = createMonoPaint(textSize * 0.96f, palette.textPrimary, palette.shadowColor, bold = true)
        val bracketPaint = createMonoPaint(textSize * 0.96f, palette.accent, palette.shadowColor)

        val gridTop = h * 0.24f
        val gridH = h * 0.72f
        val rowCount = if (twoRows) 2 else 1
        val rowH = gridH / rowCount

        val usableW = w - cellW * 4f
        val startX = cellW * 2f

        for (rowIdx in 0 until rowCount) {
            val rowApps = visibleApps.drop(rowIdx * colsPerRow).take(colsPerRow)
            if (rowApps.isEmpty()) continue
            val slotCount = rowApps.size
            val slotW = usableW / slotCount
            val centerY = gridTop + rowH * (rowIdx + 0.5f) + textSize * 0.24f
            val maxChars = ((slotW / cellW).toInt() - 4).coerceAtLeast(4)

            rowApps.forEachIndexed { idx, app ->
                val cx = startX + slotW * (idx + 0.5f)
                val label = truncate(app.label.uppercase(), maxChars)
                drawControlPill(canvas, cx, centerY - textSize * 0.30f, slotW * 0.88f, textSize * 1.55f, density, palette)
                val fullStr = "[$label]"
                val leftEdge = cx - monoPaint.measureText(fullStr) / 2f
                canvas.drawText("[", leftEdge, centerY, bracketPaint)
                canvas.drawText(label, leftEdge + cellW, centerY, appPaint)
                canvas.drawText("]", leftEdge + cellW * (label.length + 1), centerY, bracketPaint)
            }
        }
    }

    private fun drawMusicAppsCompact(
        canvas: Canvas,
        w: Int,
        h: Int,
        density: Float,
        config: DeckConfig,
        palette: DeckPalette,
        apps: List<MusicAppInfo>,
        audioDevice: AudioDeviceState,
        hasMediaSession: Boolean,
        hasNotificationAccess: Boolean
    ) {
        val b = config.borderStyle
        val pad = 6f * density
        val innerW = w - pad * 2f
        val innerH = h - pad * 2f

        val textSize = (innerH / 4.1f).coerceIn(10f * density, 13f * density)
        val monoPaint = createMonoPaint(textSize, palette.textPrimary, palette.shadowColor)
        val cellW = monoPaint.measureText("M")
        val cols = (innerW / cellW).toInt().coerceAtLeast(24)

        val originX = (w - cols * cellW) / 2f
        val topY = pad + textSize * 0.9f
        val bottomY = h - pad - textSize * 0.2f

        val headerTitle = when {
            !hasNotificationAccess -> " ! SETUP "
            audioDevice.isExternalAudioConnected -> " ◈ ${audioDevice.deviceLabel.take(10)} "
            else -> " ♪ APPS "
        }
        val rightTag = if (hasMediaSession) " ▶ " else " CFG "
        drawFrameHeader(canvas, originX, topY, cols, cellW, b, headerTitle, rightTag, monoPaint, palette)
        drawFrameBottom(canvas, originX, bottomY, cols, cellW, b, monoPaint, palette)
        drawVerticalRails(canvas, originX, topY, bottomY, null, cols, cellW, textSize, b, monoPaint, palette)

        val visibleApps = apps.take(config.maxAppsShown.coerceAtMost(4))
        val centerY = h * 0.62f + textSize * 0.2f
        if (visibleApps.isEmpty()) {
            val hintPaint = createMonoPaint(textSize * 0.92f, palette.textSecondary, palette.shadowColor)
            drawCentered(canvas, "> configure apps", w * 0.5f, centerY, hintPaint)
            return
        }

        val usableW = w - cellW * 4f
        val startX = cellW * 2f
        val slotW = usableW / visibleApps.size
        val maxChars = ((slotW / cellW).toInt() - 3).coerceAtLeast(3)
        val appPaint = createMonoPaint(textSize * 0.92f, palette.textPrimary, palette.shadowColor, bold = true)
        val bracketPaint = createMonoPaint(textSize * 0.92f, palette.accent, palette.shadowColor)

        visibleApps.forEachIndexed { idx, app ->
            val cx = startX + slotW * (idx + 0.5f)
            val label = truncate(app.label.uppercase(), maxChars)
            drawControlPill(canvas, cx, centerY - textSize * 0.28f, slotW * 0.90f, textSize * 1.4f, density, palette)
            val fullStr = "[$label]"
            val leftEdge = cx - monoPaint.measureText(fullStr) / 2f
            canvas.drawText("[", leftEdge, centerY, bracketPaint)
            canvas.drawText(label, leftEdge + cellW, centerY, appPaint)
            canvas.drawText("]", leftEdge + cellW * (label.length + 1), centerY, bracketPaint)
        }
    }

    private fun drawMinimalIdle(
        canvas: Canvas,
        w: Int,
        h: Int,
        density: Float,
        config: DeckConfig,
        palette: DeckPalette,
        hasNotificationAccess: Boolean
    ) {
        val b = config.borderStyle
        val pad = 8f * density
        val innerW = w - pad * 2f
        val textSize = (h / 5.2f).coerceIn(10.5f * density, 13.5f * density)
        val monoPaint = createMonoPaint(textSize, palette.textPrimary, palette.shadowColor)
        val cellW = monoPaint.measureText("M")
        val cols = (innerW / cellW).toInt().coerceAtLeast(22)

        val originX = (w - cols * cellW) / 2f
        val topY = pad + textSize * 0.95f
        val bottomY = h - pad - textSize * 0.25f

        drawFrameHeader(canvas, originX, topY, cols, cellW, b, " ♪ MONODECK ", " IDLE ", monoPaint, palette)
        drawFrameBottom(canvas, originX, bottomY, cols, cellW, b, monoPaint, palette)
        drawVerticalRails(canvas, originX, topY, bottomY, null, cols, cellW, textSize, b, monoPaint, palette)

        val midY = (topY + bottomY) * 0.5f + textSize * 0.22f
        val msgPaint = createMonoPaint(textSize * 0.95f, palette.textSecondary, palette.shadowColor)
        val msg = if (!hasNotificationAccess) {
            "> tap to enable media access"
        } else {
            "> idle · tap for [APPS]"
        }
        drawCentered(canvas, truncate(msg, cols - 4), w * 0.5f, midY, msgPaint)
    }

    private fun drawStealthIdle(
        canvas: Canvas,
        w: Int,
        h: Int,
        density: Float,
        palette: DeckPalette
    ) {
        // Fully transparent stealth mode with an ultra-subtle indicator glyph so user knows where to tap
        val paint = createMonoPaint(11f * density, ColorUtils.setAlphaComponent(palette.accent, 64), Color.TRANSPARENT)
        drawCentered(canvas, "[ · ]", w * 0.5f, h * 0.5f + 4f * density, paint)
    }

    private fun drawFrameHeader(
        canvas: Canvas,
        originX: Float,
        y: Float,
        cols: Int,
        cellW: Float,
        b: BorderStyle,
        leftTag: String,
        rightTag: String?,
        basePaint: Paint,
        palette: DeckPalette
    ) {
        val borderPaint = Paint(basePaint).apply { color = palette.border }
        val accentPaint = Paint(basePaint).apply {
            color = palette.accent
            isFakeBoldText = true
        }
        val rightPaint = Paint(basePaint).apply {
            color = palette.secondaryAccent
            isFakeBoldText = true
        }

        val leftFull = "[${leftTag.trim()}]"
        val rightFull = rightTag?.let { "[${it.trim()}]" }

        val sb = StringBuilder(cols)
        sb.append(b.tl).append(b.h)
        val leftStart = 2
        val leftText = leftFull.take((cols - 5).coerceAtLeast(3))
        sb.append(leftText)

        val rightStart = if (rightFull != null && cols - sb.length - rightFull.length >= 3) {
            cols - 2 - rightFull.length
        } else {
            -1
        }

        while (sb.length < cols - 1) {
            if (rightStart > 0 && sb.length == rightStart && rightFull != null) {
                sb.append(rightFull)
            } else {
                sb.append(b.h)
            }
        }
        sb.append(b.tr)

        for (i in 0 until sb.length.coerceAtMost(cols)) {
            val ch = sb[i].toString()
            val paint = when {
                i in leftStart until (leftStart + leftText.length) -> accentPaint
                rightStart > 0 && rightFull != null && i in rightStart until (rightStart + rightFull.length) -> rightPaint
                else -> borderPaint
            }
            canvas.drawText(ch, originX + i * cellW, y, paint)
        }
    }

    private fun drawHorizontalDivider(
        canvas: Canvas,
        originX: Float,
        y: Float,
        cols: Int,
        cellW: Float,
        b: BorderStyle,
        basePaint: Paint,
        palette: DeckPalette
    ) {
        val borderPaint = Paint(basePaint).apply { color = palette.border }
        for (i in 0 until cols) {
            val ch = when (i) {
                0 -> b.ml
                cols - 1 -> b.mr
                else -> b.h
            }
            canvas.drawText(ch.toString(), originX + i * cellW, y, borderPaint)
        }
    }

    private fun drawFrameBottom(
        canvas: Canvas,
        originX: Float,
        y: Float,
        cols: Int,
        cellW: Float,
        b: BorderStyle,
        basePaint: Paint,
        palette: DeckPalette
    ) {
        val borderPaint = Paint(basePaint).apply { color = palette.border }
        for (i in 0 until cols) {
            val ch = when (i) {
                0 -> b.bl
                cols - 1 -> b.br
                else -> b.h
            }
            canvas.drawText(ch.toString(), originX + i * cellW, y, borderPaint)
        }
    }

    private fun drawVerticalRails(
        canvas: Canvas,
        originX: Float,
        topY: Float,
        bottomY: Float,
        skipY: Float?,
        cols: Int,
        cellW: Float,
        textSize: Float,
        b: BorderStyle,
        basePaint: Paint,
        palette: DeckPalette
    ) {
        val borderPaint = Paint(basePaint).apply { color = palette.border }
        val step = textSize * 0.96f
        val rightX = originX + (cols - 1) * cellW
        var y = topY + step
        while (y < bottomY - step * 0.45f) {
            val nearDivider = skipY != null && kotlin.math.abs(y - skipY) < step * 0.6f
            if (!nearDivider) {
                canvas.drawText(b.v.toString(), originX, y, borderPaint)
                canvas.drawText(b.v.toString(), rightX, y, borderPaint)
            }
            y += step
        }
    }

    private fun drawAsciiArt(
        canvas: Canvas,
        grid: AsciiGrid,
        startX: Float,
        startY: Float,
        cellW: Float,
        lineH: Float,
        textSize: Float,
        palette: DeckPalette
    ) {
        val paint = createMonoPaint(textSize, palette.accent, palette.shadowColor)
        grid.rows.forEachIndexed { r, row ->
            val y = startY + r * lineH
            row.forEachIndexed { c, cell ->
                paint.color = cell.argb ?: ColorUtils.blendARGB(
                    palette.textSecondary,
                    palette.accent,
                    cell.intensity
                )
                canvas.drawText(cell.char.toString(), startX + c * cellW, y, paint)
            }
        }
    }

    private fun drawControlPill(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        width: Float,
        height: Float,
        density: Float,
        palette: DeckPalette
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.controlHighlightBg
            style = Paint.Style.FILL
        }
        val rect = RectF(cx - width / 2f, cy - height / 2f, cx + width / 2f, cy + height / 2f)
        canvas.drawRoundRect(rect, 6f * density, 6f * density, paint)
    }

    private fun drawCentered(canvas: Canvas, text: String, cx: Float, y: Float, paint: Paint) {
        val w = paint.measureText(text)
        canvas.drawText(text, cx - w / 2f, y, paint)
    }

    private fun createMonoPaint(
        sizePx: Float,
        color: Int,
        shadowColor: Int,
        bold: Boolean = false
    ): Paint {
        return Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = Typeface.MONOSPACE
            textSize = sizePx
            this.color = color
            isFakeBoldText = bold
            if (shadowColor != Color.TRANSPARENT) {
                setShadowLayer(3f, 0f, 1f, shadowColor)
            }
        }
    }

    fun buildAsciiProgressBar(fraction: Float, slots: Int): String {
        val clamped = fraction.coerceIn(0f, 1f)
        val filled = (clamped * slots).roundToInt().coerceIn(0, slots)
        return "[" + "█".repeat(filled) + "░".repeat(slots - filled) + "]"
    }

    fun formatDuration(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        return "%02d:%02d".format(mins, secs)
    }

    private fun truncate(text: String, maxChars: Int): String {
        if (maxChars <= 0) return ""
        if (text.length <= maxChars) return text
        if (maxChars <= 2) return text.take(maxChars)
        return text.take(maxChars - 1) + "…"
    }
}

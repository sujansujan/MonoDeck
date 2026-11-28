package com.sujan.monodeck.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.graphics.ColorUtils
import com.sujan.monodeck.data.AppDisplayStyle
import com.sujan.monodeck.data.AsciiArtStyle
import com.sujan.monodeck.data.AudioDeviceState
import com.sujan.monodeck.data.BackgroundStyle
import com.sujan.monodeck.data.BorderStyle
import com.sujan.monodeck.data.DeckConfig
import com.sujan.monodeck.data.DeckStateResolver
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
                val showDock = DeckStateResolver.shouldShowPlayingDock(
                    config = config,
                    audioDevice = audioDevice,
                    compact = compact,
                    hasApps = apps.isNotEmpty()
                )
                when {
                    compact -> drawNowPlayingCompact(canvas, pxW, pxH, density, config, palette, track)
                    showDock -> drawNowPlayingFullWithDock(context, canvas, pxW, pxH, density, config, palette, track, apps, audioDevice)
                    else -> drawNowPlayingFull(canvas, pxW, pxH, density, config, palette, track)
                }
            }
            ResolvedDeckMode.MUSIC_APPS -> {
                if (compact) {
                    drawMusicAppsCompact(context, canvas, pxW, pxH, density, config, palette, apps, audioDevice, media != null, hasNotificationAccess)
                } else {
                    drawMusicAppsFull(context, canvas, pxW, pxH, density, config, palette, apps, audioDevice, media != null, hasNotificationAccess)
                }
            }
            ResolvedDeckMode.IDLE_MINIMAL -> {
                drawMinimalIdle(canvas, pxW, pxH, density, config, palette, hasNotificationAccess)
            }
            ResolvedDeckMode.IDLE_STEALTH -> Unit
        }

        return bitmap
    }

    private fun drawNowPlayingFullWithDock(
        context: Context,
        canvas: Canvas,
        w: Int,
        h: Int,
        density: Float,
        config: DeckConfig,
        palette: DeckPalette,
        media: MediaSnapshot,
        apps: List<MusicAppInfo>,
        audioDevice: AudioDeviceState
    ) {
        val b = config.borderStyle
        val pad = 6f * density
        val innerW = w - pad * 2f
        val innerH = h - pad * 2f

        val textSize = (innerH / 9.6f).coerceIn(9.8f * density, 12.8f * density)
        val monoPaint = createMonoPaint(textSize, palette.textPrimary, palette.shadowColor)
        val cellW = monoPaint.measureText("M")
        val cols = (innerW / cellW).toInt().coerceAtLeast(24)

        val originX = (w - cols * cellW) / 2f
        val topBaselineY = pad + textSize * 0.85f
        // Place bottom border baseline right near the bottom edge so the horizontal stroke sits at ~h - pad - 4dp
        val bottomBaselineY = h - pad * 0.45f
        val topLineY = topBaselineY - textSize * 0.30f
        val bottomLineY = bottomBaselineY - textSize * 0.30f

        // Matches widget_playing_full_with_dock.xml weights: header 0.16, body 0.50, dock 0.34
        val rightTag = if (audioDevice.isExternalAudioConnected) " ◈ BT " else " APPS "
        val maxHeaderName = (cols - rightTag.length - 10).coerceIn(8, 20)
        val headerTag = " ${if (media.isPlaying) "♪" else "▪"} ${media.appLabel.uppercase().take(maxHeaderName)} "
        drawFrameHeader(canvas, originX, topBaselineY, cols, cellW, b, headerTag, rightTag, monoPaint, palette)

        val dividerBaselineY = h * 0.675f
        val dividerLineY = dividerBaselineY - textSize * 0.30f
        drawHorizontalDivider(canvas, originX, dividerBaselineY, cols, cellW, b, monoPaint, palette)
        drawFrameBottom(canvas, originX, bottomBaselineY, cols, cellW, b, monoPaint, palette)
        drawVerticalRails(canvas, originX, topBaselineY, bottomBaselineY, dividerBaselineY, cols, cellW, textSize, b, monoPaint, palette)

        // Body zone strictly between top border stroke and divider stroke
        val bodyTop = topLineY + 5f * density
        val bodyBottom = dividerLineY - 5f * density
        val bodyH = (bodyBottom - bodyTop).coerceAtLeast(textSize * 3f)

        val showArt = config.asciiArtStyle != AsciiArtStyle.HIDDEN
        val artLeftX = originX + cellW * 1.4f
        val artBoxSize = (bodyH * 0.96f).coerceAtMost(w * 0.29f)
        val artTopY = bodyTop + (bodyH - artBoxSize) / 2f

        if (showArt) {
            drawAlbumArtSlot(
                canvas = canvas,
                bitmap = media.albumArt,
                left = artLeftX,
                top = artTopY,
                boxSize = artBoxSize,
                rows = config.asciiDetailLevel.rowsFull,
                config = config,
                density = density,
                palette = palette
            )
        }

        // Right column matches XML 0.66 weight (starts at w * 0.34 when art shown)
        val rightStart = if (showArt) maxOf(w * 0.34f, artLeftX + artBoxSize + cellW * 1.0f) else (originX + cellW * 2f)
        val rightEnd = originX + (cols - 1.5f) * cellW
        val rightW = (rightEnd - rightStart).coerceAtLeast(cellW * 10f)
        val maxTextCols = (rightW / cellW).toInt().coerceAtLeast(8)

        val titlePaint = createMonoPaint(textSize * 1.02f, palette.textPrimary, palette.shadowColor, bold = true)
        val subPaint = createMonoPaint(textSize * 0.84f, palette.textSecondary, palette.shadowColor)
        val metaPaint = createMonoPaint(textSize * 0.80f, palette.accent, palette.shadowColor)

        val metaZoneH = bodyH * 0.56f
        canvas.drawText(truncate(media.title, maxTextCols), rightStart, bodyTop + metaZoneH * 0.42f, titlePaint)
        if (config.showProgressBar && media.durationMs > 0L) {
            val timeLabel = formatDuration(media.positionMs)
            val barChars = (maxTextCols - timeLabel.length - 3).coerceIn(5, 12)
            val bar = buildAsciiProgressBar(media.progressFraction, barChars)
            canvas.drawText("$bar $timeLabel", rightStart, bodyTop + metaZoneH * 0.88f, metaPaint)
        } else {
            canvas.drawText(truncate(media.artist.ifBlank { media.appLabel }, maxTextCols), rightStart, bodyTop + metaZoneH * 0.88f, subPaint)
        }

        // Inline controls matching XML right-bottom (0.44 of body, 3 equal columns)
        val ctrlZoneCenterY = bodyTop + bodyH * (0.56f + 0.22f)
        val ctrlBaselineY = ctrlZoneCenterY + textSize * 0.32f
        val ctrlColW = (w * 0.66f - 10f * density) / 3f
        val ctrlStart = w * 0.34f
        val ctrlPaint = createMonoPaint(textSize * 0.96f, palette.textPrimary, palette.shadowColor, bold = true)
        val activeCtrlPaint = createMonoPaint(textSize * 0.98f, palette.accent, palette.shadowColor, bold = true)

        drawCentered(canvas, "[«]", ctrlStart + ctrlColW * 0.5f, ctrlBaselineY, ctrlPaint)
        drawControlPill(canvas, ctrlStart + ctrlColW * 1.5f, ctrlZoneCenterY, (cellW * 5.6f).coerceAtMost(ctrlColW * 0.82f), textSize * 1.42f, density, palette)
        drawCentered(canvas, if (media.isPlaying) "[||]" else "[▶ ]", ctrlStart + ctrlColW * 1.5f, ctrlBaselineY, activeCtrlPaint)
        drawCentered(canvas, "[»]", ctrlStart + ctrlColW * 2.5f, ctrlBaselineY, ctrlPaint)

        // Bottom contextual music apps dock strictly centered INSIDE (dividerLineY .. bottomLineY)
        val dockApps = apps.take(config.maxAppsShown.coerceAtMost(5))
        val dockInteriorTop = dividerLineY + 4f * density
        val dockInteriorBottom = bottomLineY - 4f * density
        val dockInteriorH = (dockInteriorBottom - dockInteriorTop).coerceAtLeast(18f * density)
        val dockCenterY = (dockInteriorTop + dockInteriorBottom) * 0.5f
        val dockMargin = 14f * density
        val dockW = w - dockMargin * 2f
        val slotW = dockW / dockApps.size.coerceAtLeast(1)

        dockApps.forEachIndexed { idx, app ->
            val cx = dockMargin + slotW * (idx + 0.5f)
            drawAppSlot(
                context = context,
                canvas = canvas,
                app = app,
                cx = cx,
                cy = dockCenterY,
                slotW = slotW,
                slotH = dockInteriorH,
                textSize = textSize * 0.84f,
                cellW = cellW,
                density = density,
                style = config.appDisplayStyle,
                palette = palette,
                compactDock = true
            )
        }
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

        val textSize = (innerH / 8.4f).coerceIn(10.5f * density, 14f * density)
        val monoPaint = createMonoPaint(textSize, palette.textPrimary, palette.shadowColor)
        val cellW = monoPaint.measureText("M")
        val cols = (innerW / cellW).toInt().coerceAtLeast(24)

        val originX = (w - cols * cellW) / 2f
        val topY = pad + textSize * 0.92f
        val bottomY = h - pad - textSize * 0.22f

        val headerTag = " ${if (media.isPlaying) "♪" else "▪"} ${media.appLabel.uppercase().take(14)} "
        val rightTag = " APPS "
        drawFrameHeader(canvas, originX, topY, cols, cellW, b, headerTag, rightTag, monoPaint, palette)

        val dividerY = h * 0.74f
        drawHorizontalDivider(canvas, originX, dividerY, cols, cellW, b, monoPaint, palette)
        drawFrameBottom(canvas, originX, bottomY, cols, cellW, b, monoPaint, palette)
        drawVerticalRails(canvas, originX, topY, bottomY, dividerY, cols, cellW, textSize, b, monoPaint, palette)

        val bodyTop = topY + textSize * 0.42f
        val bodyBottom = dividerY - textSize * 0.45f
        val bodyH = (bodyBottom - bodyTop).coerceAtLeast(textSize * 3f)

        val showArt = config.asciiArtStyle != AsciiArtStyle.HIDDEN
        val artBoxSize = (bodyH * 0.94f).coerceAtMost(innerW * 0.36f)
        val artLeftX = originX + cellW * 1.6f
        val artTopY = bodyTop + (bodyH - artBoxSize) / 2f

        if (showArt) {
            drawAlbumArtSlot(
                canvas = canvas,
                bitmap = media.albumArt,
                left = artLeftX,
                top = artTopY,
                boxSize = artBoxSize,
                rows = config.asciiDetailLevel.rowsFull,
                config = config,
                density = density,
                palette = palette
            )
        }

        val textX = if (showArt) (artLeftX + artBoxSize + cellW * 1.4f) else (originX + cellW * 2f)
        val textRightLimit = originX + (cols - 1.5f) * cellW
        val maxTextCols = ((textRightLimit - textX) / cellW).toInt().coerceAtLeast(8)

        val titlePaint = createMonoPaint(textSize * 1.04f, palette.textPrimary, palette.shadowColor, bold = true)
        val artistPaint = createMonoPaint(textSize * 0.90f, palette.textSecondary, palette.shadowColor)
        val metaPaint = createMonoPaint(textSize * 0.84f, palette.accent, palette.shadowColor)

        val showProg = config.showProgressBar && media.durationMs > 0L
        if (showProg) {
            canvas.drawText(truncate(media.title, maxTextCols), textX, bodyTop + bodyH * 0.28f, titlePaint)
            canvas.drawText(truncate(media.artist.ifBlank { media.appLabel }, maxTextCols), textX, bodyTop + bodyH * 0.56f, artistPaint)

            val timeLabel = formatDuration(media.positionMs)
            val barChars = (maxTextCols - timeLabel.length - 3).coerceIn(5, 14)
            val bar = buildAsciiProgressBar(media.progressFraction, barChars)
            canvas.drawText("$bar $timeLabel", textX, bodyTop + bodyH * 0.85f, metaPaint)
        } else {
            canvas.drawText(truncate(media.title, maxTextCols), textX, bodyTop + bodyH * 0.40f, titlePaint)
            canvas.drawText(truncate(media.artist.ifBlank { media.appLabel }, maxTextCols), textX, bodyTop + bodyH * 0.72f, artistPaint)
        }

        val controlsBandCenterY = h * 0.865f
        val textBaselineY = controlsBandCenterY + textSize * 0.34f
        val ctrlPaint = createMonoPaint(textSize * 1.0f, palette.textPrimary, palette.shadowColor, bold = true)
        val activeCtrlPaint = createMonoPaint(textSize * 1.02f, palette.accent, palette.shadowColor, bold = true)

        val playLabel = if (media.isPlaying) "[ || ]" else "[ ▶  ]"
        val colW = w / 3f
        val pillW = (cellW * 7.2f).coerceAtMost(colW * 0.78f)
        val pillH = textSize * 1.48f

        drawCentered(canvas, "[ << ]", colW * 0.5f, textBaselineY, ctrlPaint)
        drawControlPill(canvas, colW * 1.5f, controlsBandCenterY, pillW, pillH, density, palette)
        drawCentered(canvas, playLabel, colW * 1.5f, textBaselineY, activeCtrlPaint)
        drawCentered(canvas, "[ >> ]", colW * 2.5f, textBaselineY, ctrlPaint)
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
        val pad = 5f * density
        val innerW = w - pad * 2f
        val innerH = h - pad * 2f

        val textSize = (innerH / 4.3f).coerceIn(9.5f * density, 13f * density)
        val monoPaint = createMonoPaint(textSize, palette.textPrimary, palette.shadowColor)
        val cellW = monoPaint.measureText("M")
        val cols = (innerW / cellW).toInt().coerceAtLeast(24)

        val originX = (w - cols * cellW) / 2f
        val topY = pad + textSize * 0.88f
        val bottomY = h - pad - textSize * 0.18f

        val headerTag = " ${if (media.isPlaying) "♪" else "▪"} ${media.appLabel.uppercase().take(10)} "
        drawFrameHeader(canvas, originX, topY, cols, cellW, b, headerTag, null, monoPaint, palette)
        drawFrameBottom(canvas, originX, bottomY, cols, cellW, b, monoPaint, palette)
        drawVerticalRails(canvas, originX, topY, bottomY, null, cols, cellW, textSize, b, monoPaint, palette)

        val contentTop = topY + textSize * 0.25f
        val contentBottom = bottomY - textSize * 0.45f
        val contentH = (contentBottom - contentTop).coerceAtLeast(textSize * 1.8f)
        val midY = (contentTop + contentBottom) * 0.5f

        val leftEndPx = w * 0.56f
        val showArt = config.asciiArtStyle != AsciiArtStyle.HIDDEN && cols >= 26
        var textX = originX + cellW * 1.5f
        if (showArt) {
            val artSize = contentH * 0.96f
            drawAlbumArtSlot(
                canvas = canvas,
                bitmap = media.albumArt,
                left = textX,
                top = midY - artSize / 2f,
                boxSize = artSize,
                rows = config.asciiDetailLevel.rowsCompact,
                config = config,
                density = density,
                palette = palette
            )
            textX += artSize + cellW * 1.1f
        }

        val maxLeftChars = ((leftEndPx - textX) / cellW).toInt().coerceAtLeast(6)
        val titlePaint = createMonoPaint(textSize * 0.96f, palette.textPrimary, palette.shadowColor, bold = true)
        val subPaint = createMonoPaint(textSize * 0.82f, palette.textSecondary, palette.shadowColor)

        canvas.drawText(truncate(media.title, maxLeftChars), textX, midY - textSize * 0.08f, titlePaint)
        val subLine = if (config.showProgressBar && media.durationMs > 0L) {
            val barLen = (maxLeftChars - 2).coerceIn(4, 10)
            buildAsciiProgressBar(media.progressFraction, barLen)
        } else {
            media.artist.ifBlank { media.appLabel }
        }
        canvas.drawText(truncate(subLine, maxLeftChars), textX, midY + textSize * 0.92f, subPaint)

        val rightStart = w * 0.56f
        val rightW = w * 0.44f - cellW * 1.0f
        val unit = rightW / 3.8f
        val ctrlY = midY + textSize * 0.34f
        val ctrlPaint = createMonoPaint(textSize * 0.98f, palette.textPrimary, palette.shadowColor, bold = true)
        val accentCtrlPaint = createMonoPaint(textSize * 1.0f, palette.accent, palette.shadowColor, bold = true)

        drawCentered(canvas, "«", rightStart + unit * 0.5f, ctrlY, ctrlPaint)
        drawControlPill(canvas, rightStart + unit * 1.5f, midY, unit * 0.82f, textSize * 1.45f, density, palette)
        drawCentered(canvas, if (media.isPlaying) "||" else "▶", rightStart + unit * 1.5f, ctrlY, accentCtrlPaint)
        drawCentered(canvas, "»", rightStart + unit * 2.5f, ctrlY, ctrlPaint)
        drawCentered(canvas, "::", rightStart + unit * 3.4f, ctrlY, subPaint)
    }

    private fun drawMusicAppsFull(
        context: Context,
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

        val twoRows = visibleApps.size > 2
        val colsPerRow = if (visibleApps.size > 4) 3 else 2

        val gridTop = h * 0.24f
        val gridH = h * 0.72f
        val rowCount = if (twoRows) 2 else 1
        val rowH = gridH / rowCount

        val sideMargin = 10f * density
        val usableW = w - sideMargin * 2f

        for (rowIdx in 0 until rowCount) {
            val rowApps = visibleApps.drop(rowIdx * colsPerRow).take(colsPerRow)
            if (rowApps.isEmpty()) continue
            val slotW = usableW / rowApps.size
            val cy = gridTop + rowH * (rowIdx + 0.5f)

            rowApps.forEachIndexed { idx, app ->
                val cx = sideMargin + slotW * (idx + 0.5f)
                drawAppSlot(
                    context = context,
                    canvas = canvas,
                    app = app,
                    cx = cx,
                    cy = cy,
                    slotW = slotW,
                    slotH = rowH * 0.84f,
                    textSize = textSize * 0.92f,
                    cellW = cellW,
                    density = density,
                    style = config.appDisplayStyle,
                    palette = palette,
                    compactDock = false
                )
            }
        }
    }

    private fun drawMusicAppsCompact(
        context: Context,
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
        val cy = h * 0.62f
        if (visibleApps.isEmpty()) {
            val hintPaint = createMonoPaint(textSize * 0.92f, palette.textSecondary, palette.shadowColor)
            drawCentered(canvas, "> configure apps", w * 0.5f, cy + textSize * 0.25f, hintPaint)
            return
        }

        val sideMargin = 10f * density
        val usableW = w - sideMargin * 2f
        val slotW = usableW / visibleApps.size
        val slotH = (bottomY - topY - textSize * 0.9f).coerceAtLeast(20f * density)

        visibleApps.forEachIndexed { idx, app ->
            val cx = sideMargin + slotW * (idx + 0.5f)
            drawAppSlot(
                context = context,
                canvas = canvas,
                app = app,
                cx = cx,
                cy = cy,
                slotW = slotW,
                slotH = slotH,
                textSize = textSize * 0.88f,
                cellW = cellW,
                density = density,
                style = config.appDisplayStyle,
                palette = palette,
                compactDock = true
            )
        }
    }

    private fun drawAppSlot(
        context: Context,
        canvas: Canvas,
        app: MusicAppInfo,
        cx: Float,
        cy: Float,
        slotW: Float,
        slotH: Float,
        textSize: Float,
        cellW: Float,
        density: Float,
        style: AppDisplayStyle,
        palette: DeckPalette,
        compactDock: Boolean
    ) {
        val iconBmp = if (style != AppDisplayStyle.TEXT_ONLY) {
            AppIconCache.getIconBitmap(context, app.packageName, 96)
        } else {
            null
        }

        val effectiveStyle = if (iconBmp == null && style != AppDisplayStyle.TEXT_ONLY) {
            AppDisplayStyle.TEXT_ONLY
        } else {
            style
        }

        val appPaint = createMonoPaint(textSize, palette.textPrimary, palette.shadowColor, bold = true)
        val bracketPaint = createMonoPaint(textSize, palette.accent, palette.shadowColor)

        when (effectiveStyle) {
            AppDisplayStyle.ICON_ONLY,
            AppDisplayStyle.ICON_TINTED -> {
                val pillPad = 3.5f * density
                val maxIconByHeight = (slotH - pillPad * 2f).coerceAtLeast(14f * density)
                val iconSize = minOf(maxIconByHeight, slotW * 0.58f, if (compactDock) 23f * density else 30f * density)
                drawControlPill(canvas, cx, cy, iconSize + pillPad * 2f, iconSize + pillPad * 2f, density, palette)
                val rect = RectF(cx - iconSize / 2f, cy - iconSize / 2f, cx + iconSize / 2f, cy + iconSize / 2f)
                AppIconCache.drawIcon(
                    canvas = canvas,
                    bitmap = iconBmp!!,
                    dest = rect,
                    tinted = effectiveStyle == AppDisplayStyle.ICON_TINTED,
                    tintColor = palette.accent
                )
            }
            AppDisplayStyle.ICON_AND_TEXT -> {
                val iconSize = minOf(slotH * 0.72f, if (compactDock) 20f * density else 24f * density)
                val gap = 5f * density
                val maxChars = (((slotW * 0.88f - iconSize - gap) / cellW).toInt()).coerceAtLeast(3)
                val label = truncate(app.label.uppercase(), maxChars)
                val labelW = appPaint.measureText(label)
                val contentW = iconSize + gap + labelW
                val pillW = (contentW + 10f * density).coerceAtMost(slotW * 0.92f)
                val pillH = maxOf(iconSize + 6f * density, textSize * 1.55f)
                drawControlPill(canvas, cx, cy, pillW, pillH, density, palette)

                val leftEdge = cx - contentW / 2f
                val rect = RectF(leftEdge, cy - iconSize / 2f, leftEdge + iconSize, cy + iconSize / 2f)
                AppIconCache.drawIcon(canvas, iconBmp!!, rect, tinted = false, tintColor = palette.accent)
                canvas.drawText(label, leftEdge + iconSize + gap, cy + textSize * 0.34f, appPaint)
            }
            AppDisplayStyle.TEXT_ONLY -> {
                val maxChars = ((slotW / cellW).toInt() - 4).coerceAtLeast(3)
                val label = truncate(app.label.uppercase(), maxChars)
                val fullStr = "[$label]"
                val pillW = (appPaint.measureText(fullStr) + cellW * 1.2f).coerceAtMost(slotW * 0.90f)
                drawControlPill(canvas, cx, cy, pillW, textSize * 1.5f, density, palette)
                val leftEdge = cx - appPaint.measureText(fullStr) / 2f
                val baseline = cy + textSize * 0.34f
                canvas.drawText("[", leftEdge, baseline, bracketPaint)
                canvas.drawText(label, leftEdge + appPaint.measureText("["), baseline, appPaint)
                canvas.drawText("]", leftEdge + appPaint.measureText("[$label"), baseline, bracketPaint)
            }
        }
    }

    private fun drawAlbumArtSlot(
        canvas: Canvas,
        bitmap: Bitmap?,
        left: Float,
        top: Float,
        boxSize: Float,
        rows: Int,
        config: DeckConfig,
        density: Float,
        palette: DeckPalette
    ) {
        if (config.asciiArtStyle == AsciiArtStyle.ACTUAL_THUMBNAIL) {
            drawActualThumbnailBox(canvas, bitmap, left, top, boxSize, density, palette)
            return
        }
        val cols = (rows * 1.65f).roundToInt().coerceAtLeast(6)
        val grid = AsciiArtConverter.fromBitmap(
            bitmap = bitmap,
            cols = cols,
            rows = rows,
            style = config.asciiArtStyle,
            colorMode = config.asciiColorMode,
            isDarkSurface = palette.isDark
        )
        drawHighResAsciiArtBox(
            canvas = canvas,
            grid = grid,
            left = left,
            top = top,
            boxWidth = boxSize,
            boxHeight = boxSize,
            palette = palette
        )
    }

    private fun drawActualThumbnailBox(
        canvas: Canvas,
        bitmap: Bitmap?,
        left: Float,
        top: Float,
        boxSize: Float,
        density: Float,
        palette: DeckPalette
    ) {
        val rect = RectF(left, top, left + boxSize, top + boxSize)
        val radius = 7f * density

        if (bitmap != null && !bitmap.isRecycled) {
            val saveCount = canvas.save()
            val clipPath = android.graphics.Path().apply {
                addRoundRect(rect, radius, radius, android.graphics.Path.Direction.CW)
            }
            canvas.clipPath(clipPath)

            // Center-crop square source rect so non-square video/YouTube thumbnails never stretch
            val srcSize = minOf(bitmap.width, bitmap.height)
            val srcLeft = (bitmap.width - srcSize) / 2
            val srcTop = (bitmap.height - srcSize) / 2
            val srcRect = android.graphics.Rect(srcLeft, srcTop, srcLeft + srcSize, srcTop + srcSize)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(bitmap, srcRect, rect, paint)
            canvas.restoreToCount(saveCount)
        } else {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.controlHighlightBg
                style = Paint.Style.FILL
            }
            canvas.drawRoundRect(rect, radius, radius, bgPaint)
            val notePaint = createMonoPaint(boxSize * 0.42f, palette.accent, palette.shadowColor, bold = true)
            drawCentered(canvas, "♪", left + boxSize / 2f, top + boxSize * 0.64f, notePaint)
        }

        // Subtle Material You frame around the thumbnail so it harmonizes with the ASCII borders
        val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorUtils.setAlphaComponent(palette.border, 140)
            style = Paint.Style.STROKE
            strokeWidth = 1f * density
        }
        canvas.drawRoundRect(rect, radius, radius, framePaint)
    }

    private fun drawHighResAsciiArtBox(
        canvas: Canvas,
        grid: AsciiGrid,
        left: Float,
        top: Float,
        boxWidth: Float,
        boxHeight: Float,
        palette: DeckPalette
    ) {
        if (grid.height == 0 || grid.width == 0) return

        val rowStep = boxHeight / grid.height.toFloat()
        val colStep = boxWidth / grid.width.toFloat()

        val basePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = Typeface.MONOSPACE
            textSize = rowStep * 1.08f
        }
        val measuredM = basePaint.measureText("M").coerceAtLeast(1f)
        if (measuredM > colStep * 1.05f) {
            basePaint.textSize = basePaint.textSize * (colStep * 1.02f / measuredM)
        }

        val backingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (palette.isDark) Color.argb(72, 0, 0, 0) else Color.argb(38, 255, 255, 255)
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(
            RectF(left - 2f, top - 2f, left + boxWidth + 2f, top + boxHeight + 2f),
            6f,
            6f,
            backingPaint
        )

        val fm = basePaint.fontMetrics
        val baselineOffset = (rowStep - (fm.descent - fm.ascent)) / 2f - fm.ascent

        grid.rows.forEachIndexed { r, row ->
            val y = top + r * rowStep + baselineOffset
            row.forEachIndexed { c, cell ->
                if (cell.char != ' ' && cell.char != '\u2800') {
                    basePaint.color = cell.argb ?: ColorUtils.blendARGB(
                        palette.textSecondary,
                        palette.accent,
                        cell.intensity
                    )
                    canvas.drawText(cell.char.toString(), left + c * colStep, y, basePaint)
                }
            }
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
        canvas.drawRoundRect(rect, 7f * density, 7f * density, paint)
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
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return if (hours > 0L) {
            "%d:%02d:%02d".format(hours, mins, secs)
        } else {
            "%02d:%02d".format(mins, secs)
        }
    }

    private fun truncate(text: String, maxChars: Int): String {
        if (maxChars <= 0) return ""
        if (text.length <= maxChars) return text
        if (maxChars <= 2) return text.take(maxChars)
        return text.take(maxChars - 1) + "…"
    }
}

package com.sujan.monodeck.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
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
import com.sujan.monodeck.data.ProgressBarStyle
import com.sujan.monodeck.data.ResolvedDeckMode
import com.sujan.monodeck.data.TimeDisplayMode
import kotlin.math.abs
import kotlin.math.roundToInt

object AsciiWidgetRenderer {

    private val EQ_FRAMES = arrayOf(
        "▁▄█▅",
        "▃▇▄█",
        "▆▂▇▄",
        "▄█▃▆",
        "▇▅▂▆",
        "▂▆█▃"
    )

    fun dockSidePaddingDp(appCount: Int): Int {
        return when (appCount) {
            0, 1 -> 44
            2 -> 38
            3 -> 24
            4 -> 16
            5 -> 12
            else -> 10
        }
    }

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
        hasNotificationAccess: Boolean,
        inlineDockExpanded: Boolean = false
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

        val textFont = FontCache.get(context, config.widgetFont)
        val frameFont = FontCache.getFrameFont(context, config.widgetFont)
        val textScale = FontCache.textScaleFactor(config.widgetFont)

        if (mode == ResolvedDeckMode.IDLE_STEALTH) {
            drawStealthIdle(canvas, pxW, pxH, density, palette, frameFont)
            return bitmap
        }

        val cardRadius = 16f * density
        val cardRect = RectF(0f, 0f, pxW.toFloat(), pxH.toFloat())
        if (config.backgroundStyle != BackgroundStyle.TRANSPARENT) {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.background
                style = Paint.Style.FILL
            }
            canvas.drawRoundRect(cardRect, cardRadius, cardRadius, bgPaint)
        }

        // Optional ambient album-art glow softly washing behind the ASCII card
        if (config.ambientArtGlow && mode == ResolvedDeckMode.NOW_PLAYING && media?.albumArt != null) {
            drawAmbientArtGlow(canvas, media.albumArt, cardRect, cardRadius, palette)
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
                    hasApps = apps.isNotEmpty(),
                    inlineDockExpanded = inlineDockExpanded
                )
                when {
                    compact -> drawNowPlayingCompact(canvas, pxW, pxH, density, config, palette, track, textFont, frameFont, textScale)
                    showDock -> drawNowPlayingFullWithDock(context, canvas, pxW, pxH, density, config, palette, track, apps, audioDevice, inlineDockExpanded, textFont, frameFont, textScale)
                    else -> drawNowPlayingFull(canvas, pxW, pxH, density, config, palette, track, audioDevice, textFont, frameFont, textScale)
                }
            }
            ResolvedDeckMode.MUSIC_APPS -> {
                if (compact) {
                    drawMusicAppsCompact(context, canvas, pxW, pxH, density, config, palette, apps, audioDevice, media != null, hasNotificationAccess, textFont, frameFont, textScale)
                } else {
                    drawMusicAppsFull(context, canvas, pxW, pxH, density, config, palette, apps, audioDevice, media != null, hasNotificationAccess, textFont, frameFont, textScale)
                }
            }
            ResolvedDeckMode.IDLE_MINIMAL -> {
                drawMinimalIdle(canvas, pxW, pxH, density, config, palette, hasNotificationAccess, textFont, frameFont, textScale)
            }
            ResolvedDeckMode.IDLE_STEALTH -> Unit
        }

        return bitmap
    }

    private fun buildHeaderLeftTag(
        media: MediaSnapshot,
        config: DeckConfig,
        maxNameLen: Int
    ): String {
        val lead = when {
            media.isPlaying && config.showEqualizer -> EQ_FRAMES[media.eqPhase % EQ_FRAMES.size]
            media.isPlaying -> "♪"
            else -> "▪"
        }
        val switchSuffix = if (media.sessionCount > 1) " ⇄" else ""
        val nameBudget = (maxNameLen - lead.length - switchSuffix.length).coerceAtLeast(5)
        val cleanName = truncate(media.appLabel.uppercase(), nameBudget)
        return " $lead $cleanName$switchSuffix "
    }

    private fun buildAudioRightTag(
        audioDevice: AudioDeviceState,
        config: DeckConfig,
        showDock: Boolean,
        inlineDockExpanded: Boolean = false
    ): String {
        if (showDock && inlineDockExpanded && !audioDevice.isExternalAudioConnected) {
            return " ✕ "
        }
        if (!showDock) return " APPS "
        if (!audioDevice.isExternalAudioConnected) return " APPS "
        val bat = if (config.showBtBattery && audioDevice.batteryLevel != null) {
            " ${audioDevice.batteryLevel}%"
        } else {
            ""
        }
        val dev = audioDevice.deviceLabel.take(if (bat.isNotEmpty()) 6 else 8)
        return " ◈ $dev$bat "
    }

    private fun buildTransportLabels(
        media: MediaSnapshot,
        config: DeckConfig,
        spacious: Boolean
    ): Triple<String, String, String> {
        val play = when {
            spacious && media.isPlaying -> "[ || ]"
            spacious -> "[ ▶  ]"
            media.isPlaying -> "[||]"
            else -> "[▶ ]"
        }
        if (config.smartAudiobookMode && media.isSeekOnlyControls) {
            val prev = if (spacious) "[ ${media.rewindLabel} ]" else "[${media.rewindLabel}]"
            val next = if (spacious) "[ ${media.forwardLabel} ]" else "[${media.forwardLabel}]"
            return Triple(prev, play, next)
        }
        val prev = if (spacious) "[ << ]" else "[«]"
        val next = if (spacious) "[ >> ]" else "[»]"
        return Triple(prev, play, next)
    }

    fun formatSpeedBadge(speed: Float, config: DeckConfig): String {
        if (!config.smartAudiobookMode || abs(speed - 1.0f) < 0.05f) return ""
        val formatted = if (abs(speed - speed.roundToInt()) < 0.05f) {
            "${speed.roundToInt()}x"
        } else {
            "%.2f".format(speed).trimEnd('0').trimEnd('.') + "x"
        }
        return "·$formatted"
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
        audioDevice: AudioDeviceState,
        inlineDockExpanded: Boolean,
        textFont: Typeface,
        frameFont: Typeface,
        textScale: Float
    ) {
        val b = config.borderStyle
        val pad = 6f * density
        val innerW = w - pad * 2f
        val innerH = h - pad * 2f

        val textSize = (innerH / 9.6f).coerceIn(9.8f * density, 12.8f * density)
        val framePaint = createMonoPaint(textSize, palette.textPrimary, palette.shadowColor, typeface = frameFont)
        val cellW = framePaint.measureText("M")
        val cols = (innerW / cellW).toInt().coerceAtLeast(24)

        val originX = (w - cols * cellW) / 2f
        val topBaselineY = pad + textSize * 0.85f
        val bottomBaselineY = h - pad * 0.45f
        val topLineY = topBaselineY - textSize * 0.30f
        val bottomLineY = bottomBaselineY - textSize * 0.30f

        val rightTag = buildAudioRightTag(audioDevice, config, showDock = true, inlineDockExpanded = inlineDockExpanded)
        val maxHeaderName = (cols - rightTag.length - 8).coerceIn(10, 22)
        val headerTag = buildHeaderLeftTag(media, config, maxHeaderName)
        drawFrameHeader(canvas, originX, topBaselineY, cols, cellW, b, headerTag, rightTag, framePaint, palette)

        val dividerBaselineY = h * 0.675f
        val dividerLineY = dividerBaselineY - textSize * 0.30f
        drawHorizontalDivider(canvas, originX, dividerBaselineY, cols, cellW, b, framePaint, palette)
        drawFrameBottom(canvas, originX, bottomBaselineY, cols, cellW, b, framePaint, palette)
        drawVerticalRails(canvas, originX, topBaselineY, bottomBaselineY, dividerBaselineY, cols, cellW, textSize, b, framePaint, palette)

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

        val rightStart = if (showArt) maxOf(w * 0.34f, artLeftX + artBoxSize + cellW * 1.0f) else (originX + cellW * 2f)
        val rightEnd = originX + (cols - 1.5f) * cellW
        val rightW = (rightEnd - rightStart).coerceAtLeast(cellW * 10f)

        val titlePaint = createMonoPaint(textSize * 1.02f * textScale, palette.textPrimary, palette.shadowColor, bold = true, typeface = textFont)
        val subPaint = createMonoPaint(textSize * 0.84f * textScale, palette.textSecondary, palette.shadowColor, typeface = textFont)
        val metaPaint = createMonoPaint(textSize * 0.80f, palette.accent, palette.shadowColor, typeface = frameFont)
        val titleCellW = titlePaint.measureText("M").coerceAtLeast(cellW * 0.7f)
        val maxTitleChars = (rightW / titleCellW).toInt().coerceAtLeast(8)
        val maxMetaCols = (rightW / metaPaint.measureText("M").coerceAtLeast(cellW * 0.7f)).toInt().coerceAtLeast(8)

        val speedBadge = formatSpeedBadge(media.playbackSpeed, config)
        val metaZoneH = bodyH * 0.56f
        canvas.drawText(truncate(media.title, maxTitleChars), rightStart, bodyTop + metaZoneH * 0.42f, titlePaint)
        if (config.showProgressBar && media.durationMs > 0L) {
            val timeLabel = formatTimeDisplay(media.positionMs, media.durationMs, config.timeDisplayMode) + speedBadge
            val barChars = (maxMetaCols - timeLabel.length - 3).coerceIn(4, 12)
            val bar = buildAsciiProgressBar(media.progressFraction, barChars, config.progressBarStyle)
            canvas.drawText("$bar $timeLabel", rightStart, bodyTop + metaZoneH * 0.88f, metaPaint)
        } else {
            val sub = media.artist.ifBlank { media.appLabel } + (if (speedBadge.isNotEmpty()) " $speedBadge" else "")
            canvas.drawText(truncate(sub, maxTitleChars), rightStart, bodyTop + metaZoneH * 0.88f, subPaint)
        }

        val (prevLbl, playLbl, nextLbl) = buildTransportLabels(media, config, spacious = false)
        val ctrlZoneCenterY = bodyTop + bodyH * (0.56f + 0.22f)
        val ctrlBaselineY = ctrlZoneCenterY + textSize * 0.32f
        val ctrlColW = (w * 0.66f - 10f * density) / 3f
        val ctrlStart = w * 0.34f
        val ctrlPaint = createMonoPaint(textSize * 0.92f, palette.textPrimary, palette.shadowColor, bold = true, typeface = frameFont)
        val activeCtrlPaint = createMonoPaint(textSize * 0.96f, palette.accent, palette.shadowColor, bold = true, typeface = frameFont)

        drawCentered(canvas, prevLbl, ctrlStart + ctrlColW * 0.5f, ctrlBaselineY, ctrlPaint)
        drawControlPill(canvas, ctrlStart + ctrlColW * 1.5f, ctrlZoneCenterY, (cellW * 5.6f).coerceAtMost(ctrlColW * 0.82f), textSize * 1.42f, density, palette)
        drawCentered(canvas, playLbl, ctrlStart + ctrlColW * 1.5f, ctrlBaselineY, activeCtrlPaint)
        drawCentered(canvas, nextLbl, ctrlStart + ctrlColW * 2.5f, ctrlBaselineY, ctrlPaint)

        val dockApps = apps.take(config.maxAppsShown.coerceIn(1, 6))
        val dockInteriorTop = dividerLineY + 4f * density
        val dockInteriorBottom = bottomLineY - 4f * density
        val dockInteriorH = (dockInteriorBottom - dockInteriorTop).coerceAtLeast(18f * density)
        val dockCenterY = (dockInteriorTop + dockInteriorBottom) * 0.5f
        val dockMargin = dockSidePaddingDp(dockApps.size) * density
        val dockW = (w - dockMargin * 2f).coerceAtLeast(cellW * 12f)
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
                textSize = if (dockApps.size >= 6) textSize * 0.78f else textSize * 0.84f,
                cellW = cellW,
                density = density,
                style = config.appDisplayStyle,
                palette = palette,
                compactDock = true,
                textFont = textFont,
                slotCount = dockApps.size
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
        media: MediaSnapshot,
        audioDevice: AudioDeviceState,
        textFont: Typeface,
        frameFont: Typeface,
        textScale: Float
    ) {
        val b = config.borderStyle
        val pad = 7f * density
        val innerW = w - pad * 2f
        val innerH = h - pad * 2f

        val textSize = (innerH / 8.6f).coerceIn(10f * density, 13.5f * density)
        val framePaint = createMonoPaint(textSize, palette.textPrimary, palette.shadowColor, typeface = frameFont)
        val cellW = framePaint.measureText("M")
        val cols = (innerW / cellW).toInt().coerceAtLeast(24)

        val originX = (w - cols * cellW) / 2f
        val topBaselineY = pad + textSize * 0.88f
        val bottomBaselineY = h - pad * 0.45f
        val topLineY = topBaselineY - textSize * 0.30f
        val bottomLineY = bottomBaselineY - textSize * 0.30f

        val rightTag = buildAudioRightTag(audioDevice, config, showDock = false)
        val maxHeaderName = (cols - rightTag.length - 8).coerceIn(10, 22)
        val headerTag = buildHeaderLeftTag(media, config, maxHeaderName)
        drawFrameHeader(canvas, originX, topBaselineY, cols, cellW, b, headerTag, rightTag, framePaint, palette)

        val dividerBaselineY = h * 0.72f
        val dividerLineY = dividerBaselineY - textSize * 0.30f
        drawHorizontalDivider(canvas, originX, dividerBaselineY, cols, cellW, b, framePaint, palette)
        drawFrameBottom(canvas, originX, bottomBaselineY, cols, cellW, b, framePaint, palette)
        drawVerticalRails(canvas, originX, topBaselineY, bottomBaselineY, dividerBaselineY, cols, cellW, textSize, b, framePaint, palette)

        // Body strictly inside top border stroke and divider stroke with clean breathing room
        val bodyTop = topLineY + 6f * density
        val bodyBottom = dividerLineY - 6f * density
        val bodyH = (bodyBottom - bodyTop).coerceAtLeast(textSize * 3f)

        val showArt = config.asciiArtStyle != AsciiArtStyle.HIDDEN
        val artBoxSize = (bodyH * 0.94f).coerceAtMost(innerW * 0.35f)
        val artLeftX = originX + cellW * 1.5f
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
        val textW = (textRightLimit - textX).coerceAtLeast(cellW * 8f)

        val titlePaint = createMonoPaint(textSize * 1.04f * textScale, palette.textPrimary, palette.shadowColor, bold = true, typeface = textFont)
        val artistPaint = createMonoPaint(textSize * 0.88f * textScale, palette.textSecondary, palette.shadowColor, typeface = textFont)
        val metaPaint = createMonoPaint(textSize * 0.82f, palette.accent, palette.shadowColor, typeface = frameFont)
        val maxTitleCols = (textW / titlePaint.measureText("M").coerceAtLeast(cellW * 0.7f)).toInt().coerceAtLeast(8)
        val maxMetaCols = (textW / metaPaint.measureText("M").coerceAtLeast(cellW * 0.7f)).toInt().coerceAtLeast(8)

        val speedBadge = formatSpeedBadge(media.playbackSpeed, config)
        val showProg = config.showProgressBar && media.durationMs > 0L
        val distinctArtist = media.artist.takeIf { it.isNotBlank() && !it.equals(media.appLabel, ignoreCase = true) }

        if (showProg && distinctArtist != null) {
            canvas.drawText(truncate(media.title, maxTitleCols), textX, bodyTop + bodyH * 0.27f, titlePaint)
            canvas.drawText(truncate(distinctArtist, maxTitleCols), textX, bodyTop + bodyH * 0.56f, artistPaint)

            val timeLabel = formatTimeDisplay(media.positionMs, media.durationMs, config.timeDisplayMode) + speedBadge
            val barChars = (maxMetaCols - timeLabel.length - 3).coerceIn(5, 14)
            val bar = buildAsciiProgressBar(media.progressFraction, barChars, config.progressBarStyle)
            canvas.drawText("$bar $timeLabel", textX, bodyTop + bodyH * 0.85f, metaPaint)
        } else if (showProg) {
            // No redundant app name when artist is blank (e.g. audiobooks) -> cleaner 2-line layout
            canvas.drawText(truncate(media.title, maxTitleCols), textX, bodyTop + bodyH * 0.36f, titlePaint)
            val timeLabel = formatTimeDisplay(media.positionMs, media.durationMs, config.timeDisplayMode) + speedBadge
            val barChars = (maxMetaCols - timeLabel.length - 3).coerceIn(5, 14)
            val bar = buildAsciiProgressBar(media.progressFraction, barChars, config.progressBarStyle)
            canvas.drawText("$bar $timeLabel", textX, bodyTop + bodyH * 0.74f, metaPaint)
        } else {
            canvas.drawText(truncate(media.title, maxTitleCols), textX, bodyTop + bodyH * 0.40f, titlePaint)
            val sub = (distinctArtist ?: media.appLabel) + (if (speedBadge.isNotEmpty()) " $speedBadge" else "")
            canvas.drawText(truncate(sub, maxTitleCols), textX, bodyTop + bodyH * 0.72f, artistPaint)
        }

        // Controls centered strictly inside (dividerLineY .. bottomLineY) so they NEVER overlap the bottom border
        val (prevLbl, playLbl, nextLbl) = buildTransportLabels(media, config, spacious = true)
        val ctrlInteriorTop = dividerLineY + 3f * density
        val ctrlInteriorBottom = bottomLineY - 3f * density
        val ctrlInteriorH = (ctrlInteriorBottom - ctrlInteriorTop).coerceAtLeast(textSize * 1.2f)
        val controlsBandCenterY = (ctrlInteriorTop + ctrlInteriorBottom) * 0.5f
        val textBaselineY = controlsBandCenterY + textSize * 0.34f
        val ctrlPaint = createMonoPaint(textSize * 0.96f, palette.textPrimary, palette.shadowColor, bold = true, typeface = frameFont)
        val activeCtrlPaint = createMonoPaint(textSize * 0.98f, palette.accent, palette.shadowColor, bold = true, typeface = frameFont)

        val colW = w / 3f
        val pillW = (cellW * 7.0f).coerceAtMost(colW * 0.76f)
        val pillH = minOf(textSize * 1.38f, ctrlInteriorH * 0.88f)

        drawCentered(canvas, prevLbl, colW * 0.5f, textBaselineY, ctrlPaint)
        drawControlPill(canvas, colW * 1.5f, controlsBandCenterY, pillW, pillH, density, palette)
        drawCentered(canvas, playLbl, colW * 1.5f, textBaselineY, activeCtrlPaint)
        drawCentered(canvas, nextLbl, colW * 2.5f, textBaselineY, ctrlPaint)
    }

    private fun drawNowPlayingCompact(
        canvas: Canvas,
        w: Int,
        h: Int,
        density: Float,
        config: DeckConfig,
        palette: DeckPalette,
        media: MediaSnapshot,
        textFont: Typeface,
        frameFont: Typeface,
        textScale: Float
    ) {
        val b = config.borderStyle
        val pad = 5f * density
        val innerW = w - pad * 2f
        val innerH = h - pad * 2f

        val textSize = (innerH / 4.3f).coerceIn(9.5f * density, 13f * density)
        val framePaint = createMonoPaint(textSize, palette.textPrimary, palette.shadowColor, typeface = frameFont)
        val cellW = framePaint.measureText("M")
        val cols = (innerW / cellW).toInt().coerceAtLeast(24)

        val originX = (w - cols * cellW) / 2f
        val topY = pad + textSize * 0.88f
        val bottomY = h - pad - textSize * 0.18f

        val headerTag = buildHeaderLeftTag(media, config, (cols - 10).coerceIn(8, 16))
        drawFrameHeader(canvas, originX, topY, cols, cellW, b, headerTag, null, framePaint, palette)
        drawFrameBottom(canvas, originX, bottomY, cols, cellW, b, framePaint, palette)
        drawVerticalRails(canvas, originX, topY, bottomY, null, cols, cellW, textSize, b, framePaint, palette)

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

        val titlePaint = createMonoPaint(textSize * 0.96f * textScale, palette.textPrimary, palette.shadowColor, bold = true, typeface = textFont)
        val subPaint = createMonoPaint(textSize * 0.82f, palette.textSecondary, palette.shadowColor, typeface = frameFont)
        val maxLeftChars = ((leftEndPx - textX) / titlePaint.measureText("M").coerceAtLeast(cellW * 0.7f)).toInt().coerceAtLeast(6)
        val speedBadge = formatSpeedBadge(media.playbackSpeed, config)

        canvas.drawText(truncate(media.title, maxLeftChars), textX, midY - textSize * 0.08f, titlePaint)
        val subLine = if (config.showProgressBar && media.durationMs > 0L) {
            val barLen = (maxLeftChars - speedBadge.length - 2).coerceIn(4, 9)
            buildAsciiProgressBar(media.progressFraction, barLen, config.progressBarStyle) + speedBadge
        } else {
            media.artist.ifBlank { media.appLabel } + (if (speedBadge.isNotEmpty()) " $speedBadge" else "")
        }
        canvas.drawText(truncate(subLine, maxLeftChars), textX, midY + textSize * 0.92f, subPaint)

        val rightStart = w * 0.56f
        val rightW = w * 0.44f - cellW * 1.0f
        val unit = rightW / 3.8f
        val ctrlY = midY + textSize * 0.34f
        val ctrlPaint = createMonoPaint(textSize * 0.96f, palette.textPrimary, palette.shadowColor, bold = true, typeface = frameFont)
        val accentCtrlPaint = createMonoPaint(textSize * 1.0f, palette.accent, palette.shadowColor, bold = true, typeface = frameFont)

        val prevGlyph = if (config.smartAudiobookMode && media.isSeekOnlyControls) "↺" else "«"
        val nextGlyph = if (config.smartAudiobookMode && media.isSeekOnlyControls) "↻" else "»"

        drawCentered(canvas, prevGlyph, rightStart + unit * 0.5f, ctrlY, ctrlPaint)
        drawControlPill(canvas, rightStart + unit * 1.5f, midY, unit * 0.82f, textSize * 1.45f, density, palette)
        drawCentered(canvas, if (media.isPlaying) "||" else "▶", rightStart + unit * 1.5f, ctrlY, accentCtrlPaint)
        drawCentered(canvas, nextGlyph, rightStart + unit * 2.5f, ctrlY, ctrlPaint)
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
        hasNotificationAccess: Boolean,
        textFont: Typeface,
        frameFont: Typeface,
        textScale: Float
    ) {
        val b = config.borderStyle
        val pad = 8f * density
        val innerW = w - pad * 2f
        val innerH = h - pad * 2f

        val textSize = (innerH / 8.0f).coerceIn(10.5f * density, 14f * density)
        val framePaint = createMonoPaint(textSize, palette.textPrimary, palette.shadowColor, typeface = frameFont)
        val cellW = framePaint.measureText("M")
        val cols = (innerW / cellW).toInt().coerceAtLeast(24)

        val originX = (w - cols * cellW) / 2f
        val topY = pad + textSize * 0.95f
        val bottomY = h - pad * 0.5f
        val topLineY = topY - textSize * 0.30f
        val bottomLineY = bottomY - textSize * 0.30f

        val bat = if (config.showBtBattery && audioDevice.batteryLevel != null) " ${audioDevice.batteryLevel}%" else ""
        val headerTitle = when {
            !hasNotificationAccess -> " ! SETUP NEEDED "
            audioDevice.isExternalAudioConnected -> " ◈ ${audioDevice.deviceLabel.take(10)}$bat "
            else -> " ♪ AUDIO DECK "
        }
        val rightTag = if (hasMediaSession) " ▶ NOW " else " CFG "
        drawFrameHeader(canvas, originX, topY, cols, cellW, b, headerTitle, rightTag, framePaint, palette)
        drawFrameBottom(canvas, originX, bottomY, cols, cellW, b, framePaint, palette)
        drawVerticalRails(canvas, originX, topY, bottomY, null, cols, cellW, textSize, b, framePaint, palette)

        val visibleApps = apps.take(config.maxAppsShown.coerceIn(2, 6))
        if (visibleApps.isEmpty()) {
            val hintPaint = createMonoPaint(textSize * textScale, palette.textSecondary, palette.shadowColor, typeface = textFont)
            drawCentered(canvas, "> tap header to pick apps", w * 0.5f, h * 0.56f, hintPaint)
            return
        }

        val twoRows = visibleApps.size > 2
        val colsPerRow = if (visibleApps.size > 4) 3 else 2

        val gridTop = topLineY + 6f * density
        val gridBottom = bottomLineY - 6f * density
        val gridH = (gridBottom - gridTop).coerceAtLeast(40f * density)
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
                    textSize = textSize * 0.90f,
                    cellW = cellW,
                    density = density,
                    style = config.appDisplayStyle,
                    palette = palette,
                    compactDock = false,
                    textFont = textFont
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
        hasNotificationAccess: Boolean,
        textFont: Typeface,
        frameFont: Typeface,
        textScale: Float
    ) {
        val b = config.borderStyle
        val pad = 6f * density
        val innerW = w - pad * 2f
        val innerH = h - pad * 2f

        val textSize = (innerH / 4.1f).coerceIn(10f * density, 13f * density)
        val framePaint = createMonoPaint(textSize, palette.textPrimary, palette.shadowColor, typeface = frameFont)
        val cellW = framePaint.measureText("M")
        val cols = (innerW / cellW).toInt().coerceAtLeast(24)

        val originX = (w - cols * cellW) / 2f
        val topY = pad + textSize * 0.9f
        val bottomY = h - pad * 0.45f
        val topLineY = topY - textSize * 0.30f
        val bottomLineY = bottomY - textSize * 0.30f

        val bat = if (config.showBtBattery && audioDevice.batteryLevel != null) " ${audioDevice.batteryLevel}%" else ""
        val headerTitle = when {
            !hasNotificationAccess -> " ! SETUP "
            audioDevice.isExternalAudioConnected -> " ◈ ${audioDevice.deviceLabel.take(8)}$bat "
            else -> " ♪ APPS "
        }
        val rightTag = if (hasMediaSession) " ▶ " else " CFG "
        drawFrameHeader(canvas, originX, topY, cols, cellW, b, headerTitle, rightTag, framePaint, palette)
        drawFrameBottom(canvas, originX, bottomY, cols, cellW, b, framePaint, palette)
        drawVerticalRails(canvas, originX, topY, bottomY, null, cols, cellW, textSize, b, framePaint, palette)

        val visibleApps = apps.take(config.maxAppsShown.coerceIn(1, 6))
        val innerTop = topLineY + 4f * density
        val innerBottom = bottomLineY - 4f * density
        val cy = (innerTop + innerBottom) * 0.5f
        if (visibleApps.isEmpty()) {
            val hintPaint = createMonoPaint(textSize * 0.92f * textScale, palette.textSecondary, palette.shadowColor, typeface = textFont)
            drawCentered(canvas, "> configure apps", w * 0.5f, cy + textSize * 0.25f, hintPaint)
            return
        }

        val sideMargin = dockSidePaddingDp(visibleApps.size) * density
        val usableW = (w - sideMargin * 2f).coerceAtLeast(cellW * 12f)
        val slotW = usableW / visibleApps.size
        val slotH = (innerBottom - innerTop).coerceAtLeast(18f * density)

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
                textSize = if (visibleApps.size >= 6) textSize * 0.78f else textSize * 0.86f,
                cellW = cellW,
                density = density,
                style = config.appDisplayStyle,
                palette = palette,
                compactDock = true,
                textFont = textFont,
                slotCount = visibleApps.size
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
        compactDock: Boolean,
        textFont: Typeface,
        slotCount: Int = 4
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

        val appPaint = createMonoPaint(textSize, palette.textPrimary, palette.shadowColor, bold = true, typeface = textFont)
        val bracketPaint = createMonoPaint(textSize, palette.accent, palette.shadowColor, typeface = textFont)

        when (effectiveStyle) {
            AppDisplayStyle.ICON_ONLY,
            AppDisplayStyle.ICON_TINTED -> {
                val pillPad = if (slotCount >= 6) 2.5f * density else 3.5f * density
                val maxIconByHeight = (slotH - pillPad * 2f).coerceAtLeast(14f * density)
                val maxIconCap = when {
                    !compactDock -> 30f * density
                    slotCount >= 6 -> 20.5f * density
                    else -> 23f * density
                }
                val iconSize = minOf(maxIconByHeight, slotW * 0.68f, maxIconCap)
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
                val iconSize = minOf(slotH * 0.72f, if (compactDock) 18f * density else 23f * density)
                val gap = 4f * density
                val maxChars = (((slotW * 0.88f - iconSize - gap) / cellW).toInt()).coerceAtLeast(3)
                val label = truncate(app.label.uppercase(), maxChars)
                val labelW = appPaint.measureText(label)
                val contentW = iconSize + gap + labelW
                val pillW = (contentW + 10f * density).coerceAtMost(slotW * 0.92f)
                val pillH = minOf(slotH, maxOf(iconSize + 6f * density, textSize * 1.5f))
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
                drawControlPill(canvas, cx, cy, pillW, minOf(slotH, textSize * 1.48f), density, palette)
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
        when (config.asciiArtStyle) {
            AsciiArtStyle.ACTUAL_THUMBNAIL -> {
                drawActualThumbnailBox(canvas, bitmap, left, top, boxSize, density, palette)
            }
            AsciiArtStyle.HALF_BLOCK -> {
                val cols = (rows * 1.65f).roundToInt().coerceAtLeast(8)
                val grid = AsciiArtConverter.fromBitmapHalfBlock(
                    bitmap = bitmap,
                    cols = cols,
                    rows = rows,
                    colorMode = config.asciiColorMode,
                    isDarkSurface = palette.isDark
                )
                drawHalfBlockArtBox(canvas, grid, left, top, boxSize, density, palette)
            }
            else -> {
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
        }
    }

    private fun drawHalfBlockArtBox(
        canvas: Canvas,
        grid: HalfBlockGrid,
        left: Float,
        top: Float,
        boxSize: Float,
        density: Float,
        palette: DeckPalette
    ) {
        val rect = RectF(left, top, left + boxSize, top + boxSize)
        val radius = 6f * density
        if (grid.height == 0 || grid.width == 0) {
            drawActualThumbnailBox(canvas, null, left, top, boxSize, density, palette)
            return
        }

        val saveCount = canvas.save()
        val clipPath = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        canvas.clipPath(clipPath)

        val cellW = boxSize / grid.width.toFloat()
        val halfH = boxSize / (grid.height * 2f)
        val paint = Paint().apply { style = Paint.Style.FILL }
        val baseDark = if (palette.isDark) Color.rgb(18, 18, 20) else Color.rgb(242, 240, 245)

        grid.rows.forEachIndexed { r, row ->
            val yTop = top + (r * 2) * halfH
            val yBot = yTop + halfH
            row.forEachIndexed { c, cell ->
                val x = left + c * cellW
                paint.color = cell.topArgb ?: ColorUtils.blendARGB(baseDark, palette.accent, cell.topIntensity)
                canvas.drawRect(x, yTop, x + cellW + 0.5f, yBot + 0.5f, paint)

                paint.color = cell.bottomArgb ?: ColorUtils.blendARGB(baseDark, palette.accent, cell.bottomIntensity)
                canvas.drawRect(x, yBot, x + cellW + 0.5f, yBot + halfH + 0.5f, paint)
            }
        }
        canvas.restoreToCount(saveCount)

        val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorUtils.setAlphaComponent(palette.border, 130)
            style = Paint.Style.STROKE
            strokeWidth = 1f * density
        }
        canvas.drawRoundRect(rect, radius, radius, framePaint)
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
            val clipPath = Path().apply {
                addRoundRect(rect, radius, radius, Path.Direction.CW)
            }
            canvas.clipPath(clipPath)

            val srcSize = minOf(bitmap.width, bitmap.height)
            val srcLeft = (bitmap.width - srcSize) / 2
            val srcTop = (bitmap.height - srcSize) / 2
            val srcRect = Rect(srcLeft, srcTop, srcLeft + srcSize, srcTop + srcSize)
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
        hasNotificationAccess: Boolean,
        textFont: Typeface,
        frameFont: Typeface,
        textScale: Float
    ) {
        val b = config.borderStyle
        val pad = 8f * density
        val innerW = w - pad * 2f
        val textSize = (h / 5.2f).coerceIn(10.5f * density, 13.5f * density)
        val framePaint = createMonoPaint(textSize, palette.textPrimary, palette.shadowColor, typeface = frameFont)
        val cellW = framePaint.measureText("M")
        val cols = (innerW / cellW).toInt().coerceAtLeast(22)

        val originX = (w - cols * cellW) / 2f
        val topY = pad + textSize * 0.95f
        val bottomY = h - pad - textSize * 0.25f

        drawFrameHeader(canvas, originX, topY, cols, cellW, b, " ♪ MONODECK ", " IDLE ", framePaint, palette)
        drawFrameBottom(canvas, originX, bottomY, cols, cellW, b, framePaint, palette)
        drawVerticalRails(canvas, originX, topY, bottomY, null, cols, cellW, textSize, b, framePaint, palette)

        val midY = (topY + bottomY) * 0.5f + textSize * 0.22f
        val msgPaint = createMonoPaint(textSize * 0.95f * textScale, palette.textSecondary, palette.shadowColor, typeface = textFont)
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
        palette: DeckPalette,
        frameFont: Typeface
    ) {
        val paint = createMonoPaint(11f * density, ColorUtils.setAlphaComponent(palette.accent, 64), Color.TRANSPARENT, typeface = frameFont)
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
        val maxLeft = if (rightFull != null) (cols - rightFull.length - 5).coerceAtLeast(4) else (cols - 5).coerceAtLeast(4)
        val leftText = leftFull.take(maxLeft)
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
            val c = sb[i]
            val paint = when {
                i in leftStart until (leftStart + leftText.length) -> accentPaint
                rightStart > 0 && rightFull != null && i in rightStart until (rightStart + rightFull.length) -> rightPaint
                else -> borderPaint
            }
            // Draw equalizer bars slightly narrower with crisp gaps so bars don't merge into a solid block
            if (c in '\u2581'..'\u2588') {
                val level = (c.code - 0x2580) / 8f
                val barMaxH = basePaint.textSize * 0.74f
                val barH = (barMaxH * level).coerceAtLeast(1.5f)
                val barLeft = originX + i * cellW + cellW * 0.16f
                val barRight = originX + (i + 1) * cellW - cellW * 0.16f
                val barBottom = y - basePaint.textSize * 0.04f
                canvas.drawRect(barLeft, barBottom - barH, barRight, barBottom, accentPaint)
            } else {
                canvas.drawText(c.toString(), originX + i * cellW, y, paint)
            }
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
            val nearDivider = skipY != null && abs(y - skipY) < step * 0.6f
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
        bold: Boolean = false,
        typeface: Typeface = Typeface.MONOSPACE
    ): Paint {
        return Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            this.typeface = typeface
            textSize = sizePx
            this.color = color
            isFakeBoldText = bold
            if (shadowColor != Color.TRANSPARENT) {
                setShadowLayer(3f, 0f, 1f, shadowColor)
            }
        }
    }

    private fun drawAmbientArtGlow(
        canvas: Canvas,
        bitmap: Bitmap,
        cardRect: RectF,
        cardRadius: Float,
        palette: DeckPalette
    ) {
        val sample = runCatching { Bitmap.createScaledBitmap(bitmap, 4, 4, true) }.getOrNull() ?: return
        val leftColor = sample.getPixel(1, 1)
        val rightColor = sample.getPixel(2, 2)
        if (sample !== bitmap) sample.recycle()

        val saveCount = canvas.save()
        val clipPath = Path().apply { addRoundRect(cardRect, cardRadius, cardRadius, Path.Direction.CW) }
        canvas.clipPath(clipPath)

        val alphaPrimary = if (palette.isDark) 78 else 52
        val alphaSecondary = if (palette.isDark) 44 else 28

        val radial = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cardRect.width() * 0.22f,
                cardRect.height() * 0.42f,
                cardRect.width() * 0.72f,
                intArrayOf(
                    ColorUtils.setAlphaComponent(leftColor, alphaPrimary),
                    ColorUtils.setAlphaComponent(rightColor, alphaSecondary),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(cardRect, radial)

        val subtleWash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, cardRect.width(), cardRect.height(),
                ColorUtils.setAlphaComponent(palette.accent, if (palette.isDark) 26 else 18),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(cardRect, subtleWash)
        canvas.restoreToCount(saveCount)
    }

    fun buildAsciiProgressBar(
        fraction: Float,
        slots: Int,
        style: ProgressBarStyle = ProgressBarStyle.BLOCKS
    ): String {
        val safeSlots = slots.coerceAtLeast(3)
        val clamped = fraction.coerceIn(0f, 1f)
        val filled = (clamped * safeSlots).roundToInt().coerceIn(0, safeSlots)
        val body = when (style) {
            ProgressBarStyle.BLOCKS -> "█".repeat(filled) + "░".repeat(safeSlots - filled)
            ProgressBarStyle.THIN_LINE -> "━".repeat(filled) + "─".repeat(safeSlots - filled)
            ProgressBarStyle.DOTS -> "●".repeat(filled) + "○".repeat(safeSlots - filled)
            ProgressBarStyle.CLI_ARROW -> when {
                filled == 0 -> ">" + "-".repeat(safeSlots - 1)
                filled >= safeSlots -> "=".repeat(safeSlots - 1) + ">"
                else -> "=".repeat(filled - 1) + ">" + "-".repeat(safeSlots - filled)
            }
        }
        return "[$body]"
    }

    fun formatTimeDisplay(positionMs: Long, durationMs: Long, mode: TimeDisplayMode): String {
        return when (mode) {
            TimeDisplayMode.ELAPSED -> formatDuration(positionMs)
            TimeDisplayMode.REMAINING -> {
                val rem = (durationMs - positionMs).coerceAtLeast(0L)
                "-${formatDuration(rem)}"
            }
            TimeDisplayMode.PERCENT -> {
                val pct = if (durationMs > 0L) {
                    ((positionMs.toFloat() / durationMs.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
                } else 0
                "$pct%"
            }
        }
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

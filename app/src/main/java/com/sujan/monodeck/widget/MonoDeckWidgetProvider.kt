package com.sujan.monodeck.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.sujan.monodeck.R
import com.sujan.monodeck.data.AudioDeviceState
import com.sujan.monodeck.data.DeckPreferences
import com.sujan.monodeck.data.DeckRuntimeStore
import com.sujan.monodeck.data.DeckStateResolver
import com.sujan.monodeck.data.MediaSnapshot
import com.sujan.monodeck.data.MusicAppInfo
import com.sujan.monodeck.data.MusicAppRepository
import com.sujan.monodeck.data.PlayingDockMode
import com.sujan.monodeck.data.ResolvedDeckMode
import com.sujan.monodeck.media.AudioOutputMonitor
import com.sujan.monodeck.media.MediaMonitorService
import com.sujan.monodeck.render.AsciiWidgetRenderer
import com.sujan.monodeck.ui.MainActivity
import com.sujan.monodeck.ui.OutputSwitcherActivity

class MonoDeckWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        updateWidgets(context, appWidgetManager, appWidgetIds)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        updateWidgets(context, appWidgetManager, intArrayOf(appWidgetId))
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        val prefs = DeckPreferences(context)
        appWidgetIds.forEach { prefs.clearWidgetProfile(it) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_PLAY_PAUSE -> MediaMonitorService.instance?.handlePlayPause()
            ACTION_NEXT -> MediaMonitorService.instance?.handleNext()
            ACTION_PREV -> MediaMonitorService.instance?.handlePrevious()
            ACTION_CYCLE_SESSION -> MediaMonitorService.instance?.cycleNextSession()
            ACTION_TOGGLE_APPS -> {
                DeckRuntimeStore.manualAppsOverride = true
                updateAllWidgets(context)
            }
            ACTION_TOGGLE_INLINE_DOCK -> {
                DeckRuntimeStore.inlineDockExpanded = !DeckRuntimeStore.inlineDockExpanded
                updateAllWidgets(context)
            }
            ACTION_BACK_TO_MEDIA -> {
                val hasMedia = DeckRuntimeStore.currentMedia != null
                if (hasMedia && DeckRuntimeStore.manualAppsOverride) {
                    DeckRuntimeStore.manualAppsOverride = false
                    updateAllWidgets(context)
                }
            }
            ACTION_IDLE_TAP -> {
                DeckRuntimeStore.manualAppsOverride = true
                updateAllWidgets(context)
            }
            ACTION_REFRESH,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                updateAllWidgets(context)
            }
        }
    }

    companion object {
        const val ACTION_PLAY_PAUSE = "com.sujan.monodeck.ACTION_PLAY_PAUSE"
        const val ACTION_NEXT = "com.sujan.monodeck.ACTION_NEXT"
        const val ACTION_PREV = "com.sujan.monodeck.ACTION_PREV"
        const val ACTION_CYCLE_SESSION = "com.sujan.monodeck.ACTION_CYCLE_SESSION"
        const val ACTION_TOGGLE_APPS = "com.sujan.monodeck.ACTION_TOGGLE_APPS"
        const val ACTION_TOGGLE_INLINE_DOCK = "com.sujan.monodeck.ACTION_TOGGLE_INLINE_DOCK"
        const val ACTION_BACK_TO_MEDIA = "com.sujan.monodeck.ACTION_BACK_TO_MEDIA"
        const val ACTION_IDLE_TAP = "com.sujan.monodeck.ACTION_IDLE_TAP"
        const val ACTION_REFRESH = "com.sujan.monodeck.ACTION_REFRESH"

        fun getPlacedWidgetIds(context: Context): IntArray {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, MonoDeckWidgetProvider::class.java)
            return appWidgetManager.getAppWidgetIds(component)
        }

        fun updateAllWidgets(context: Context) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val ids = getPlacedWidgetIds(context)
            if (ids.isNotEmpty()) {
                updateWidgets(context, appWidgetManager, ids)
            }
        }

        fun updateWidgets(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray
        ) {
            val prefs = DeckPreferences(context)
            val appRepo = MusicAppRepository(context)
            val hasAccess = MediaMonitorService.isNotificationAccessEnabled(context)
            val mruMap = prefs.getAppMruMap()

            val audioState = runCatching { AudioOutputMonitor(context) {}.currentState() }
                .getOrDefault(DeckRuntimeStore.audioDevice)
            DeckRuntimeStore.audioDevice = audioState

            val media = DeckRuntimeStore.currentMedia

            for (widgetId in appWidgetIds) {
                // Per-widget independent profile (falls back to global default if uncustomized)
                val config = prefs.loadForWidget(widgetId)
                val mode = DeckStateResolver.resolve(
                    config = config,
                    media = media,
                    audioDevice = audioState,
                    manualAppsOverride = DeckRuntimeStore.manualAppsOverride
                )

                val options = appWidgetManager.getAppWidgetOptions(widgetId)
                val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 280).coerceAtLeast(180)
                val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 130).coerceAtLeast(52)
                val compact = DeckStateResolver.isCompactLayout(config.layoutMode, minH)

                val inlineExpanded = DeckRuntimeStore.inlineDockExpanded
                val needApps = mode == ResolvedDeckMode.MUSIC_APPS ||
                    (mode == ResolvedDeckMode.NOW_PLAYING && !compact &&
                        (config.playingDockMode != PlayingDockMode.SEPARATE || (inlineExpanded && config.inlineDockOnTap)))

                val apps = if (needApps) {
                    appRepo.getFastSelectedMusicApps(config, mruMap)
                } else {
                    emptyList()
                }

                val showDock = DeckStateResolver.shouldShowPlayingDock(
                    config = config,
                    audioDevice = audioState,
                    compact = compact,
                    hasApps = apps.isNotEmpty(),
                    inlineDockExpanded = inlineExpanded
                )

                val bitmap = AsciiWidgetRenderer.render(
                    context = context,
                    config = config,
                    mode = mode,
                    compact = compact,
                    widthDp = minW,
                    heightDp = minH,
                    media = media,
                    apps = apps,
                    audioDevice = audioState,
                    hasNotificationAccess = hasAccess,
                    inlineDockExpanded = inlineExpanded
                )

                val views = buildRemoteViews(
                    context = context,
                    mode = mode,
                    compact = compact,
                    showDock = showDock,
                    inlineDockOnTap = config.inlineDockOnTap,
                    inlineDockExpanded = inlineExpanded,
                    maxAppsShown = config.maxAppsShown,
                    media = media,
                    apps = apps,
                    audioDevice = audioState,
                    hasAccess = hasAccess,
                    widgetId = widgetId
                )
                views.setImageViewBitmap(R.id.widget_canvas, bitmap)
                appWidgetManager.updateAppWidget(widgetId, views)
            }
        }

        private fun buildRemoteViews(
            context: Context,
            mode: ResolvedDeckMode,
            compact: Boolean,
            showDock: Boolean,
            inlineDockOnTap: Boolean,
            inlineDockExpanded: Boolean,
            maxAppsShown: Int,
            media: MediaSnapshot?,
            apps: List<MusicAppInfo>,
            audioDevice: AudioDeviceState,
            hasAccess: Boolean,
            widgetId: Int
        ): RemoteViews {
            return when (mode) {
                ResolvedDeckMode.NOW_PLAYING -> {
                    val openAppIntent = launchAppActivityIntent(
                        context = context,
                        packageName = media?.packageName,
                        requestCode = widgetId * 30 + 1
                    )
                    val headerLeftIntent = if ((media?.sessionCount ?: 1) > 1) {
                        actionIntent(context, ACTION_CYCLE_SESSION, widgetId * 30 + 7)
                    } else {
                        openAppIntent
                    }
                    when {
                        compact -> RemoteViews(context.packageName, R.layout.widget_playing_compact).apply {
                            setOnClickPendingIntent(R.id.btn_open_app, openAppIntent)
                            setOnClickPendingIntent(R.id.btn_prev, actionIntent(context, ACTION_PREV, widgetId * 30 + 2))
                            setOnClickPendingIntent(R.id.btn_play_pause, actionIntent(context, ACTION_PLAY_PAUSE, widgetId * 30 + 3))
                            setOnClickPendingIntent(R.id.btn_next, actionIntent(context, ACTION_NEXT, widgetId * 30 + 4))
                            setOnClickPendingIntent(R.id.btn_toggle_apps, actionIntent(context, ACTION_TOGGLE_APPS, widgetId * 30 + 5))
                        }
                        showDock -> buildPlayingWithDockViews(
                            context = context,
                            openAppIntent = openAppIntent,
                            headerLeftIntent = headerLeftIntent,
                            headerRightIntent = when {
                                audioDevice.isExternalAudioConnected -> outputSwitcherPendingIntent(context, widgetId * 30 + 8)
                                inlineDockExpanded && inlineDockOnTap -> actionIntent(context, ACTION_TOGGLE_INLINE_DOCK, widgetId * 30 + 9)
                                else -> actionIntent(context, ACTION_TOGGLE_APPS, widgetId * 30 + 2)
                            },
                            apps = apps.take(maxAppsShown.coerceIn(1, 6)),
                            widgetId = widgetId
                        )
                        else -> RemoteViews(context.packageName, R.layout.widget_playing_full).apply {
                            setOnClickPendingIntent(R.id.btn_open_app_header, headerLeftIntent)
                            setOnClickPendingIntent(
                                R.id.btn_toggle_apps,
                                if (inlineDockOnTap) {
                                    actionIntent(context, ACTION_TOGGLE_INLINE_DOCK, widgetId * 30 + 9)
                                } else {
                                    actionIntent(context, ACTION_TOGGLE_APPS, widgetId * 30 + 2)
                                }
                            )
                            setOnClickPendingIntent(R.id.btn_open_app, openAppIntent)
                            setOnClickPendingIntent(R.id.btn_prev, actionIntent(context, ACTION_PREV, widgetId * 30 + 4))
                            setOnClickPendingIntent(R.id.btn_play_pause, actionIntent(context, ACTION_PLAY_PAUSE, widgetId * 30 + 5))
                            setOnClickPendingIntent(R.id.btn_next, actionIntent(context, ACTION_NEXT, widgetId * 30 + 6))
                        }
                    }
                }
                ResolvedDeckMode.MUSIC_APPS -> {
                    val hasMedia = media != null && DeckRuntimeStore.manualAppsOverride
                    if (compact) {
                        buildAppsCompactViews(context, apps, hasMedia, widgetId)
                    } else {
                        buildAppsFullViews(context, apps, hasMedia, widgetId)
                    }
                }
                ResolvedDeckMode.IDLE_MINIMAL,
                ResolvedDeckMode.IDLE_STEALTH -> {
                    RemoteViews(context.packageName, R.layout.widget_idle).apply {
                        val tapIntent = if (!hasAccess) {
                            settingsPendingIntent(context, widgetId, widgetId * 30 + 1)
                        } else {
                            actionIntent(context, ACTION_IDLE_TAP, widgetId * 30 + 1)
                        }
                        setOnClickPendingIntent(R.id.btn_idle_tap, tapIntent)
                    }
                }
            }
        }

        private fun buildPlayingWithDockViews(
            context: Context,
            openAppIntent: PendingIntent,
            headerLeftIntent: PendingIntent,
            headerRightIntent: PendingIntent,
            apps: List<MusicAppInfo>,
            widgetId: Int
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_playing_full_with_dock)
            views.setOnClickPendingIntent(R.id.btn_open_app_header, headerLeftIntent)
            views.setOnClickPendingIntent(R.id.btn_toggle_apps, headerRightIntent)
            views.setOnClickPendingIntent(R.id.btn_open_app, openAppIntent)
            views.setOnClickPendingIntent(R.id.btn_open_app_meta, openAppIntent)
            views.setOnClickPendingIntent(R.id.btn_prev, actionIntent(context, ACTION_PREV, widgetId * 30 + 4))
            views.setOnClickPendingIntent(R.id.btn_play_pause, actionIntent(context, ACTION_PLAY_PAUSE, widgetId * 30 + 5))
            views.setOnClickPendingIntent(R.id.btn_next, actionIntent(context, ACTION_NEXT, widgetId * 30 + 6))

            val density = context.resources.displayMetrics.density
            val sidePadPx = (AsciiWidgetRenderer.dockSidePaddingDp(apps.size) * density).toInt()
            val bottomPadPx = (7f * density).toInt()
            views.setViewPadding(R.id.dock_apps_row, sidePadPx, 0, sidePadPx, bottomPadPx)

            val slotIds = intArrayOf(
                R.id.dock_slot_0,
                R.id.dock_slot_1,
                R.id.dock_slot_2,
                R.id.dock_slot_3,
                R.id.dock_slot_4,
                R.id.dock_slot_5
            )
            val btnIds = intArrayOf(
                R.id.btn_dock_app_0,
                R.id.btn_dock_app_1,
                R.id.btn_dock_app_2,
                R.id.btn_dock_app_3,
                R.id.btn_dock_app_4,
                R.id.btn_dock_app_5
            )

            slotIds.forEachIndexed { idx, slotId ->
                val app = apps.getOrNull(idx)
                if (app != null) {
                    views.setViewVisibility(slotId, View.VISIBLE)
                    views.setOnClickPendingIntent(
                        btnIds[idx],
                        launchAppActivityIntent(context, app.packageName, widgetId * 30 + 10 + idx)
                    )
                } else {
                    views.setViewVisibility(slotId, View.GONE)
                }
            }
            return views
        }

        private fun buildAppsFullViews(
            context: Context,
            apps: List<MusicAppInfo>,
            canReturnToMedia: Boolean,
            widgetId: Int
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_apps_full)
            views.setOnClickPendingIntent(R.id.btn_open_settings, settingsPendingIntent(context, widgetId, widgetId * 30 + 1))
            views.setOnClickPendingIntent(
                R.id.btn_back_to_media,
                if (canReturnToMedia) {
                    actionIntent(context, ACTION_BACK_TO_MEDIA, widgetId * 30 + 2)
                } else {
                    settingsPendingIntent(context, widgetId, widgetId * 30 + 2)
                }
            )

            val row0Ids = intArrayOf(R.id.btn_app_0, R.id.btn_app_1, R.id.btn_app_2)
            val row1Ids = intArrayOf(R.id.btn_app_3, R.id.btn_app_4, R.id.btn_app_5)

            val visible = apps.take(6)
            val twoRows = visible.size > 2
            val colsPerRow = if (visible.size > 4) 3 else 2

            val row0Apps = visible.take(colsPerRow)
            val row1Apps = if (twoRows) visible.drop(colsPerRow).take(colsPerRow) else emptyList()

            views.setViewVisibility(R.id.apps_row_0, if (row0Apps.isNotEmpty()) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.apps_row_1, if (row1Apps.isNotEmpty()) View.VISIBLE else View.GONE)

            bindAppRow(context, views, row0Ids, row0Apps, widgetId * 30 + 10)
            bindAppRow(context, views, row1Ids, row1Apps, widgetId * 30 + 20)
            return views
        }

        private fun buildAppsCompactViews(
            context: Context,
            apps: List<MusicAppInfo>,
            canReturnToMedia: Boolean,
            widgetId: Int
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_apps_compact)
            views.setOnClickPendingIntent(R.id.btn_open_settings, settingsPendingIntent(context, widgetId, widgetId * 30 + 1))
            views.setOnClickPendingIntent(
                R.id.btn_back_to_media,
                if (canReturnToMedia) {
                    actionIntent(context, ACTION_BACK_TO_MEDIA, widgetId * 30 + 2)
                } else {
                    settingsPendingIntent(context, widgetId, widgetId * 30 + 2)
                }
            )

            val visible = apps.take(6)
            val density = context.resources.displayMetrics.density
            val sidePadPx = (AsciiWidgetRenderer.dockSidePaddingDp(visible.size) * density).toInt()
            views.setViewPadding(R.id.compact_apps_row, sidePadPx, 0, sidePadPx, 0)

            val ids = intArrayOf(
                R.id.btn_app_0,
                R.id.btn_app_1,
                R.id.btn_app_2,
                R.id.btn_app_3,
                R.id.btn_app_4,
                R.id.btn_app_5
            )
            bindAppRow(context, views, ids, visible, widgetId * 30 + 10)
            return views
        }

        private fun bindAppRow(
            context: Context,
            views: RemoteViews,
            slotIds: IntArray,
            rowApps: List<MusicAppInfo>,
            requestBase: Int
        ) {
            slotIds.forEachIndexed { idx, viewId ->
                val app = rowApps.getOrNull(idx)
                if (app != null) {
                    views.setViewVisibility(viewId, View.VISIBLE)
                    views.setOnClickPendingIntent(
                        viewId,
                        launchAppActivityIntent(context, app.packageName, requestBase + idx)
                    )
                } else {
                    views.setViewVisibility(viewId, View.GONE)
                }
            }
        }

        private fun actionIntent(context: Context, action: String, requestCode: Int): PendingIntent {
            val intent = Intent(context, MonoDeckWidgetProvider::class.java).apply {
                this.action = action
            }
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun outputSwitcherPendingIntent(context: Context, requestCode: Int): PendingIntent {
            val intent = Intent(context, OutputSwitcherActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun launchAppActivityIntent(
            context: Context,
            packageName: String?,
            requestCode: Int
        ): PendingIntent {
            val launchIntent = if (!packageName.isNullOrBlank()) {
                context.packageManager.getLaunchIntentForPackage(packageName)?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
            } else {
                null
            }

            val targetIntent = launchIntent ?: Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            return PendingIntent.getActivity(
                context,
                requestCode,
                targetIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun settingsPendingIntent(context: Context, widgetId: Int, requestCode: Int): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            }
            return PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}

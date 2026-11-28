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
import com.sujan.monodeck.data.DeckPreferences
import com.sujan.monodeck.data.DeckRuntimeStore
import com.sujan.monodeck.data.DeckStateResolver
import com.sujan.monodeck.data.MusicAppInfo
import com.sujan.monodeck.data.MusicAppRepository
import com.sujan.monodeck.data.ResolvedDeckMode
import com.sujan.monodeck.media.AudioOutputMonitor
import com.sujan.monodeck.media.MediaMonitorService
import com.sujan.monodeck.render.AsciiWidgetRenderer
import com.sujan.monodeck.ui.MainActivity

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

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_PLAY_PAUSE -> {
                val service = MediaMonitorService.instance
                if (service != null) {
                    service.handlePlayPause()
                } else {
                    openSettings(context)
                }
            }
            ACTION_NEXT -> MediaMonitorService.instance?.handleNext()
            ACTION_PREV -> MediaMonitorService.instance?.handlePrevious()
            ACTION_OPEN_MEDIA_APP -> {
                val service = MediaMonitorService.instance
                if (service != null) {
                    service.handleOpenActiveApp()
                } else {
                    val pkg = DeckRuntimeStore.currentMedia?.packageName
                    if (!pkg.isNullOrBlank()) {
                        MediaMonitorService.launchPackage(context, pkg)
                    } else {
                        openSettings(context)
                    }
                }
            }
            ACTION_LAUNCH_APP -> {
                val pkg = intent.getStringExtra(EXTRA_PACKAGE_NAME)
                if (!pkg.isNullOrBlank()) {
                    DeckRuntimeStore.manualAppsOverride = false
                    MediaMonitorService.launchPackage(context, pkg)
                    updateAllWidgets(context)
                }
            }
            ACTION_TOGGLE_APPS -> {
                DeckRuntimeStore.manualAppsOverride = true
                updateAllWidgets(context)
            }
            ACTION_BACK_TO_MEDIA -> {
                val hasMedia = DeckRuntimeStore.currentMedia != null
                if (hasMedia && DeckRuntimeStore.manualAppsOverride) {
                    DeckRuntimeStore.manualAppsOverride = false
                    updateAllWidgets(context)
                } else {
                    openSettings(context)
                }
            }
            ACTION_IDLE_TAP -> {
                if (!MediaMonitorService.isNotificationAccessEnabled(context)) {
                    openSettings(context)
                } else {
                    DeckRuntimeStore.manualAppsOverride = true
                    updateAllWidgets(context)
                }
            }
            ACTION_REFRESH,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                updateAllWidgets(context)
            }
        }
    }

    private fun openSettings(context: Context) {
        val i = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(i) }
    }

    companion object {
        const val ACTION_PLAY_PAUSE = "com.sujan.monodeck.ACTION_PLAY_PAUSE"
        const val ACTION_NEXT = "com.sujan.monodeck.ACTION_NEXT"
        const val ACTION_PREV = "com.sujan.monodeck.ACTION_PREV"
        const val ACTION_OPEN_MEDIA_APP = "com.sujan.monodeck.ACTION_OPEN_MEDIA_APP"
        const val ACTION_LAUNCH_APP = "com.sujan.monodeck.ACTION_LAUNCH_APP"
        const val ACTION_TOGGLE_APPS = "com.sujan.monodeck.ACTION_TOGGLE_APPS"
        const val ACTION_BACK_TO_MEDIA = "com.sujan.monodeck.ACTION_BACK_TO_MEDIA"
        const val ACTION_IDLE_TAP = "com.sujan.monodeck.ACTION_IDLE_TAP"
        const val ACTION_REFRESH = "com.sujan.monodeck.ACTION_REFRESH"
        const val EXTRA_PACKAGE_NAME = "extra_package_name"

        fun updateAllWidgets(context: Context) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, MonoDeckWidgetProvider::class.java)
            val ids = appWidgetManager.getAppWidgetIds(component)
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
            val config = prefs.load()
            val appRepo = MusicAppRepository(context)
            val hasAccess = MediaMonitorService.isNotificationAccessEnabled(context)

            // Refresh live audio output state even if service hasn't fired yet
            val audioState = runCatching { AudioOutputMonitor(context) {}.currentState() }
                .getOrDefault(DeckRuntimeStore.audioDevice)
            DeckRuntimeStore.audioDevice = audioState

            val media = DeckRuntimeStore.currentMedia
            val mode = DeckStateResolver.resolve(
                config = config,
                media = media,
                audioDevice = audioState,
                manualAppsOverride = DeckRuntimeStore.manualAppsOverride
            )
            val apps = if (mode == ResolvedDeckMode.MUSIC_APPS) {
                appRepo.getSelectedMusicApps(config)
            } else {
                emptyList()
            }

            for (widgetId in appWidgetIds) {
                val options = appWidgetManager.getAppWidgetOptions(widgetId)
                val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 280).coerceAtLeast(180)
                val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 130).coerceAtLeast(52)
                val compact = DeckStateResolver.isCompactLayout(config.layoutMode, minH)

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
                    hasNotificationAccess = hasAccess
                )

                val views = buildRemoteViews(context, mode, compact, apps, widgetId)
                views.setImageViewBitmap(R.id.widget_canvas, bitmap)
                appWidgetManager.updateAppWidget(widgetId, views)
            }
        }

        private fun buildRemoteViews(
            context: Context,
            mode: ResolvedDeckMode,
            compact: Boolean,
            apps: List<MusicAppInfo>,
            widgetId: Int
        ): RemoteViews {
            return when (mode) {
                ResolvedDeckMode.NOW_PLAYING -> {
                    if (compact) {
                        RemoteViews(context.packageName, R.layout.widget_playing_compact).apply {
                            setOnClickPendingIntent(R.id.btn_open_app, actionIntent(context, ACTION_OPEN_MEDIA_APP, widgetId * 20 + 1))
                            setOnClickPendingIntent(R.id.btn_prev, actionIntent(context, ACTION_PREV, widgetId * 20 + 2))
                            setOnClickPendingIntent(R.id.btn_play_pause, actionIntent(context, ACTION_PLAY_PAUSE, widgetId * 20 + 3))
                            setOnClickPendingIntent(R.id.btn_next, actionIntent(context, ACTION_NEXT, widgetId * 20 + 4))
                            setOnClickPendingIntent(R.id.btn_toggle_apps, actionIntent(context, ACTION_TOGGLE_APPS, widgetId * 20 + 5))
                        }
                    } else {
                        RemoteViews(context.packageName, R.layout.widget_playing_full).apply {
                            setOnClickPendingIntent(R.id.btn_open_app_header, actionIntent(context, ACTION_OPEN_MEDIA_APP, widgetId * 20 + 1))
                            setOnClickPendingIntent(R.id.btn_toggle_apps, actionIntent(context, ACTION_TOGGLE_APPS, widgetId * 20 + 2))
                            setOnClickPendingIntent(R.id.btn_open_app, actionIntent(context, ACTION_OPEN_MEDIA_APP, widgetId * 20 + 3))
                            setOnClickPendingIntent(R.id.btn_prev, actionIntent(context, ACTION_PREV, widgetId * 20 + 4))
                            setOnClickPendingIntent(R.id.btn_play_pause, actionIntent(context, ACTION_PLAY_PAUSE, widgetId * 20 + 5))
                            setOnClickPendingIntent(R.id.btn_next, actionIntent(context, ACTION_NEXT, widgetId * 20 + 6))
                        }
                    }
                }
                ResolvedDeckMode.MUSIC_APPS -> {
                    if (compact) {
                        buildAppsCompactViews(context, apps, widgetId)
                    } else {
                        buildAppsFullViews(context, apps, widgetId)
                    }
                }
                ResolvedDeckMode.IDLE_MINIMAL,
                ResolvedDeckMode.IDLE_STEALTH -> {
                    RemoteViews(context.packageName, R.layout.widget_idle).apply {
                        setOnClickPendingIntent(R.id.btn_idle_tap, actionIntent(context, ACTION_IDLE_TAP, widgetId * 20 + 1))
                    }
                }
            }
        }

        private fun buildAppsFullViews(
            context: Context,
            apps: List<MusicAppInfo>,
            widgetId: Int
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_apps_full)
            views.setOnClickPendingIntent(R.id.btn_open_settings, settingsPendingIntent(context, widgetId * 30 + 1))
            views.setOnClickPendingIntent(R.id.btn_back_to_media, actionIntent(context, ACTION_BACK_TO_MEDIA, widgetId * 30 + 2))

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
            widgetId: Int
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_apps_compact)
            views.setOnClickPendingIntent(R.id.btn_open_settings, settingsPendingIntent(context, widgetId * 30 + 1))
            views.setOnClickPendingIntent(R.id.btn_back_to_media, actionIntent(context, ACTION_BACK_TO_MEDIA, widgetId * 30 + 2))

            val ids = intArrayOf(R.id.btn_app_0, R.id.btn_app_1, R.id.btn_app_2, R.id.btn_app_3)
            bindAppRow(context, views, ids, apps.take(4), widgetId * 30 + 10)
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
                        launchAppPendingIntent(context, app.packageName, requestBase + idx)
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

        private fun launchAppPendingIntent(context: Context, packageName: String, requestCode: Int): PendingIntent {
            val intent = Intent(context, MonoDeckWidgetProvider::class.java).apply {
                action = ACTION_LAUNCH_APP
                putExtra(EXTRA_PACKAGE_NAME, packageName)
            }
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun settingsPendingIntent(context: Context, requestCode: Int): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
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

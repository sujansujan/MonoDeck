package com.sujan.monodeck.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

class MusicAppRepository(private val context: Context) {

    /**
     * Fast path used by widget updates & settings cold start: avoids querying all 200+
     * installed launcher apps when pinned apps or audio-only categories are sufficient.
     */
    fun getFastSelectedMusicApps(
        config: DeckConfig,
        mruTimestamps: Map<String, Long> = emptyMap()
    ): List<MusicAppInfo> {
        val pm = context.packageManager

        val baseList = if (config.hasCustomizedApps) {
            config.pinnedPackages.mapNotNull { pkg ->
                if (pm.getLaunchIntentForPackage(pkg) != null) {
                    MusicAppInfo(
                        packageName = pkg,
                        label = resolveAppLabel(pkg),
                        isDetectedAudioApp = true
                    )
                } else {
                    null
                }
            }
        } else {
            val audioPkgs = findAudioAppPackages(pm) + KNOWN_AUDIO_PACKAGES
            val installed = ArrayList<MusicAppInfo>()
            for (pkg in audioPkgs) {
                if (pkg == context.packageName) continue
                if (pm.getLaunchIntentForPackage(pkg) != null) {
                    installed.add(
                        MusicAppInfo(
                            packageName = pkg,
                            label = resolveAppLabel(pkg),
                            isDetectedAudioApp = true
                        )
                    )
                }
            }
            installed.sortedWith(
                compareBy<MusicAppInfo> { app ->
                    val idx = KNOWN_AUDIO_PACKAGES_ORDER.indexOf(app.packageName)
                    if (idx >= 0) idx else Int.MAX_VALUE
                }.thenBy { it.label.lowercase() }
            )
        }

        val ordered = if (config.appSortMode == AppSortMode.RECENTLY_USED && mruTimestamps.isNotEmpty()) {
            baseList.sortedByDescending { mruTimestamps[it.packageName] ?: 0L }
        } else {
            baseList
        }

        return ordered.take(config.maxAppsShown)
    }

    fun getSelectedMusicApps(
        config: DeckConfig,
        mruTimestamps: Map<String, Long> = emptyMap()
    ): List<MusicAppInfo> {
        val allApps = getAllLaunchableApps()
        return sortAndSelectApps(allApps, config, mruTimestamps)
    }

    fun sortAndSelectApps(
        allApps: List<MusicAppInfo>,
        config: DeckConfig,
        mruTimestamps: Map<String, Long> = emptyMap()
    ): List<MusicAppInfo> {
        val byPackage = allApps.associateBy { it.packageName }

        val baseList = if (config.hasCustomizedApps) {
            config.pinnedPackages.mapNotNull { byPackage[it] }
        } else {
            val detected = allApps.filter { it.isDetectedAudioApp }
            if (detected.isNotEmpty()) detected else allApps
        }

        val ordered = if (config.appSortMode == AppSortMode.RECENTLY_USED && mruTimestamps.isNotEmpty()) {
            baseList.sortedWith(
                compareByDescending<MusicAppInfo> { mruTimestamps[it.packageName] ?: 0L }
            )
        } else {
            baseList
        }

        return ordered.take(config.maxAppsShown)
    }

    fun getAllLaunchableApps(): List<MusicAppInfo> {
        val pm = context.packageManager
        val detectedAudioPackages = findAudioAppPackages(pm)

        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = queryActivitiesCompat(pm, launcherIntent)

        val seen = HashSet<String>()
        val result = ArrayList<MusicAppInfo>()
        val selfPkg = context.packageName

        for (info in resolved) {
            val pkg = info.activityInfo?.packageName ?: continue
            if (pkg == selfPkg || !seen.add(pkg)) continue
            val label = info.loadLabel(pm)?.toString()?.trim().takeUnless { it.isNullOrBlank() } ?: pkg
            val isAudio = pkg in detectedAudioPackages || pkg in KNOWN_AUDIO_PACKAGES
            result.add(
                MusicAppInfo(
                    packageName = pkg,
                    label = label,
                    isDetectedAudioApp = isAudio
                )
            )
        }

        // Sort detected audio apps first (preferring popular order), then alphabetically
        return result.sortedWith(
            compareByDescending<MusicAppInfo> { it.isDetectedAudioApp }
                .thenBy { app ->
                    val idx = KNOWN_AUDIO_PACKAGES_ORDER.indexOf(app.packageName)
                    if (idx >= 0) idx else Int.MAX_VALUE
                }
                .thenBy { it.label.lowercase() }
        )
    }

    fun resolveAppLabel(packageName: String): String {
        val pm = context.packageManager
        return runCatching {
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            pm.getApplicationLabel(appInfo).toString()
        }.getOrElse {
            packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() }
        }
    }

    private fun findAudioAppPackages(pm: PackageManager): Set<String> {
        val packages = HashSet<String>()

        // 1. Apps explicitly categorized as music apps
        val musicIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC)
        queryActivitiesCompat(pm, musicIntent).forEach { info ->
            info.activityInfo?.packageName?.let { packages.add(it) }
        }

        // 2. Apps exposing Android MediaBrowserService (Spotify, YTM, podcasts, local players, etc.)
        val browserIntent = Intent("android.media.browse.MediaBrowserService")
        val services = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentServices(browserIntent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentServices(browserIntent, 0)
        }
        services.forEach { info ->
            info.serviceInfo?.packageName?.let { packages.add(it) }
        }

        return packages
    }

    private fun queryActivitiesCompat(pm: PackageManager, intent: Intent) =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

    companion object {
        private val KNOWN_AUDIO_PACKAGES_ORDER = listOf(
            "com.spotify.music",
            "com.google.android.apps.youtube.music",
            "com.apple.android.music",
            "com.aspiro.tidal",
            "com.soundcloud.android",
            "com.bandcamp.android",
            "au.com.shiftyjelly.pocketcasts",
            "de.danoeh.antennapod",
            "org.videolan.vlc",
            "com.maxmpz.audioplayer",
            "in.krosbits.musicolet",
            "com.piyush.music",
            "org.oxycblt.auxio",
            "app.symfonik.music.player",
            "tv.plex.labs.plexamp",
            "com.zionhuang.music",
            "com.metrolist.music",
            "it.vfsfitvnm.vimusic",
            "it.fast4x.rimusic",
            "com.amazon.mp3",
            "deezer.android.app",
            "com.qobuz.music",
            "com.audible.application",
            "ak.alizandro.smartaudiobookplayer",
            "com.extroverteddeveloper.podcastify",
            "com.google.android.youtube",
            "app.morphe.android.youtube",
            "org.schabi.newpipe",
            "app.revanced.android.apps.youtube.music"
        )

        private val KNOWN_AUDIO_PACKAGES = KNOWN_AUDIO_PACKAGES_ORDER.toSet()
    }
}

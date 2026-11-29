package com.sujan.monodeck.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

enum class LayoutMode(val label: String, val description: String) {
    AUTO("Auto (Responsive)", "Switches between 4×1 compact and 4×2 full based on widget size"),
    COMPACT("Compact (4×1)", "Always render single-bar compact layout"),
    FULL("Full (4×2)", "Always render full card layout with larger art and controls")
}

enum class AsciiArtStyle(val label: String, val previewSample: String) {
    BLOCK_SHADE("Block Shade", "░▒▓█"),
    CLASSIC_ASCII("Classic ASCII", "@#*+."),
    BRAILLE("Braille Dots", "⣿⣶⣤"),
    HALF_BLOCK("Pixel Art", "▀▄"),
    ACTUAL_THUMBNAIL("Actual Art", "img"),
    HIDDEN("Hidden", "none")
}

enum class AsciiColorMode(val label: String) {
    MONOCHROME("Material You Monochrome"),
    FULL_COLOR("Full Color ASCII")
}

enum class AsciiDetailLevel(val label: String, val rowsFull: Int, val rowsCompact: Int) {
    RETRO("Retro", 7, 4),
    HIGH("High Detail", 13, 6),
    ULTRA("Ultra Detail", 18, 8)
}

enum class ProgressBarStyle(val label: String, val sample: String) {
    BLOCKS("Blocks", "███░░░"),
    THIN_LINE("Thin Line", "━━━───"),
    CLI_ARROW("CLI Arrow", "===>--"),
    DOTS("Dots", "●●●○○○")
}

enum class TimeDisplayMode(val label: String, val sample: String) {
    ELAPSED("Elapsed", "02:14"),
    REMAINING("Remaining", "-01:48"),
    PERCENT("Percent", "55%")
}

enum class AppDisplayStyle(val label: String) {
    ICON_ONLY("App Icons"),
    ICON_TINTED("Material Icons"),
    ICON_AND_TEXT("Icon + Text"),
    TEXT_ONLY("ASCII Text")
}

enum class AppSortMode(val label: String, val description: String) {
    PINNED_ORDER("Custom / Auto", "Keep your pinned or auto-detected app order"),
    RECENTLY_USED("Recently Used", "Automatically bubble your most recently played audio apps first")
}

enum class PlayingDockMode(val label: String, val description: String) {
    ON_HEADPHONES("On Headphones / BT", "Show music apps strip inside the player whenever headphones or Bluetooth connect"),
    ALWAYS("Always Visible", "Always show your music apps strip inside the 4×2 player"),
    SEPARATE("Separate View Only", "Keep player full-height and toggle apps via [APPS]")
}

enum class WidgetFont(val label: String) {
    SYSTEM_MONO("System Mono"),
    JETBRAINS_MONO("JetBrains Mono"),
    IBM_PLEX_MONO("IBM Plex Mono"),
    VT323_PIXEL("VT323 CRT")
}

enum class ColorSource(val label: String, val description: String) {
    MATERIAL_YOU("Material You", "Follows your Android wallpaper dynamic palette"),
    ALBUM_ACCENT("Album Art Accent", "Tints accent from playing track art, falls back to Material You")
}

enum class ThemeMode(val label: String) {
    SYSTEM("Follow System"),
    DARK("Dark"),
    LIGHT("Light")
}

enum class BackgroundStyle(val label: String, val alpha: Int) {
    SOLID("Solid Surface", 255),
    TRANSLUCENT("Translucent (78%)", 200),
    SUBTLE("Subtle Frost (42%)", 108),
    TRANSPARENT("Transparent Wireframe", 0)
}

enum class BorderStyle(
    val label: String,
    val tl: Char,
    val tr: Char,
    val bl: Char,
    val br: Char,
    val h: Char,
    val v: Char,
    val ml: Char,
    val mr: Char
) {
    SINGLE("Single Line", '┌', '┐', '└', '┘', '─', '│', '├', '┤'),
    ROUNDED("Rounded", '╭', '╮', '╰', '╯', '─', '│', '├', '┤'),
    DOUBLE("Double Line", '╔', '╗', '╚', '╝', '═', '║', '╠', '╣'),
    PURE_ASCII("Pure ASCII", '+', '+', '+', '+', '-', '|', '+', '+')
}

enum class IdleMode(val label: String, val description: String) {
    ALWAYS_APPS("Always Show Music Apps", "Keep your audio apps ready whenever nothing is playing"),
    MINIMAL_IDLE("Minimal Idle Frame", "Compact idle frame; flips to apps on headphone connect"),
    STEALTH("Stealth (Niagara-style)", "Transparent when idle; reveals apps on headphones & player on play")
}

enum class PauseTimeout(val label: String, val millis: Long) {
    IMMEDIATE("Immediate (0s)", 0L),
    ONE_MINUTE("1 minute", 60_000L),
    FIVE_MINUTES("5 minutes", 300_000L),
    KEEP("Until Dismissed", Long.MAX_VALUE)
}

data class DeckConfig(
    val layoutMode: LayoutMode = LayoutMode.AUTO,
    val asciiArtStyle: AsciiArtStyle = AsciiArtStyle.BLOCK_SHADE,
    val asciiColorMode: AsciiColorMode = AsciiColorMode.MONOCHROME,
    val asciiDetailLevel: AsciiDetailLevel = AsciiDetailLevel.HIGH,
    val progressBarStyle: ProgressBarStyle = ProgressBarStyle.BLOCKS,
    val timeDisplayMode: TimeDisplayMode = TimeDisplayMode.ELAPSED,
    val appDisplayStyle: AppDisplayStyle = AppDisplayStyle.ICON_ONLY,
    val appSortMode: AppSortMode = AppSortMode.PINNED_ORDER,
    val playingDockMode: PlayingDockMode = PlayingDockMode.ON_HEADPHONES,
    val inlineDockOnTap: Boolean = true,
    val widgetFont: WidgetFont = WidgetFont.JETBRAINS_MONO,
    val colorSource: ColorSource = ColorSource.MATERIAL_YOU,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val backgroundStyle: BackgroundStyle = BackgroundStyle.TRANSLUCENT,
    val ambientArtGlow: Boolean = false,
    val borderStyle: BorderStyle = BorderStyle.SINGLE,
    val idleMode: IdleMode = IdleMode.ALWAYS_APPS,
    val showProgressBar: Boolean = true,
    val showEqualizer: Boolean = true,
    val smartAudiobookMode: Boolean = true,
    val showBtBattery: Boolean = true,
    val autoSurfaceOnHeadphones: Boolean = true,
    val pauseTimeout: PauseTimeout = PauseTimeout.FIVE_MINUTES,
    val maxAppsShown: Int = 6,
    val pinnedPackages: List<String> = emptyList(),
    val hasCustomizedApps: Boolean = false,
    val ignoredPackages: Set<String> = emptySet()
)

object DeckConfigJson {
    fun export(config: DeckConfig): String {
        val obj = JSONObject().apply {
            put("version", 1)
            put("layoutMode", config.layoutMode.name)
            put("asciiArtStyle", config.asciiArtStyle.name)
            put("asciiColorMode", config.asciiColorMode.name)
            put("asciiDetailLevel", config.asciiDetailLevel.name)
            put("progressBarStyle", config.progressBarStyle.name)
            put("timeDisplayMode", config.timeDisplayMode.name)
            put("appDisplayStyle", config.appDisplayStyle.name)
            put("appSortMode", config.appSortMode.name)
            put("playingDockMode", config.playingDockMode.name)
            put("inlineDockOnTap", config.inlineDockOnTap)
            put("widgetFont", config.widgetFont.name)
            put("colorSource", config.colorSource.name)
            put("themeMode", config.themeMode.name)
            put("backgroundStyle", config.backgroundStyle.name)
            put("ambientArtGlow", config.ambientArtGlow)
            put("borderStyle", config.borderStyle.name)
            put("idleMode", config.idleMode.name)
            put("showProgressBar", config.showProgressBar)
            put("showEqualizer", config.showEqualizer)
            put("smartAudiobookMode", config.smartAudiobookMode)
            put("showBtBattery", config.showBtBattery)
            put("autoSurfaceOnHeadphones", config.autoSurfaceOnHeadphones)
            put("pauseTimeout", config.pauseTimeout.name)
            put("maxAppsShown", config.maxAppsShown)
            put("hasCustomizedApps", config.hasCustomizedApps)
            put("pinnedPackages", JSONArray(config.pinnedPackages))
            put("ignoredPackages", JSONArray(config.ignoredPackages.sorted()))
        }
        return obj.toString(2)
    }

    fun import(json: String): DeckConfig? {
        return runCatching {
            val obj = JSONObject(json)
            val pinned = mutableListOf<String>()
            obj.optJSONArray("pinnedPackages")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optString(i).takeIf { it.isNotBlank() }?.let { pinned.add(it) }
                }
            }
            val ignored = linkedSetOf<String>()
            obj.optJSONArray("ignoredPackages")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optString(i).takeIf { it.isNotBlank() }?.let { ignored.add(it) }
                }
            }
            DeckConfig(
                layoutMode = enumOpt(obj, "layoutMode", LayoutMode.AUTO),
                asciiArtStyle = enumOpt(obj, "asciiArtStyle", AsciiArtStyle.BLOCK_SHADE),
                asciiColorMode = enumOpt(obj, "asciiColorMode", AsciiColorMode.MONOCHROME),
                asciiDetailLevel = enumOpt(obj, "asciiDetailLevel", AsciiDetailLevel.HIGH),
                progressBarStyle = enumOpt(obj, "progressBarStyle", ProgressBarStyle.BLOCKS),
                timeDisplayMode = enumOpt(obj, "timeDisplayMode", TimeDisplayMode.ELAPSED),
                appDisplayStyle = enumOpt(obj, "appDisplayStyle", AppDisplayStyle.ICON_ONLY),
                appSortMode = enumOpt(obj, "appSortMode", AppSortMode.PINNED_ORDER),
                playingDockMode = enumOpt(obj, "playingDockMode", PlayingDockMode.ON_HEADPHONES),
                inlineDockOnTap = obj.optBoolean("inlineDockOnTap", true),
                widgetFont = enumOpt(obj, "widgetFont", WidgetFont.JETBRAINS_MONO),
                colorSource = enumOpt(obj, "colorSource", ColorSource.MATERIAL_YOU),
                themeMode = enumOpt(obj, "themeMode", ThemeMode.SYSTEM),
                backgroundStyle = enumOpt(obj, "backgroundStyle", BackgroundStyle.TRANSLUCENT),
                ambientArtGlow = obj.optBoolean("ambientArtGlow", false),
                borderStyle = enumOpt(obj, "borderStyle", BorderStyle.SINGLE),
                idleMode = enumOpt(obj, "idleMode", IdleMode.ALWAYS_APPS),
                showProgressBar = obj.optBoolean("showProgressBar", true),
                showEqualizer = obj.optBoolean("showEqualizer", true),
                smartAudiobookMode = obj.optBoolean("smartAudiobookMode", true),
                showBtBattery = obj.optBoolean("showBtBattery", true),
                autoSurfaceOnHeadphones = obj.optBoolean("autoSurfaceOnHeadphones", true),
                pauseTimeout = enumOpt(obj, "pauseTimeout", PauseTimeout.FIVE_MINUTES),
                maxAppsShown = obj.optInt("maxAppsShown", 6).coerceIn(2, 6),
                pinnedPackages = pinned,
                hasCustomizedApps = obj.optBoolean("hasCustomizedApps", pinned.isNotEmpty()),
                ignoredPackages = ignored
            )
        }.getOrNull()
    }

    private inline fun <reified T : Enum<T>> enumOpt(obj: JSONObject, key: String, default: T): T {
        val raw = obj.optString(key, "")
        if (raw.isBlank()) return default
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(default)
    }
}

class DeckPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): DeckConfig = loadWithPrefix("")

    fun save(config: DeckConfig) = saveWithPrefix("", config)

    fun hasCustomProfile(widgetId: Int): Boolean {
        if (widgetId <= 0) return false
        return prefs.getBoolean("w_${widgetId}_enabled", false)
    }

    fun loadForWidget(widgetId: Int): DeckConfig {
        return if (hasCustomProfile(widgetId)) {
            loadWithPrefix("w_${widgetId}_")
        } else {
            load()
        }
    }

    fun saveForWidget(widgetId: Int, config: DeckConfig) {
        if (widgetId <= 0) {
            save(config)
            return
        }
        prefs.edit().putBoolean("w_${widgetId}_enabled", true).apply()
        saveWithPrefix("w_${widgetId}_", config)
    }

    fun clearWidgetProfile(widgetId: Int) {
        if (widgetId <= 0) return
        val prefix = "w_${widgetId}_"
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith(prefix) }.forEach { editor.remove(it) }
        editor.apply()
    }

    fun recordAppUsed(packageName: String, timestampMs: Long = System.currentTimeMillis()) {
        if (packageName.isBlank()) return
        val map = getAppMruMap().toMutableMap()
        map[packageName] = timestampMs
        val trimmed = map.entries.sortedByDescending { it.value }.take(30)
        val encoded = trimmed.joinToString("|") { "${it.key}=${it.value}" }
        prefs.edit().putString(KEY_MRU_MAP, encoded).apply()
    }

    fun getAppMruMap(): Map<String, Long> {
        val raw = prefs.getString(KEY_MRU_MAP, "") ?: ""
        if (raw.isBlank()) return emptyMap()
        val result = LinkedHashMap<String, Long>()
        raw.split("|").forEach { entry ->
            val idx = entry.lastIndexOf('=')
            if (idx > 0 && idx < entry.lastIndex) {
                val pkg = entry.substring(0, idx)
                val ts = entry.substring(idx + 1).toLongOrNull()
                if (pkg.isNotBlank() && ts != null) {
                    result[pkg] = ts
                }
            }
        }
        return result
    }

    private fun loadWithPrefix(p: String): DeckConfig {
        val pinnedRaw = prefs.getString("${p}$KEY_PINNED_PACKAGES", "") ?: ""
        val pinned = pinnedRaw.split("|").filter { it.isNotBlank() }
        val ignoredRaw = prefs.getString("${p}$KEY_IGNORED_PACKAGES", "") ?: ""
        val ignored = ignoredRaw.split("|").filter { it.isNotBlank() }.toSet()
        return DeckConfig(
            layoutMode = enumOrDefault(prefs.getString("${p}$KEY_LAYOUT_MODE", null), LayoutMode.AUTO),
            asciiArtStyle = enumOrDefault(prefs.getString("${p}$KEY_ART_STYLE", null), AsciiArtStyle.BLOCK_SHADE),
            asciiColorMode = enumOrDefault(prefs.getString("${p}$KEY_ART_COLOR_MODE", null), AsciiColorMode.MONOCHROME),
            asciiDetailLevel = enumOrDefault(prefs.getString("${p}$KEY_ART_DETAIL", null), AsciiDetailLevel.HIGH),
            progressBarStyle = enumOrDefault(prefs.getString("${p}$KEY_BAR_STYLE", null), ProgressBarStyle.BLOCKS),
            timeDisplayMode = enumOrDefault(prefs.getString("${p}$KEY_TIME_MODE", null), TimeDisplayMode.ELAPSED),
            appDisplayStyle = enumOrDefault(prefs.getString("${p}$KEY_APP_DISPLAY_STYLE", null), AppDisplayStyle.ICON_ONLY),
            appSortMode = enumOrDefault(prefs.getString("${p}$KEY_APP_SORT_MODE", null), AppSortMode.PINNED_ORDER),
            playingDockMode = enumOrDefault(prefs.getString("${p}$KEY_PLAYING_DOCK_MODE", null), PlayingDockMode.ON_HEADPHONES),
            inlineDockOnTap = prefs.getBoolean("${p}$KEY_INLINE_DOCK_TAP", true),
            widgetFont = enumOrDefault(prefs.getString("${p}$KEY_WIDGET_FONT", null), WidgetFont.JETBRAINS_MONO),
            colorSource = enumOrDefault(prefs.getString("${p}$KEY_COLOR_SOURCE", null), ColorSource.MATERIAL_YOU),
            themeMode = enumOrDefault(prefs.getString("${p}$KEY_THEME_MODE", null), ThemeMode.SYSTEM),
            backgroundStyle = enumOrDefault(prefs.getString("${p}$KEY_BG_STYLE", null), BackgroundStyle.TRANSLUCENT),
            ambientArtGlow = prefs.getBoolean("${p}$KEY_AMBIENT_GLOW", false),
            borderStyle = enumOrDefault(prefs.getString("${p}$KEY_BORDER_STYLE", null), BorderStyle.SINGLE),
            idleMode = enumOrDefault(prefs.getString("${p}$KEY_IDLE_MODE", null), IdleMode.ALWAYS_APPS),
            showProgressBar = prefs.getBoolean("${p}$KEY_SHOW_PROGRESS", true),
            showEqualizer = prefs.getBoolean("${p}$KEY_SHOW_EQ", true),
            smartAudiobookMode = prefs.getBoolean("${p}$KEY_SMART_AUDIOBOOK", true),
            showBtBattery = prefs.getBoolean("${p}$KEY_SHOW_BT_BATTERY", true),
            autoSurfaceOnHeadphones = prefs.getBoolean("${p}$KEY_HEADPHONE_SURFACE", true),
            pauseTimeout = enumOrDefault(prefs.getString("${p}$KEY_PAUSE_TIMEOUT", null), PauseTimeout.FIVE_MINUTES),
            maxAppsShown = prefs.getInt("${p}$KEY_MAX_APPS", 6).coerceIn(2, 6),
            pinnedPackages = pinned,
            hasCustomizedApps = prefs.getBoolean("${p}$KEY_CUSTOMIZED_APPS", false),
            ignoredPackages = ignored
        )
    }

    private fun saveWithPrefix(p: String, config: DeckConfig) {
        prefs.edit()
            .putString("${p}$KEY_LAYOUT_MODE", config.layoutMode.name)
            .putString("${p}$KEY_ART_STYLE", config.asciiArtStyle.name)
            .putString("${p}$KEY_ART_COLOR_MODE", config.asciiColorMode.name)
            .putString("${p}$KEY_ART_DETAIL", config.asciiDetailLevel.name)
            .putString("${p}$KEY_BAR_STYLE", config.progressBarStyle.name)
            .putString("${p}$KEY_TIME_MODE", config.timeDisplayMode.name)
            .putString("${p}$KEY_APP_DISPLAY_STYLE", config.appDisplayStyle.name)
            .putString("${p}$KEY_APP_SORT_MODE", config.appSortMode.name)
            .putString("${p}$KEY_PLAYING_DOCK_MODE", config.playingDockMode.name)
            .putBoolean("${p}$KEY_INLINE_DOCK_TAP", config.inlineDockOnTap)
            .putString("${p}$KEY_WIDGET_FONT", config.widgetFont.name)
            .putString("${p}$KEY_COLOR_SOURCE", config.colorSource.name)
            .putString("${p}$KEY_THEME_MODE", config.themeMode.name)
            .putString("${p}$KEY_BG_STYLE", config.backgroundStyle.name)
            .putBoolean("${p}$KEY_AMBIENT_GLOW", config.ambientArtGlow)
            .putString("${p}$KEY_BORDER_STYLE", config.borderStyle.name)
            .putString("${p}$KEY_IDLE_MODE", config.idleMode.name)
            .putBoolean("${p}$KEY_SHOW_PROGRESS", config.showProgressBar)
            .putBoolean("${p}$KEY_SHOW_EQ", config.showEqualizer)
            .putBoolean("${p}$KEY_SMART_AUDIOBOOK", config.smartAudiobookMode)
            .putBoolean("${p}$KEY_SHOW_BT_BATTERY", config.showBtBattery)
            .putBoolean("${p}$KEY_HEADPHONE_SURFACE", config.autoSurfaceOnHeadphones)
            .putString("${p}$KEY_PAUSE_TIMEOUT", config.pauseTimeout.name)
            .putInt("${p}$KEY_MAX_APPS", config.maxAppsShown.coerceIn(2, 6))
            .putString("${p}$KEY_PINNED_PACKAGES", config.pinnedPackages.joinToString("|"))
            .putBoolean("${p}$KEY_CUSTOMIZED_APPS", config.hasCustomizedApps)
            .putString("${p}$KEY_IGNORED_PACKAGES", config.ignoredPackages.joinToString("|"))
            .apply()
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String?, default: T): T {
        if (name == null) return default
        return runCatching { enumValueOf<T>(name) }.getOrDefault(default)
    }

    companion object {
        private const val PREFS_NAME = "monodeck_prefs"
        private const val KEY_LAYOUT_MODE = "layout_mode"
        private const val KEY_ART_STYLE = "art_style"
        private const val KEY_ART_COLOR_MODE = "art_color_mode"
        private const val KEY_ART_DETAIL = "art_detail"
        private const val KEY_BAR_STYLE = "bar_style"
        private const val KEY_TIME_MODE = "time_mode"
        private const val KEY_APP_DISPLAY_STYLE = "app_display_style"
        private const val KEY_APP_SORT_MODE = "app_sort_mode"
        private const val KEY_PLAYING_DOCK_MODE = "playing_dock_mode"
        private const val KEY_INLINE_DOCK_TAP = "inline_dock_tap"
        private const val KEY_WIDGET_FONT = "widget_font"
        private const val KEY_COLOR_SOURCE = "color_source"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_BG_STYLE = "bg_style"
        private const val KEY_AMBIENT_GLOW = "ambient_glow"
        private const val KEY_BORDER_STYLE = "border_style"
        private const val KEY_IDLE_MODE = "idle_mode"
        private const val KEY_SHOW_PROGRESS = "show_progress"
        private const val KEY_SHOW_EQ = "show_eq"
        private const val KEY_SMART_AUDIOBOOK = "smart_audiobook"
        private const val KEY_SHOW_BT_BATTERY = "show_bt_battery"
        private const val KEY_HEADPHONE_SURFACE = "headphone_surface"
        private const val KEY_PAUSE_TIMEOUT = "pause_timeout"
        private const val KEY_MAX_APPS = "max_apps"
        private const val KEY_PINNED_PACKAGES = "pinned_packages"
        private const val KEY_CUSTOMIZED_APPS = "customized_apps"
        private const val KEY_IGNORED_PACKAGES = "ignored_packages"
        private const val KEY_MRU_MAP = "app_mru_map"
    }
}

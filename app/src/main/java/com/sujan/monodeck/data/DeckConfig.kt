package com.sujan.monodeck.data

import android.content.Context
import android.content.SharedPreferences

enum class LayoutMode(val label: String, val description: String) {
    AUTO("Auto (Responsive)", "Switches between 4×1 compact and 4×2 full based on widget size"),
    COMPACT("Compact (4×1)", "Always render single-bar compact layout"),
    FULL("Full (4×2)", "Always render full card layout with larger art and controls")
}

enum class AsciiArtStyle(val label: String, val previewSample: String) {
    BLOCK_SHADE("Block Shade", "░▒▓█"),
    CLASSIC_ASCII("Classic ASCII", "@#*+."),
    BRAILLE("Braille Dots", "⣿⣶⣤"),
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

enum class AppDisplayStyle(val label: String) {
    ICON_ONLY("App Icons"),
    ICON_TINTED("Material Icons"),
    ICON_AND_TEXT("Icon + Text"),
    TEXT_ONLY("ASCII Text")
}

enum class PlayingDockMode(val label: String, val description: String) {
    ON_HEADPHONES("On Headphones / BT", "Show music apps strip inside the player whenever headphones or Bluetooth connect"),
    ALWAYS("Always Visible", "Always show your music apps strip inside the 4×2 player"),
    SEPARATE("Separate View Only", "Keep player full-height and switch via [APPS] button")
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
    val appDisplayStyle: AppDisplayStyle = AppDisplayStyle.ICON_ONLY,
    val playingDockMode: PlayingDockMode = PlayingDockMode.ON_HEADPHONES,
    val colorSource: ColorSource = ColorSource.MATERIAL_YOU,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val backgroundStyle: BackgroundStyle = BackgroundStyle.TRANSLUCENT,
    val borderStyle: BorderStyle = BorderStyle.SINGLE,
    val idleMode: IdleMode = IdleMode.ALWAYS_APPS,
    val showProgressBar: Boolean = true,
    val autoSurfaceOnHeadphones: Boolean = true,
    val pauseTimeout: PauseTimeout = PauseTimeout.FIVE_MINUTES,
    val maxAppsShown: Int = 6,
    val pinnedPackages: List<String> = emptyList(),
    val hasCustomizedApps: Boolean = false
)

class DeckPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): DeckConfig {
        val pinnedRaw = prefs.getString(KEY_PINNED_PACKAGES, "") ?: ""
        val pinned = pinnedRaw.split("|").filter { it.isNotBlank() }
        return DeckConfig(
            layoutMode = enumOrDefault(prefs.getString(KEY_LAYOUT_MODE, null), LayoutMode.AUTO),
            asciiArtStyle = enumOrDefault(prefs.getString(KEY_ART_STYLE, null), AsciiArtStyle.BLOCK_SHADE),
            asciiColorMode = enumOrDefault(prefs.getString(KEY_ART_COLOR_MODE, null), AsciiColorMode.MONOCHROME),
            asciiDetailLevel = enumOrDefault(prefs.getString(KEY_ART_DETAIL, null), AsciiDetailLevel.HIGH),
            appDisplayStyle = enumOrDefault(prefs.getString(KEY_APP_DISPLAY_STYLE, null), AppDisplayStyle.ICON_ONLY),
            playingDockMode = enumOrDefault(prefs.getString(KEY_PLAYING_DOCK_MODE, null), PlayingDockMode.ON_HEADPHONES),
            colorSource = enumOrDefault(prefs.getString(KEY_COLOR_SOURCE, null), ColorSource.MATERIAL_YOU),
            themeMode = enumOrDefault(prefs.getString(KEY_THEME_MODE, null), ThemeMode.SYSTEM),
            backgroundStyle = enumOrDefault(prefs.getString(KEY_BG_STYLE, null), BackgroundStyle.TRANSLUCENT),
            borderStyle = enumOrDefault(prefs.getString(KEY_BORDER_STYLE, null), BorderStyle.SINGLE),
            idleMode = enumOrDefault(prefs.getString(KEY_IDLE_MODE, null), IdleMode.ALWAYS_APPS),
            showProgressBar = prefs.getBoolean(KEY_SHOW_PROGRESS, true),
            autoSurfaceOnHeadphones = prefs.getBoolean(KEY_HEADPHONE_SURFACE, true),
            pauseTimeout = enumOrDefault(prefs.getString(KEY_PAUSE_TIMEOUT, null), PauseTimeout.FIVE_MINUTES),
            maxAppsShown = prefs.getInt(KEY_MAX_APPS, 6).coerceIn(2, 6),
            pinnedPackages = pinned,
            hasCustomizedApps = prefs.getBoolean(KEY_CUSTOMIZED_APPS, false)
        )
    }

    fun save(config: DeckConfig) {
        prefs.edit()
            .putString(KEY_LAYOUT_MODE, config.layoutMode.name)
            .putString(KEY_ART_STYLE, config.asciiArtStyle.name)
            .putString(KEY_ART_COLOR_MODE, config.asciiColorMode.name)
            .putString(KEY_ART_DETAIL, config.asciiDetailLevel.name)
            .putString(KEY_APP_DISPLAY_STYLE, config.appDisplayStyle.name)
            .putString(KEY_PLAYING_DOCK_MODE, config.playingDockMode.name)
            .putString(KEY_COLOR_SOURCE, config.colorSource.name)
            .putString(KEY_THEME_MODE, config.themeMode.name)
            .putString(KEY_BG_STYLE, config.backgroundStyle.name)
            .putString(KEY_BORDER_STYLE, config.borderStyle.name)
            .putString(KEY_IDLE_MODE, config.idleMode.name)
            .putBoolean(KEY_SHOW_PROGRESS, config.showProgressBar)
            .putBoolean(KEY_HEADPHONE_SURFACE, config.autoSurfaceOnHeadphones)
            .putString(KEY_PAUSE_TIMEOUT, config.pauseTimeout.name)
            .putInt(KEY_MAX_APPS, config.maxAppsShown.coerceIn(2, 6))
            .putString(KEY_PINNED_PACKAGES, config.pinnedPackages.joinToString("|"))
            .putBoolean(KEY_CUSTOMIZED_APPS, config.hasCustomizedApps)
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
        private const val KEY_APP_DISPLAY_STYLE = "app_display_style"
        private const val KEY_PLAYING_DOCK_MODE = "playing_dock_mode"
        private const val KEY_COLOR_SOURCE = "color_source"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_BG_STYLE = "bg_style"
        private const val KEY_BORDER_STYLE = "border_style"
        private const val KEY_IDLE_MODE = "idle_mode"
        private const val KEY_SHOW_PROGRESS = "show_progress"
        private const val KEY_HEADPHONE_SURFACE = "headphone_surface"
        private const val KEY_PAUSE_TIMEOUT = "pause_timeout"
        private const val KEY_MAX_APPS = "max_apps"
        private const val KEY_PINNED_PACKAGES = "pinned_packages"
        private const val KEY_CUSTOMIZED_APPS = "customized_apps"
    }
}

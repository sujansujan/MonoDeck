package com.sujan.monodeck.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sujan.monodeck.data.AppDisplayStyle
import com.sujan.monodeck.data.AsciiArtStyle
import com.sujan.monodeck.data.AsciiColorMode
import com.sujan.monodeck.data.AsciiDetailLevel
import com.sujan.monodeck.data.AudioDeviceState
import com.sujan.monodeck.data.BackgroundStyle
import com.sujan.monodeck.data.BorderStyle
import com.sujan.monodeck.data.ColorSource
import com.sujan.monodeck.data.DeckConfig
import com.sujan.monodeck.data.DeckPreferences
import com.sujan.monodeck.data.DeckRuntimeStore
import com.sujan.monodeck.data.IdleMode
import com.sujan.monodeck.data.LayoutMode
import com.sujan.monodeck.data.MediaSnapshot
import com.sujan.monodeck.data.MusicAppInfo
import com.sujan.monodeck.data.MusicAppRepository
import com.sujan.monodeck.data.PauseTimeout
import com.sujan.monodeck.data.PlayingDockMode
import com.sujan.monodeck.data.ResolvedDeckMode
import com.sujan.monodeck.data.ThemeMode
import com.sujan.monodeck.media.MediaMonitorService
import com.sujan.monodeck.render.AsciiWidgetRenderer
import com.sujan.monodeck.widget.MonoDeckWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private enum class PreviewTab(val label: String) {
    PLAYING("Now Playing"),
    APPS("Audio Ready"),
    IDLE("Idle")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonoDeckSettingsScreen(
    isWidgetConfigureFlow: Boolean,
    onFinishConfigure: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val prefs = remember { DeckPreferences(context) }
    val appRepo = remember { MusicAppRepository(context) }

    var config by remember { mutableStateOf(prefs.load()) }
    var hasNotificationAccess by remember {
        mutableStateOf(MediaMonitorService.isNotificationAccessEnabled(context))
    }
    var allApps by remember { mutableStateOf<List<MusicAppInfo>>(emptyList()) }
    var showAppPickerDialog by remember { mutableStateOf(false) }

    var previewTab by remember { mutableStateOf(PreviewTab.PLAYING) }
    var previewCompact by remember { mutableStateOf(false) }
    var previewImage by remember { mutableStateOf<ImageBitmap?>(null) }

    // Load installed apps off the main thread so startup & scrolling stay 120fps smooth
    LaunchedEffect(Unit) {
        allApps = withContext(Dispatchers.IO) { appRepo.getAllLaunchableApps() }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotificationAccess = MediaMonitorService.isNotificationAccessEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun updateConfig(transform: (DeckConfig) -> DeckConfig) {
        val updated = transform(config)
        config = updated
        prefs.save(updated)
        MonoDeckWidgetProvider.updateAllWidgets(context)
    }

    val selectedApps = remember(config.pinnedPackages, config.hasCustomizedApps, config.maxAppsShown, allApps) {
        if (allApps.isEmpty()) emptyList()
        else if (config.hasCustomizedApps) {
            val byPkg = allApps.associateBy { it.packageName }
            config.pinnedPackages.mapNotNull { byPkg[it] }.take(config.maxAppsShown)
        } else {
            val detected = allApps.filter { it.isDetectedAudioApp }
            (if (detected.isNotEmpty()) detected else allApps).take(config.maxAppsShown)
        }
    }

    val sampleArt = remember { createSampleAlbumArt() }

    // Render live widget preview asynchronously on Dispatchers.Default to keep UI scrolling silky
    LaunchedEffect(config, previewTab, previewCompact, selectedApps, hasNotificationAccess) {
        val rendered = withContext(Dispatchers.Default) {
            val effectiveCompact = when (config.layoutMode) {
                LayoutMode.COMPACT -> true
                LayoutMode.FULL -> false
                LayoutMode.AUTO -> previewCompact
            }
            val mode = when (previewTab) {
                PreviewTab.PLAYING -> ResolvedDeckMode.NOW_PLAYING
                PreviewTab.APPS -> ResolvedDeckMode.MUSIC_APPS
                PreviewTab.IDLE -> when (config.idleMode) {
                    IdleMode.ALWAYS_APPS -> ResolvedDeckMode.MUSIC_APPS
                    IdleMode.MINIMAL_IDLE -> ResolvedDeckMode.IDLE_MINIMAL
                    IdleMode.STEALTH -> ResolvedDeckMode.IDLE_STEALTH
                }
            }
            val liveMedia = DeckRuntimeStore.currentMedia
            val demoMedia = liveMedia ?: MediaSnapshot(
                packageName = "com.spotify.music",
                appLabel = "Spotify",
                title = "Midnight City",
                artist = "M83 · Hurry Up, We're Dreaming",
                isPlaying = true,
                positionMs = 134_000L,
                durationMs = 243_000L,
                albumArt = sampleArt
            )
            val previewApps = selectedApps.ifEmpty {
                listOf(
                    MusicAppInfo("demo.spotify", "Spotify", true),
                    MusicAppInfo("demo.ytm", "YT Music", true),
                    MusicAppInfo("demo.pocket", "Pocket", true),
                    MusicAppInfo("demo.vlc", "VLC", true)
                )
            }

            AsciiWidgetRenderer.render(
                context = context,
                config = config,
                mode = mode,
                compact = effectiveCompact,
                widthDp = 320,
                heightDp = if (effectiveCompact) 66 else 148,
                media = demoMedia,
                apps = previewApps,
                audioDevice = AudioDeviceState(isExternalAudioConnected = true, deviceLabel = "BT AUDIO"),
                hasNotificationAccess = hasNotificationAccess
            ).asImageBitmap()
        }
        previewImage = rendered
    }

    val effectiveCompactPreview = when (config.layoutMode) {
        LayoutMode.COMPACT -> true
        LayoutMode.FULL -> false
        LayoutMode.AUTO -> previewCompact
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "[ MONODECK ]",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = "ASCII Media & Audio Launcher Widget",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    if (isWidgetConfigureFlow) {
                        Button(
                            onClick = onFinishConfigure,
                            modifier = Modifier.padding(end = 12.dp)
                        ) {
                            Text("Done")
                        }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Live Interactive Preview
            item(key = "preview") {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "LIVE WIDGET PREVIEW",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (config.layoutMode == LayoutMode.AUTO) {
                                FilterChip(
                                    selected = previewCompact,
                                    onClick = { previewCompact = !previewCompact },
                                    label = {
                                        Text(
                                            text = if (previewCompact) "4×1 Compact" else "4×2 Full",
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f)
                                        )
                                    )
                                )
                                .padding(12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val img = previewImage
                            if (img != null) {
                                Image(
                                    bitmap = img,
                                    contentDescription = "Live MonoDeck widget preview",
                                    contentScale = ContentScale.FillBounds,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(if (effectiveCompactPreview) 66.dp else 148.dp)
                                )
                            } else {
                                Spacer(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(if (effectiveCompactPreview) 66.dp else 148.dp)
                                )
                            }
                        }

                        ChipRow(
                            items = PreviewTab.entries,
                            selected = previewTab,
                            label = { it.label },
                            onSelect = { previewTab = it }
                        )
                    }
                }
            }

            // 2. Setup & Pin Widget Card
            item(key = "setup") {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (hasNotificationAccess) {
                            MaterialTheme.colorScheme.surfaceContainer
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        }
                    ),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.NotificationsActive,
                                contentDescription = null,
                                tint = if (hasNotificationAccess) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onErrorContainer
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (hasNotificationAccess) "Media Access Active ✓" else "Notification Access Required",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (hasNotificationAccess) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    }
                                )
                                Text(
                                    text = if (hasNotificationAccess) {
                                        "MonoDeck reads active media sessions & headphone audio."
                                    } else {
                                        "Enable Notification Access for universal media controls."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (hasNotificationAccess) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (!hasNotificationAccess) {
                                Button(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Grant Access")
                                }
                            } else {
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Permissions")
                                }
                            }

                            FilledTonalButton(
                                onClick = { requestPinWidget(context) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Widgets, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Add Widget")
                            }
                        }
                    }
                }
            }

            // 3. Music & Audio Apps Section (flat LazyColumn items for zero jank)
            item(key = "section_apps") {
                SectionHeader("MUSIC & AUDIO APPS")
            }

            item(key = "app_display_style") {
                OptionCard {
                    OptionLabel("App Button Style in Widget")
                    ChipRow(
                        items = AppDisplayStyle.entries,
                        selected = config.appDisplayStyle,
                        label = { it.label },
                        onSelect = { style -> updateConfig { it.copy(appDisplayStyle = style) } }
                    )

                    OptionLabel("Apps Dock While Playing (4×2)")
                    ChipRow(
                        items = PlayingDockMode.entries,
                        selected = config.playingDockMode,
                        label = { it.label },
                        onSelect = { dock -> updateConfig { it.copy(playingDockMode = dock) } }
                    )
                    Text(
                        text = config.playingDockMode.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            itemsIndexed(selectedApps, key = { _, app -> "pinned_${app.packageName}" }) { idx, app ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = app.label,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            val list = selectedApps.map { it.packageName }.toMutableList()
                            if (idx > 0) {
                                val tmp = list[idx - 1]
                                list[idx - 1] = list[idx]
                                list[idx] = tmp
                                updateConfig { it.copy(pinnedPackages = list, hasCustomizedApps = true) }
                            }
                        },
                        enabled = idx > 0,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(16.dp))
                    }
                    IconButton(
                        onClick = {
                            val list = selectedApps.map { it.packageName }.toMutableList()
                            if (idx < list.lastIndex) {
                                val tmp = list[idx + 1]
                                list[idx + 1] = list[idx]
                                list[idx] = tmp
                                updateConfig { it.copy(pinnedPackages = list, hasCustomizedApps = true) }
                            }
                        },
                        enabled = idx < selectedApps.lastIndex,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.ArrowDownward, contentDescription = "Move down", modifier = Modifier.size(16.dp))
                    }
                    IconButton(
                        onClick = {
                            val list = selectedApps.map { it.packageName }.toMutableList()
                            list.removeAt(idx)
                            updateConfig { it.copy(pinnedPackages = list, hasCustomizedApps = true) }
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                    }
                }
            }

            item(key = "apps_controls") {
                OptionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { showAppPickerDialog = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Choose Apps")
                        }
                        if (config.hasCustomizedApps) {
                            OutlinedButton(
                                onClick = {
                                    updateConfig { it.copy(pinnedPackages = emptyList(), hasCustomizedApps = false) }
                                }
                            ) {
                                Text("Auto-Detect")
                            }
                        }
                    }

                    Text(
                        text = "Max apps shown: ${config.maxAppsShown}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace
                    )
                    Slider(
                        value = config.maxAppsShown.toFloat(),
                        onValueChange = { value ->
                            updateConfig { it.copy(maxAppsShown = value.roundToInt().coerceIn(2, 6)) }
                        },
                        valueRange = 2f..6f,
                        steps = 3
                    )
                }
            }

            // 4. ASCII & Layout Options
            item(key = "section_ascii") {
                SectionHeader("ASCII & LAYOUT DESIGN")
            }

            item(key = "layout_and_art") {
                OptionCard {
                    OptionLabel("Layout Size Mode")
                    ChipRow(
                        items = LayoutMode.entries,
                        selected = config.layoutMode,
                        label = { it.label },
                        onSelect = { mode -> updateConfig { it.copy(layoutMode = mode) } }
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                    OptionLabel("ASCII Album Art Style")
                    ChipRow(
                        items = AsciiArtStyle.entries,
                        selected = config.asciiArtStyle,
                        label = { "${it.label} (${it.previewSample})" },
                        onSelect = { style -> updateConfig { it.copy(asciiArtStyle = style) } }
                    )

                    if (config.asciiArtStyle != AsciiArtStyle.HIDDEN) {
                        OptionLabel("ASCII Art Resolution")
                        ChipRow(
                            items = AsciiDetailLevel.entries,
                            selected = config.asciiDetailLevel,
                            label = { it.label },
                            onSelect = { lvl -> updateConfig { it.copy(asciiDetailLevel = lvl) } }
                        )

                        OptionLabel("ASCII Art Color")
                        ChipRow(
                            items = AsciiColorMode.entries,
                            selected = config.asciiColorMode,
                            label = { it.label },
                            onSelect = { cm -> updateConfig { it.copy(asciiColorMode = cm) } }
                        )
                    }
                }
            }

            item(key = "borders_and_progress") {
                OptionCard {
                    OptionLabel("Border Frame Characters")
                    ChipRow(
                        items = BorderStyle.entries,
                        selected = config.borderStyle,
                        label = { "${it.tl}${it.h}${it.tr} ${it.label}" },
                        onSelect = { b -> updateConfig { it.copy(borderStyle = b) } }
                    )

                    SwitchRow(
                        title = "ASCII Progress Bar",
                        subtitle = "Render [█████░░░░░] & track timer in Now Playing",
                        checked = config.showProgressBar,
                        onCheckedChange = { checked -> updateConfig { it.copy(showProgressBar = checked) } }
                    )
                }
            }

            // 5. Material You & Surface
            item(key = "section_theme") {
                SectionHeader("MATERIAL YOU & SURFACE")
            }

            item(key = "theme_options") {
                OptionCard {
                    OptionLabel("Color Source")
                    ChipRow(
                        items = ColorSource.entries,
                        selected = config.colorSource,
                        label = { it.label },
                        onSelect = { src -> updateConfig { it.copy(colorSource = src) } }
                    )

                    OptionLabel("Theme Polarity")
                    ChipRow(
                        items = ThemeMode.entries,
                        selected = config.themeMode,
                        label = { it.label },
                        onSelect = { tm -> updateConfig { it.copy(themeMode = tm) } }
                    )

                    OptionLabel("Widget Background")
                    ChipRow(
                        items = BackgroundStyle.entries,
                        selected = config.backgroundStyle,
                        label = { it.label },
                        onSelect = { bg -> updateConfig { it.copy(backgroundStyle = bg) } }
                    )
                }
            }

            // 6. Contextual Behavior
            item(key = "section_behavior") {
                SectionHeader("CONTEXTUAL BEHAVIOR")
            }

            item(key = "idle_modes") {
                OptionCard {
                    OptionLabel("Idle State (When Nothing Plays)")
                    IdleMode.entries.forEach { idle ->
                        val selected = config.idleMode == idle
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { updateConfig { it.copy(idleMode = idle) } }
                                .border(
                                    width = if (selected) 1.5.dp else 0.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    shape = RoundedCornerShape(12.dp)
                                )
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = idle.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = idle.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "headphone_timeout") {
                OptionCard {
                    SwitchRow(
                        title = "Auto-Surface on Headphones / BT",
                        subtitle = "Reveal Music Apps automatically when wired, USB, or Bluetooth audio connects",
                        checked = config.autoSurfaceOnHeadphones,
                        onCheckedChange = { checked ->
                            updateConfig { it.copy(autoSurfaceOnHeadphones = checked) }
                        }
                    )

                    OptionLabel("Hide Paused Player After")
                    ChipRow(
                        items = PauseTimeout.entries,
                        selected = config.pauseTimeout,
                        label = { it.label },
                        onSelect = { timeout -> updateConfig { it.copy(pauseTimeout = timeout) } }
                    )
                }
            }

            item(key = "bottom_spacer") { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (showAppPickerDialog) {
        AppPickerDialog(
            allApps = allApps,
            initialSelected = selectedApps.map { it.packageName },
            onDismiss = { showAppPickerDialog = false },
            onSave = { newPackages ->
                updateConfig {
                    it.copy(
                        pinnedPackages = newPackages,
                        hasCustomizedApps = true
                    )
                }
                showAppPickerDialog = false
            }
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 6.dp, start = 4.dp)
    )
}

@Composable
private fun OptionCard(content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun <T> ChipRow(
    items: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEach { item ->
            FilterChip(
                selected = item == selected,
                onClick = { onSelect(item) },
                label = { Text(label(item), maxLines = 1) }
            )
        }
    }
}

@Composable
private fun OptionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface
    )
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun AppPickerDialog(
    allApps: List<MusicAppInfo>,
    initialSelected: List<String>,
    onDismiss: () -> Unit,
    onSave: (List<String>) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(initialSelected) }

    val filtered = remember(allApps, search) {
        if (search.isBlank()) allApps
        else allApps.filter {
            it.label.contains(search, ignoreCase = true) ||
                it.packageName.contains(search, ignoreCase = true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select Music & Audio Apps", fontFamily = FontFamily.Monospace) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Search installed apps...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "${selected.size} selected (up to 6 displayed on widget)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(filtered, key = { it.packageName }) { app ->
                        val isChecked = app.packageName in selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    selected = if (isChecked) {
                                        selected - app.packageName
                                    } else {
                                        selected + app.packageName
                                    }
                                }
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { nowChecked ->
                                    selected = if (nowChecked) {
                                        if (app.packageName !in selected) selected + app.packageName else selected
                                    } else {
                                        selected - app.packageName
                                    }
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = app.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = app.packageName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (app.isDetectedAudioApp) {
                                Icon(
                                    imageVector = Icons.Default.Headphones,
                                    contentDescription = "Detected audio app",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(selected) }) {
                Text("Save (${selected.size})")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

private fun requestPinWidget(context: Context) {
    val manager = AppWidgetManager.getInstance(context)
    val provider = ComponentName(context, MonoDeckWidgetProvider::class.java)
    if (manager.isRequestPinAppWidgetSupported) {
        manager.requestPinAppWidget(provider, null, null)
    } else {
        Toast.makeText(
            context,
            "Long-press your home screen → Widgets → MonoDeck",
            Toast.LENGTH_LONG
        ).show()
    }
}

private fun createSampleAlbumArt(): Bitmap {
    val size = 96
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            0f, 0f, size.toFloat(), size.toFloat(),
            intArrayOf(0xFF120A33.toInt(), 0xFFB8336A.toInt(), 0xFFFF9F1C.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
    }
    canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), bgPaint)

    val sunPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFE57F.toInt() }
    canvas.drawCircle(size * 0.5f, size * 0.42f, size * 0.25f, sunPaint)

    val horizonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0E0922.toInt() }
    canvas.drawRect(0f, size * 0.66f, size.toFloat(), size.toFloat(), horizonPaint)
    return bmp
}

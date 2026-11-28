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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.sujan.monodeck.data.ResolvedDeckMode
import com.sujan.monodeck.data.ThemeMode
import com.sujan.monodeck.media.MediaMonitorService
import com.sujan.monodeck.render.AsciiWidgetRenderer
import com.sujan.monodeck.widget.MonoDeckWidgetProvider
import kotlin.math.roundToInt

private enum class PreviewTab(val label: String) {
    PLAYING("Now Playing"),
    APPS("Audio Ready"),
    IDLE("Idle")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
    var allApps by remember { mutableStateOf(appRepo.getAllLaunchableApps()) }
    var showAppPickerDialog by remember { mutableStateOf(false) }

    var previewTab by remember { mutableStateOf(PreviewTab.PLAYING) }
    var previewCompact by remember { mutableStateOf(false) }

    // Refresh permission status whenever user returns from Android Notification Access settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotificationAccess = MediaMonitorService.isNotificationAccessEnabled(context)
                allApps = appRepo.getAllLaunchableApps()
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

    val selectedApps = remember(config, allApps) {
        appRepo.getSelectedMusicApps(config)
    }

    val sampleArt = remember { createSampleAlbumArt() }
    val previewBitmap = remember(config, previewTab, previewCompact, selectedApps, hasNotificationAccess) {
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
            audioDevice = AudioDeviceState(isExternalAudioConnected = true, deviceLabel = "HEADPHONES"),
            hasNotificationAccess = hasNotificationAccess
        )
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
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Live Interactive Preview Card
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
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

                        // Simulated wallpaper backdrop so translucent & transparent wireframe modes pop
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
                                .padding(14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val effectiveCompact = when (config.layoutMode) {
                                LayoutMode.COMPACT -> true
                                LayoutMode.FULL -> false
                                LayoutMode.AUTO -> previewCompact
                            }
                            Image(
                                bitmap = previewBitmap.asImageBitmap(),
                                contentDescription = "Live MonoDeck widget preview",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(if (effectiveCompact) 66.dp else 148.dp)
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PreviewTab.entries.forEach { tab ->
                                FilterChip(
                                    selected = previewTab == tab,
                                    onClick = { previewTab = tab },
                                    label = { Text(tab.label) }
                                )
                            }
                        }
                    }
                }
            }

            // 2. Setup & Pin Widget Card
            item {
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
                        modifier = Modifier.padding(16.dp),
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
                                    text = if (hasNotificationAccess) {
                                        "Media Access Active ✓"
                                    } else {
                                        "Notification Access Required"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (hasNotificationAccess) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    }
                                )
                                Text(
                                    text = if (hasNotificationAccess) {
                                        "MonoDeck can read all active music sessions & control playback."
                                    } else {
                                        "Enable Notification Access for MonoDeck so it can control Spotify, YT Music, podcasts, and more."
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

            // 3. Music & Audio Apps Section
            item {
                SettingsSectionCard(title = "MUSIC & AUDIO APPS") {
                    Text(
                        text = if (config.hasCustomizedApps) {
                            "Custom pinned order (${selectedApps.size} active)"
                        } else {
                            "Auto-detected installed audio apps (${selectedApps.size} shown)"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    selectedApps.forEachIndexed { idx, app ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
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
                                text = "[${app.label.uppercase()}]",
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

                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Max apps on widget: ${config.maxAppsShown}",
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

            // 4. Layout & ASCII Style Section
            item {
                SettingsSectionCard(title = "ASCII & LAYOUT DESIGN") {
                    OptionLabel("Layout Size Mode")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LayoutMode.entries.forEach { mode ->
                            FilterChip(
                                selected = config.layoutMode == mode,
                                onClick = { updateConfig { it.copy(layoutMode = mode) } },
                                label = { Text(mode.label) }
                            )
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                    OptionLabel("ASCII Album Art Style")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AsciiArtStyle.entries.forEach { style ->
                            FilterChip(
                                selected = config.asciiArtStyle == style,
                                onClick = { updateConfig { it.copy(asciiArtStyle = style) } },
                                label = { Text("${style.label} (${style.previewSample})") }
                            )
                        }
                    }

                    if (config.asciiArtStyle != AsciiArtStyle.HIDDEN) {
                        OptionLabel("ASCII Art Resolution")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AsciiDetailLevel.entries.forEach { level ->
                                FilterChip(
                                    selected = config.asciiDetailLevel == level,
                                    onClick = { updateConfig { it.copy(asciiDetailLevel = level) } },
                                    label = { Text(level.label) }
                                )
                            }
                        }

                        OptionLabel("ASCII Art Color")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AsciiColorMode.entries.forEach { colorMode ->
                                FilterChip(
                                    selected = config.asciiColorMode == colorMode,
                                    onClick = { updateConfig { it.copy(asciiColorMode = colorMode) } },
                                    label = { Text(colorMode.label) }
                                )
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                    OptionLabel("Border Frame Characters")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BorderStyle.entries.forEach { border ->
                            FilterChip(
                                selected = config.borderStyle == border,
                                onClick = { updateConfig { it.copy(borderStyle = border) } },
                                label = { Text("${border.tl}${border.h}${border.tr} ${border.label}", fontFamily = FontFamily.Monospace) }
                            )
                        }
                    }

                    SwitchRow(
                        title = "ASCII Progress Bar",
                        subtitle = "Render [█████░░░░░] & track timer in Now Playing",
                        checked = config.showProgressBar,
                        onCheckedChange = { checked -> updateConfig { it.copy(showProgressBar = checked) } }
                    )
                }
            }

            // 5. Material You Colors & Surface Section
            item {
                SettingsSectionCard(title = "MATERIAL YOU & SURFACE") {
                    OptionLabel("Color Source")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ColorSource.entries.forEach { src ->
                            FilterChip(
                                selected = config.colorSource == src,
                                onClick = { updateConfig { it.copy(colorSource = src) } },
                                label = { Text(src.label) }
                            )
                        }
                    }

                    OptionLabel("Theme Polarity")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { tm ->
                            FilterChip(
                                selected = config.themeMode == tm,
                                onClick = { updateConfig { it.copy(themeMode = tm) } },
                                label = { Text(tm.label) }
                            )
                        }
                    }

                    OptionLabel("Widget Background")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BackgroundStyle.entries.forEach { bg ->
                            FilterChip(
                                selected = config.backgroundStyle == bg,
                                onClick = { updateConfig { it.copy(backgroundStyle = bg) } },
                                label = { Text(bg.label) }
                            )
                        }
                    }
                }
            }

            // 6. Contextual Niagara-Style Behavior Section
            item {
                SettingsSectionCard(title = "CONTEXTUAL BEHAVIOR") {
                    OptionLabel("Idle State (When Nothing Plays)")
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                    SwitchRow(
                        title = "Auto-Surface on Headphones",
                        subtitle = "Reveal Music Apps automatically when wired, USB, or Bluetooth audio connects",
                        checked = config.autoSurfaceOnHeadphones,
                        onCheckedChange = { checked ->
                            updateConfig { it.copy(autoSurfaceOnHeadphones = checked) }
                        }
                    )

                    OptionLabel("Hide Paused Player After")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PauseTimeout.entries.forEach { timeout ->
                            FilterChip(
                                selected = config.pauseTimeout == timeout,
                                onClick = { updateConfig { it.copy(pauseTimeout = timeout) } },
                                label = { Text(timeout.label) }
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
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
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            content()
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
    val size = 64
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            0f, 0f, size.toFloat(), size.toFloat(),
            intArrayOf(0xFF1A103D.toInt(), 0xFFB8336A.toInt(), 0xFFFF9F1C.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
    }
    canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), bgPaint)

    val sunPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFE066.toInt() }
    canvas.drawCircle(size * 0.5f, size * 0.42f, size * 0.24f, sunPaint)

    val horizonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0E0922.toInt() }
    canvas.drawRect(0f, size * 0.65f, size.toFloat(), size.toFloat(), horizonPaint)
    return bmp
}

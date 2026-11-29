package com.sujan.monodeck.ui

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sujan.monodeck.data.AppDisplayStyle
import com.sujan.monodeck.data.AppSortMode
import com.sujan.monodeck.data.AsciiArtStyle
import com.sujan.monodeck.data.AsciiColorMode
import com.sujan.monodeck.data.AsciiDetailLevel
import com.sujan.monodeck.data.AudioDeviceState
import com.sujan.monodeck.data.BackgroundStyle
import com.sujan.monodeck.data.BorderStyle
import com.sujan.monodeck.data.ColorSource
import com.sujan.monodeck.data.DeckConfig
import com.sujan.monodeck.data.DeckConfigJson
import com.sujan.monodeck.data.DeckPreferences
import com.sujan.monodeck.data.DeckRuntimeStore
import com.sujan.monodeck.data.IdleMode
import com.sujan.monodeck.data.LayoutMode
import com.sujan.monodeck.data.MediaSnapshot
import com.sujan.monodeck.data.MusicAppInfo
import com.sujan.monodeck.data.MusicAppRepository
import com.sujan.monodeck.data.PauseTimeout
import com.sujan.monodeck.data.PlayingDockMode
import com.sujan.monodeck.data.ProgressBarStyle
import com.sujan.monodeck.data.ResolvedDeckMode
import com.sujan.monodeck.data.ThemeMode
import com.sujan.monodeck.data.TimeDisplayMode
import com.sujan.monodeck.data.WidgetFont
import com.sujan.monodeck.media.AudioOutputMonitor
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

private const val GLOBAL_PROFILE_ID = -1

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonoDeckSettingsScreen(
    initialWidgetId: Int,
    isWidgetConfigureFlow: Boolean,
    onFinishConfigure: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val prefs = remember { DeckPreferences(context) }
    val appRepo = remember { MusicAppRepository(context) }

    var placedWidgetIds by remember { mutableStateOf(MonoDeckWidgetProvider.getPlacedWidgetIds(context).toList()) }
    var activeProfileId by remember {
        mutableIntStateOf(
            if (initialWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID && initialWidgetId > 0) {
                initialWidgetId
            } else {
                GLOBAL_PROFILE_ID
            }
        )
    }

    var config by remember(activeProfileId) {
        mutableStateOf(
            if (activeProfileId == GLOBAL_PROFILE_ID) prefs.load()
            else prefs.loadForWidget(activeProfileId)
        )
    }
    var hasCustomProfile by remember(activeProfileId) {
        mutableStateOf(activeProfileId != GLOBAL_PROFILE_ID && prefs.hasCustomProfile(activeProfileId))
    }

    var hasNotificationAccess by remember {
        mutableStateOf(MediaMonitorService.isNotificationAccessEnabled(context))
    }
    var hasBluetoothPermission by remember {
        mutableStateOf(AudioOutputMonitor.hasBluetoothConnectPermission(context))
    }
    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasBluetoothPermission = granted
        MonoDeckWidgetProvider.updateAllWidgets(context)
    }

    var selectedApps by remember { mutableStateOf<List<MusicAppInfo>>(emptyList()) }
    var allApps by remember { mutableStateOf<List<MusicAppInfo>>(emptyList()) }
    var isLoadingAllApps by remember { mutableStateOf(false) }
    var showAppPickerDialog by remember { mutableStateOf(false) }
    var showIgnoredPickerDialog by remember { mutableStateOf(false) }

    fun updateConfig(transform: (DeckConfig) -> DeckConfig) {
        val updated = transform(config)
        config = updated
        if (activeProfileId == GLOBAL_PROFILE_ID) {
            prefs.save(updated)
        } else {
            prefs.saveForWidget(activeProfileId, updated)
            hasCustomProfile = true
        }
        MonoDeckWidgetProvider.updateAllWidgets(context)
    }

    val exportPresetLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            val ok = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(DeckConfigJson.export(config).toByteArray(Charsets.UTF_8))
                }
                true
            }.getOrDefault(false)
            Toast.makeText(
                context,
                if (ok) "Preset exported!" else "Could not export preset",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val importPresetLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val imported = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()?.let { DeckConfigJson.import(it) }
            if (imported != null) {
                updateConfig { imported }
                MediaMonitorService.instance?.refreshSessionsNow()
                Toast.makeText(context, "Preset imported!", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Invalid MonoDeck preset JSON", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Fast startup path (~4ms): resolve ONLY the active music apps instead of scanning 200+ installed apps
    LaunchedEffect(config.pinnedPackages, config.hasCustomizedApps, config.maxAppsShown, config.appSortMode) {
        selectedApps = withContext(Dispatchers.IO) {
            appRepo.getFastSelectedMusicApps(config, prefs.getAppMruMap())
        }
    }

    // Load full installed app list lazily ONLY when the user opens either app picker dialog
    LaunchedEffect(showAppPickerDialog, showIgnoredPickerDialog) {
        if ((showAppPickerDialog || showIgnoredPickerDialog) && allApps.isEmpty() && !isLoadingAllApps) {
            isLoadingAllApps = true
            allApps = withContext(Dispatchers.IO) { appRepo.getAllLaunchableApps() }
            isLoadingAllApps = false
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotificationAccess = MediaMonitorService.isNotificationAccessEnabled(context)
                hasBluetoothPermission = AudioOutputMonitor.hasBluetoothConnectPermission(context)
                placedWidgetIds = MonoDeckWidgetProvider.getPlacedWidgetIds(context).toList()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val scrollState = rememberScrollState()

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
                        ) { Text("Done") }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 0. Per-Widget Profile Switcher (when 1+ widgets are placed on the home screen)
            if (placedWidgetIds.isNotEmpty()) {
                val profileOptions = remember(placedWidgetIds) {
                    listOf(GLOBAL_PROFILE_ID) + placedWidgetIds
                }
                FlatCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "WIDGET PROFILE",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (activeProfileId != GLOBAL_PROFILE_ID && hasCustomProfile) {
                            Text(
                                text = "Reset to Global",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        prefs.clearWidgetProfile(activeProfileId)
                                        hasCustomProfile = false
                                        config = prefs.load()
                                        MonoDeckWidgetProvider.updateAllWidgets(context)
                                    }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    OptionGrid(
                        items = profileOptions,
                        columns = if (profileOptions.size <= 3) profileOptions.size else 3,
                        selected = activeProfileId,
                        label = { id ->
                            if (id == GLOBAL_PROFILE_ID) {
                                "Global"
                            } else {
                                val idx = placedWidgetIds.indexOf(id) + 1
                                val customMark = if (prefs.hasCustomProfile(id)) "*" else ""
                                "Widget #$idx$customMark"
                            }
                        },
                        onSelect = { id -> activeProfileId = id }
                    )

                    Text(
                        text = if (activeProfileId == GLOBAL_PROFILE_ID) {
                            "Editing default settings shared by all non-customized widgets."
                        } else if (hasCustomProfile) {
                            "Independent profile active for this widget (*)."
                        } else {
                            "Inheriting Global settings. Changing any option below creates a separate profile for this widget."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 1. Live Interactive Preview (isolated recomposition scope so async bitmap render never stutters scrolling)
            LivePreviewCard(
                config = config,
                selectedApps = selectedApps,
                hasNotificationAccess = hasNotificationAccess
            )

            // 2. Setup & Pin Widget
            FlatCard(
                containerColor = if (hasNotificationAccess) {
                    MaterialTheme.colorScheme.surfaceContainer
                } else {
                    MaterialTheme.colorScheme.errorContainer
                }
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
                                "Tap header [⇄] to cycle sessions, [◈ BT] to switch audio output."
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
                        ) { Text("Grant Access") }
                    } else {
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Permissions") }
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

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !hasBluetoothPermission) {
                    OutlinedButton(
                        onClick = { btPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Bluetooth, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Allow Bluetooth Battery % in Header")
                    }
                }
            }

            // 3. Music & Audio Apps
            SectionHeader("MUSIC & AUDIO APPS")

            FlatCard {
                OptionLabel("App Button Style in Widget")
                OptionGrid(
                    items = AppDisplayStyle.entries,
                    columns = 2,
                    selected = config.appDisplayStyle,
                    label = { it.label },
                    onSelect = { style -> updateConfig { it.copy(appDisplayStyle = style) } }
                )

                OptionLabel("App Dock Ordering")
                OptionGrid(
                    items = AppSortMode.entries,
                    columns = 2,
                    selected = config.appSortMode,
                    label = { it.label },
                    onSelect = { sort -> updateConfig { it.copy(appSortMode = sort) } }
                )
                Text(
                    text = config.appSortMode.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                OptionLabel("Apps Dock While Playing (4×2)")
                OptionGrid(
                    items = PlayingDockMode.entries,
                    columns = 3,
                    selected = config.playingDockMode,
                    label = {
                        when (it) {
                            PlayingDockMode.ON_HEADPHONES -> "On BT / Audio"
                            PlayingDockMode.ALWAYS -> "Always"
                            PlayingDockMode.SEPARATE -> "Separate"
                        }
                    },
                    onSelect = { dock -> updateConfig { it.copy(playingDockMode = dock) } }
                )
                Text(
                    text = config.playingDockMode.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                SwitchRow(
                    title = "Expand Dock In-Place on [APPS]",
                    subtitle = "Tapping [APPS] on a 4×2 player reveals the bottom dock without leaving Now Playing",
                    checked = config.inlineDockOnTap,
                    onCheckedChange = { checked -> updateConfig { it.copy(inlineDockOnTap = checked) } }
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                selectedApps.forEachIndexed { idx, app ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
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
                            modifier = Modifier.size(30.dp)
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
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(Icons.Default.ArrowDownward, contentDescription = "Move down", modifier = Modifier.size(16.dp))
                        }
                        IconButton(
                            onClick = {
                                val list = selectedApps.map { it.packageName }.toMutableList()
                                list.removeAt(idx)
                                updateConfig { it.copy(pinnedPackages = list, hasCustomizedApps = true) }
                            },
                            modifier = Modifier.size(30.dp)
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
                        ) { Text("Auto-Detect") }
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

            // 4. ASCII & Layout Design
            SectionHeader("ASCII, ART & TYPOGRAPHY")

            FlatCard {
                OptionLabel("Layout Size Mode")
                OptionGrid(
                    items = LayoutMode.entries,
                    columns = 3,
                    selected = config.layoutMode,
                    label = {
                        when (it) {
                            LayoutMode.AUTO -> "Auto"
                            LayoutMode.COMPACT -> "Compact 4×1"
                            LayoutMode.FULL -> "Full 4×2"
                        }
                    },
                    onSelect = { mode -> updateConfig { it.copy(layoutMode = mode) } }
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                OptionLabel("Album Art Style")
                OptionGrid(
                    items = AsciiArtStyle.entries,
                    columns = 2,
                    selected = config.asciiArtStyle,
                    label = { "${it.label} (${it.previewSample})" },
                    onSelect = { style -> updateConfig { it.copy(asciiArtStyle = style) } }
                )

                if (config.asciiArtStyle != AsciiArtStyle.HIDDEN && config.asciiArtStyle != AsciiArtStyle.ACTUAL_THUMBNAIL) {
                    OptionLabel("Art Resolution")
                    OptionGrid(
                        items = AsciiDetailLevel.entries,
                        columns = 3,
                        selected = config.asciiDetailLevel,
                        label = { it.label },
                        onSelect = { lvl -> updateConfig { it.copy(asciiDetailLevel = lvl) } }
                    )

                    OptionLabel("Art Color Mode")
                    OptionGrid(
                        items = AsciiColorMode.entries,
                        columns = 2,
                        selected = config.asciiColorMode,
                        label = {
                            when (it) {
                                AsciiColorMode.MONOCHROME -> "Material Mono"
                                AsciiColorMode.FULL_COLOR -> "Full Color"
                            }
                        },
                        onSelect = { cm -> updateConfig { it.copy(asciiColorMode = cm) } }
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                OptionLabel("Monospace Font")
                OptionGrid(
                    items = WidgetFont.entries,
                    columns = 2,
                    selected = config.widgetFont,
                    label = { it.label },
                    onSelect = { font -> updateConfig { it.copy(widgetFont = font) } }
                )

                OptionLabel("Border Frame Characters")
                OptionGrid(
                    items = BorderStyle.entries,
                    columns = 2,
                    selected = config.borderStyle,
                    label = { "${it.tl}${it.h}${it.tr} ${it.label}" },
                    onSelect = { b -> updateConfig { it.copy(borderStyle = b) } }
                )

                SwitchRow(
                    title = "ASCII Progress Bar",
                    subtitle = "Render progress bar & timer in Now Playing",
                    checked = config.showProgressBar,
                    onCheckedChange = { checked -> updateConfig { it.copy(showProgressBar = checked) } }
                )

                if (config.showProgressBar) {
                    OptionLabel("Progress Bar Style")
                    OptionGrid(
                        items = ProgressBarStyle.entries,
                        columns = 2,
                        selected = config.progressBarStyle,
                        label = { "${it.label} (${it.sample})" },
                        onSelect = { style -> updateConfig { it.copy(progressBarStyle = style) } }
                    )

                    OptionLabel("Timer Display")
                    OptionGrid(
                        items = TimeDisplayMode.entries,
                        columns = 3,
                        selected = config.timeDisplayMode,
                        label = { "${it.label}" },
                        onSelect = { tm -> updateConfig { it.copy(timeDisplayMode = tm) } }
                    )
                }

                SwitchRow(
                    title = "ASCII Equalizer (▁▄█▆)",
                    subtitle = "Show pulsing equalizer bars in header while playing",
                    checked = config.showEqualizer,
                    onCheckedChange = { checked -> updateConfig { it.copy(showEqualizer = checked) } }
                )
            }

            // 5. Material You & Surface
            SectionHeader("MATERIAL YOU & SURFACE")

            FlatCard {
                OptionLabel("Color Source")
                OptionGrid(
                    items = ColorSource.entries,
                    columns = 2,
                    selected = config.colorSource,
                    label = { it.label },
                    onSelect = { src -> updateConfig { it.copy(colorSource = src) } }
                )

                OptionLabel("Theme Polarity")
                OptionGrid(
                    items = ThemeMode.entries,
                    columns = 3,
                    selected = config.themeMode,
                    label = {
                        when (it) {
                            ThemeMode.SYSTEM -> "System"
                            ThemeMode.DARK -> "Dark"
                            ThemeMode.LIGHT -> "Light"
                        }
                    },
                    onSelect = { tm -> updateConfig { it.copy(themeMode = tm) } }
                )

                OptionLabel("Widget Background")
                OptionGrid(
                    items = BackgroundStyle.entries,
                    columns = 2,
                    selected = config.backgroundStyle,
                    label = { it.label },
                    onSelect = { bg -> updateConfig { it.copy(backgroundStyle = bg) } }
                )

                SwitchRow(
                    title = "Ambient Album-Art Glow",
                    subtitle = "Wash a subtle color gradient from the active album cover behind the ASCII frame",
                    checked = config.ambientArtGlow,
                    onCheckedChange = { checked -> updateConfig { it.copy(ambientArtGlow = checked) } }
                )
            }

            // 6. Contextual Behavior
            SectionHeader("CONTEXTUAL & AUDIOBOOK BEHAVIOR")

            FlatCard {
                FilledTonalButton(
                    onClick = { showIgnoredPickerDialog = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Block, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (config.ignoredPackages.isEmpty()) {
                            "Ignored Media Apps (None)"
                        } else {
                            "Ignored Media Apps (${config.ignoredPackages.size} blocked)"
                        }
                    )
                }
                Text(
                    text = "Block video, browser, or social apps (e.g. YouTube, Chrome) so they never hijack the music widget.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                SwitchRow(
                    title = "Smart Audiobook & Podcast Mode",
                    subtitle = "Show playback speed (e.g. 1.6x) and rewind/forward badges for seek-only players",
                    checked = config.smartAudiobookMode,
                    onCheckedChange = { checked -> updateConfig { it.copy(smartAudiobookMode = checked) } }
                )

                SwitchRow(
                    title = "Bluetooth Battery % in Header",
                    subtitle = "Display connected earbuds/headset battery next to [◈ BT]",
                    checked = config.showBtBattery,
                    onCheckedChange = { checked -> updateConfig { it.copy(showBtBattery = checked) } }
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                OptionLabel("Idle State (When Nothing Plays)")
                IdleMode.entries.forEach { idle ->
                    val selected = config.idleMode == idle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerHigh
                            )
                            .border(
                                width = if (selected) 1.5.dp else 0.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { updateConfig { it.copy(idleMode = idle) } }
                            .padding(12.dp),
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

                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                SwitchRow(
                    title = "Auto-Surface on Headphones / BT",
                    subtitle = "Reveal Music Apps automatically when wired, USB, or Bluetooth audio connects",
                    checked = config.autoSurfaceOnHeadphones,
                    onCheckedChange = { checked ->
                        updateConfig { it.copy(autoSurfaceOnHeadphones = checked) }
                    }
                )

                OptionLabel("Hide Paused Player After")
                OptionGrid(
                    items = PauseTimeout.entries,
                    columns = 2,
                    selected = config.pauseTimeout,
                    label = { it.label },
                    onSelect = { timeout -> updateConfig { it.copy(pauseTimeout = timeout) } }
                )
            }

            // 7. Backup & Share Preset
            SectionHeader("BACKUP & PRESETS")

            FlatCard {
                Text(
                    text = "Export the active profile as JSON to share presets or restore on another phone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = { exportPresetLauncher.launch("monodeck-preset.json") },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export JSON")
                    }
                    OutlinedButton(
                        onClick = { importPresetLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import JSON")
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }

    if (showAppPickerDialog) {
        AppPickerDialog(
            title = "Select Music & Audio Apps",
            subtitle = "selected (up to 6 displayed on widget)",
            allApps = allApps,
            isLoading = isLoadingAllApps,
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

    if (showIgnoredPickerDialog) {
        AppPickerDialog(
            title = "Ignored Media Sources",
            subtitle = "blocked from showing in widget",
            allApps = allApps,
            isLoading = isLoadingAllApps,
            initialSelected = config.ignoredPackages.toList(),
            onDismiss = { showIgnoredPickerDialog = false },
            onSave = { blocked ->
                val blockedSet = blocked.toSet()
                updateConfig { it.copy(ignoredPackages = blockedSet) }
                // Sync global ignored list as well so MediaMonitorService filters immediately
                if (activeProfileId != GLOBAL_PROFILE_ID) {
                    val global = prefs.load()
                    prefs.save(global.copy(ignoredPackages = blockedSet))
                }
                MediaMonitorService.instance?.refreshSessionsNow()
                showIgnoredPickerDialog = false
            }
        )
    }
}

@Composable
private fun LivePreviewCard(
    config: DeckConfig,
    selectedApps: List<MusicAppInfo>,
    hasNotificationAccess: Boolean
) {
    val context = LocalContext.current
    var previewTab by remember { mutableStateOf(PreviewTab.PLAYING) }
    var previewCompact by remember { mutableStateOf(false) }
    var previewImage by remember { mutableStateOf<ImageBitmap?>(null) }
    val sampleArt = remember { createSampleAlbumArt() }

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
                albumArt = sampleArt,
                playbackSpeed = 1.0f,
                sessionCount = 2,
                eqPhase = 1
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
                audioDevice = AudioDeviceState(
                    isExternalAudioConnected = true,
                    deviceLabel = "BUDS",
                    batteryLevel = 85
                ),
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

    FlatCard {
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
                LightPill(
                    text = if (previewCompact) "4×1 Compact" else "4×2 Full",
                    selected = previewCompact,
                    onClick = { previewCompact = !previewCompact }
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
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

        OptionGrid(
            items = PreviewTab.entries,
            columns = 3,
            selected = previewTab,
            label = { it.label },
            onSelect = { previewTab = it }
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
private fun FlatCard(
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(containerColor)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        content()
    }
}

@Composable
private fun <T> OptionGrid(
    items: List<T>,
    columns: Int,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit
) {
    val safeCols = columns.coerceAtLeast(1)
    val rows = remember(items, safeCols) { items.chunked(safeCols) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowItems.forEach { item ->
                    LightPill(
                        text = label(item),
                        selected = item == selected,
                        onClick = { onSelect(item) },
                        modifier = Modifier.weight(1f)
                    )
                }
                repeat(safeCols - rowItems.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun LightPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    val fg = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(if (selected) 1.5.dp else 0.75.dp, borderColor, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontFamily = FontFamily.Monospace,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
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
    title: String,
    subtitle: String,
    allApps: List<MusicAppInfo>,
    isLoading: Boolean,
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
        title = { Text(title, fontFamily = FontFamily.Monospace) },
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
                    text = if (isLoading) "Scanning installed apps..." else "${selected.size} $subtitle",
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

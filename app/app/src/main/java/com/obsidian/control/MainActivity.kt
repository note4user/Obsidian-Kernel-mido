package com.obsidian.control

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val prefs = remember { EngineBridge.prefs(context) }
            var themeMode by remember { mutableIntStateOf(prefs.getInt(EngineBridge.KEY_THEME_MODE, 0)) }
            var amoled by remember { mutableStateOf(prefs.getBoolean(EngineBridge.KEY_AMOLED, true)) }

            val isDark = when (themeMode) {
                1 -> false
                2 -> true
                else -> isSystemInDarkTheme()
            }
            val baseScheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (isDark) darkColorScheme() else lightColorScheme()
            }
            val colorScheme = if (isDark && amoled) {
                baseScheme.copy(
                    background = Color.Black,
                    surface = Color.Black,
                    surfaceContainerLowest = Color.Black,
                    surfaceContainerLow = Color(0xFF09090C),
                    surfaceContainer = Color(0xFF111115),
                    surfaceContainerHigh = Color(0xFF18181E),
                    surfaceContainerHighest = Color(0xFF202028)
                )
            } else if (isDark) {
                baseScheme.copy(
                    background = Color(0xFF1A1920),
                    surface = Color(0xFF1A1920),
                    surfaceContainerLowest = Color(0xFF1A1920),
                    surfaceContainerLow = Color(0xFF232129),
                    surfaceContainer = Color(0xFF28262F),
                    surfaceContainerHigh = Color(0xFF32303B),
                    surfaceContainerHighest = Color(0xFF3C3A47)
                )
            } else {
                baseScheme
            }

            MaterialTheme(colorScheme = colorScheme) {
                ObsidianScreen(
                    isDark = isDark,
                    themeMode = themeMode,
                    onThemeModeChange = {
                        themeMode = it
                        prefs.edit().putInt(EngineBridge.KEY_THEME_MODE, it).apply()
                    },
                    amoled = amoled,
                    onAmoledChange = {
                        amoled = it
                        prefs.edit().putBoolean(EngineBridge.KEY_AMOLED, it).apply()
                    }
                )
            }
        }
    }
}

private val SCREEN_OFF_CAPS = intArrayOf(652800, 1036800, 1401600, 1689600)
private val SCREEN_OFF_LABELS = listOf("652.8 MHz", "1.04 GHz", "1.40 GHz", "1.69 GHz")

private val THERMAL_VALUES = listOf("40000 43000 46000", "42000 45000 48000", "44000 47000 50000")
private val THERMAL_LABELS = listOf("Cool (40/43/46 °C)", "Balanced (42/45/48 °C)", "Perf (44/47/50 °C)")

private val GPU_GOVS = listOf("msm-adreno-tz", "simple_ondemand", "performance", "powersave")
private val GPU_FREQS = longArrayOf(
    133330000L, 216000000L, 320000000L, 400000000L,
    510000000L, 560000000L, 650000000L, 725000000L
)
private val GPU_FREQ_LABELS = listOf(
    "133 MHz", "216 MHz", "320 MHz", "400 MHz",
    "510 MHz", "560 MHz", "650 MHz", "725 MHz"
)
private val IO_SCHEDS = listOf("mq-deadline", "kyber", "bfq", "none")
private val VM_LABELS = listOf("Battery (80)", "Balanced (60)", "Gaming (30)")
private val PROFILE_SHORT_NAMES = listOf("Battery", "Balanced", "Perf", "Cool")
private val PROFILE_FREQS = listOf("1.8G", "2.0G", "2.2G", "1.4G")
private val PROFILE_NAMES = listOf("Battery 1.8G", "Balanced 2.0G", "Perf 2.2G", "Cool 1.4G")

private data class AppEntry(val label: String, val pkg: String)
private data class ModInfo(
    val id: String,
    val name: String,
    val version: String,
    val desc: String,
    val enabled: Boolean,
    val liveStatus: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ObsidianScreen(
    isDark: Boolean,
    themeMode: Int,
    onThemeModeChange: (Int) -> Unit,
    amoled: Boolean,
    onAmoledChange: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val prefs = remember { EngineBridge.prefs(context) }

    var status by remember { mutableStateOf(EngineBridge.Status()) }
    var engineEnabled by remember { mutableStateOf(prefs.getBoolean(EngineBridge.KEY_ENABLED, true)) }
    var selectedProfile by remember { mutableIntStateOf(prefs.getInt(EngineBridge.KEY_PROFILE, 1)) }
    var autoGame by remember { mutableStateOf(prefs.getBoolean(EngineBridge.KEY_AUTO_GAME, false)) }
    var applyBoot by remember { mutableStateOf(prefs.getBoolean(EngineBridge.KEY_APPLY_BOOT, false)) }
    var selectedGames by remember { mutableStateOf(EngineBridge.getSelectedGames(context)) }

    var screenOffIdx by remember {
        mutableIntStateOf(SCREEN_OFF_CAPS.indexOf(prefs.getInt(EngineBridge.KEY_SCREEN_OFF_CAP, 1036800)).coerceAtLeast(1))
    }
    var thermalIdx by remember {
        mutableIntStateOf(THERMAL_VALUES.indexOf(prefs.getString(EngineBridge.KEY_THERMAL_PRESET, "42000 45000 48000")).coerceAtLeast(1))
    }
    var gpuGovIdx by remember {
        mutableIntStateOf(GPU_GOVS.indexOf(prefs.getString(EngineBridge.KEY_GPU_GOV, "msm-adreno-tz")).coerceAtLeast(0))
    }
    var gpuMinIdx by remember {
        mutableIntStateOf(GPU_FREQS.indexOf(prefs.getLong(EngineBridge.KEY_GPU_MIN, 216000000L)).coerceAtLeast(1))
    }
    var gpuMaxIdx by remember {
        mutableIntStateOf(GPU_FREQS.indexOf(prefs.getLong(EngineBridge.KEY_GPU_MAX, 725000000L)).coerceAtLeast(7))
    }
    var ioIdx by remember {
        mutableIntStateOf(IO_SCHEDS.indexOf(prefs.getString(EngineBridge.KEY_IO_SCHED, "mq-deadline")).coerceAtLeast(0))
    }
    var vmIdx by remember { mutableIntStateOf(prefs.getInt(EngineBridge.KEY_VM_PRESET, 1)) }

    var showPicker by remember { mutableStateOf(false) }
    var showLauncher by remember { mutableStateOf(false) }
    var currentTab by remember { mutableIntStateOf(0) }

    var modulesLoaded by remember { mutableStateOf(false) }
    var installedMods by remember { mutableStateOf(listOf<ModInfo>()) }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val msg = withContext(Dispatchers.IO) {
                try {
                    val tmp = java.io.File(context.cacheDir, "mod_install.zip")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        tmp.outputStream().use { output -> input.copyTo(output) }
                    } ?: return@withContext "Cannot read selected zip"

                    val idRes = RootShell.exec(
                        "unzip -p '${tmp.absolutePath}' module.prop 2>/dev/null | sed -n 's/^id=//p' | tr -d '\\r\\n'"
                    )
                    val modId = idRes.stdout.trim()
                    if (modId.isEmpty() || !modId.matches(Regex("[a-zA-Z0-9_.-]+"))) {
                        tmp.delete()
                        return@withContext "Invalid module zip (missing id in module.prop)"
                    }
                    val modDir = "/data/adb/modules/$modId"
                    val installRes = RootShell.exec(
                        "mkdir -p '$modDir' && " +
                        "unzip -o '${tmp.absolutePath}' -d '$modDir' && " +
                        "rm -f '$modDir/disable' && " +
                        "if [ -f '$modDir/service.sh' ]; then " +
                        "  chmod 755 '$modDir/service.sh' && " +
                        "  pkill -f '$modDir/service.sh' 2>/dev/null || true; " +
                        "  nohup sh '$modDir/service.sh' >/dev/null 2>&1 </dev/null & " +
                        "fi"
                    )
                    tmp.delete()
                    if (installRes.ok()) "Installed & started $modId" else "Install failed — check root"
                } catch (e: Exception) {
                    "Error: ${e.message ?: "install failed"}"
                }
            }
            modulesLoaded = false
            snackbar.showSnackbar(msg)
        }
    }

    suspend fun refreshOnce() {
        val next = withContext(Dispatchers.IO) {
            var s = EngineBridge.readStatus()
            if (s.rootOk && s.enginePresent && !s.enabled && prefs.getBoolean(EngineBridge.KEY_ENABLED, true)) {
                EngineBridge.applySavedSettings(context)
                s = EngineBridge.readStatus()
            }
            s
        }
        status = next
        if (next.rootOk && next.enginePresent) {
            engineEnabled = next.enabled
            selectedProfile = next.profile
        }
        if (next.rootOk) {
            val gIdx = GPU_GOVS.indexOf(next.gpuGov)
            if (gIdx >= 0) gpuGovIdx = gIdx
            val minIdx = GPU_FREQS.indexOf(next.gpuMinHz)
            if (minIdx >= 0) gpuMinIdx = minIdx
            val maxIdx = GPU_FREQS.indexOf(next.gpuMaxHz)
            if (maxIdx >= 0) gpuMaxIdx = maxIdx
            vmIdx = when {
                next.swappiness >= 75 -> 0
                next.swappiness <= 40 -> 2
                else -> 1
            }
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            refreshOnce()
            delay(2000)
        }
    }

    fun runAction(msg: String, block: () -> Boolean) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) { block() }
            snackbar.showSnackbar(if (ok) msg else "Root command failed")
            refreshOnce()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Obsidian Control", fontWeight = FontWeight.Bold)
                        Text(
                            "mido",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                )
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                NavigationBarItem(
                    selected = currentTab == 0,
                    onClick = { currentTab = 0 },
                    icon = { Icon(Icons.Rounded.Speed, contentDescription = null) },
                    label = { Text("Engine") }
                )
                NavigationBarItem(
                    selected = currentTab == 1,
                    onClick = { currentTab = 1 },
                    icon = { Icon(Icons.Rounded.Extension, contentDescription = null) },
                    label = { Text("Modules") }
                )
                NavigationBarItem(
                    selected = currentTab == 2,
                    onClick = { currentTab = 2 },
                    icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                    label = { Text("Settings") }
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (currentTab == 1) {
                LaunchedEffect(currentTab, modulesLoaded) {
                    while (currentTab == 1) {
                        val res = withContext(Dispatchers.IO) {
                            RootShell.exec(
                                "echo lp=$(settings get global low_power 2>/dev/null); " +
                                "echo top=$(dumpsys activity activities 2>/dev/null | grep -E 'topResumedActivity|mResumedActivity' | head -n 1); " +
                                "for d in /data/adb/modules/obsidian_*; do " +
                                "  [ -d \"\$d\" ] || continue; " +
                                "  id=$(basename \"\$d\"); " +
                                "  name=$(sed -n 's/^name=//p' \"\$d/module.prop\" 2>/dev/null | head -n 1); " +
                                "  ver=$(sed -n 's/^version=//p' \"\$d/module.prop\" 2>/dev/null | head -n 1); " +
                                "  desc=$(sed -n 's/^description=//p' \"\$d/module.prop\" 2>/dev/null | head -n 1); " +
                                "  [ -f \"\$d/disable\" ] && en=0 || en=1; " +
                                "  echo \"MOD|\$id|\$name|\$ver|\$desc|\$en\"; " +
                                "done"
                            )
                        }
                        var lp = "0"
                        var top = ""
                        val parsed = mutableListOf<ModInfo>()
                        res.stdout.lines().forEach { line ->
                            val t = line.trim()
                            when {
                                t.startsWith("lp=") -> lp = t.removePrefix("lp=")
                                t.startsWith("top=") -> top = t.removePrefix("top=")
                                t.startsWith("MOD|") -> {
                                    val parts = t.split("|", limit = 6)
                                    if (parts.size >= 6) {
                                        val id = parts[1]
                                        val name = parts[2].ifEmpty { id }
                                        val ver = parts[3].ifEmpty { "v1.0" }
                                        val desc = parts[4]
                                        val en = parts[5] == "1"
                                        val live = when {
                                            !en -> "Disabled"
                                            id == "obsidian_always60" && top.contains("com.mojang.minecraftpe") -> "Boosting • Minecraft active"
                                            id == "obsidian_always60" && top.contains("org.supertuxkart.stk") -> "Boosting • SuperTuxKart active"
                                            id == "obsidian_always60" -> "Active • Waiting for MC / STK launch"
                                            id == "obsidian_extreme_battery" && lp == "1" -> "Active • Limiting CPU 1.69G / GPU 650M"
                                            id == "obsidian_extreme_battery" -> "Active • Turns on while on Battery Saver"
                                            else -> "Active"
                                        }
                                        parsed.add(ModInfo(id, name, ver, desc, en, live))
                                    }
                                }
                            }
                        }
                        installedMods = parsed
                        modulesLoaded = true
                        delay(3000)
                    }
                }

                SectionCard(title = "Modules", icon = Icons.Rounded.Extension) {
                    Button(
                        onClick = { zipPicker.launch(arrayOf("application/zip", "*/*")) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Install Module (.zip)")
                    }
                    if (!modulesLoaded) {
                        Text(
                            "Loading installed modules...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (installedMods.isEmpty()) {
                        Text(
                            "No Obsidian modules installed yet. Download a module .zip from the Obsidian repo and tap Install Module (.zip).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        installedMods.forEach { mod ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                "${mod.name} (${mod.version})",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                "Status: ${mod.liveStatus}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        Switch(
                                            checked = mod.enabled,
                                            onCheckedChange = { on ->
                                                runAction(if (on) "${mod.name} enabled" else "${mod.name} disabled") {
                                                    val cmd = if (on) {
                                                        "rm -f /data/adb/modules/${mod.id}/disable"
                                                    } else {
                                                        "touch /data/adb/modules/${mod.id}/disable"
                                                    }
                                                    val ok = RootShell.exec(cmd).ok()
                                                    modulesLoaded = false
                                                    ok
                                                }
                                            },
                                            thumbContent = if (mod.enabled) {
                                                { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
                                            } else null
                                        )
                                    }
                                    if (mod.desc.isNotEmpty()) {
                                        Text(
                                            mod.desc,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Text(
                        "Toggling a module off immediately restores stock behavior.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(12.dp))
                return@Column
            }

            if (currentTab == 2) {
                val themeLabels = listOf("System", "Light", "Dark")
                SectionCard(title = "Appearance", icon = Icons.Rounded.Palette) {
                    Text(
                        "Theme Mode",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        themeLabels.forEachIndexed { idx, label ->
                            SegmentedButton(
                                selected = themeMode == idx,
                                onClick = { onThemeModeChange(idx) },
                                shape = SegmentedButtonDefaults.itemShape(idx, themeLabels.size),
                                icon = {}
                            ) {
                                Text(label, maxLines = 1)
                            }
                        }
                    }
                    if (isDark) {
                        SwitchRow(
                            label = "AMOLED Pure Black",
                            checked = amoled,
                            onCheckedChange = onAmoledChange
                        )
                    }
                }
                SectionCard(title = "About & Actions", icon = Icons.Rounded.Info) {
                    Text(
                        "Obsidian Control v2.0 • Engine v${status.version}\nDevice: mido • Root: ${if (status.rootOk) "Enabled" else "Denied"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FilledTonalButton(
                        onClick = { scope.launch { refreshOnce(); snackbar.showSnackbar("Status refreshed") } },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Recheck Root & Engine Status")
                    }
                    OutlinedButton(
                        onClick = {
                            prefs.edit().clear().apply()
                            engineEnabled = true
                            selectedProfile = 1
                            autoGame = false
                            applyBoot = false
                            selectedGames = emptySet()
                            screenOffIdx = 1
                            thermalIdx = 1
                            gpuGovIdx = 0
                            gpuMinIdx = 1
                            gpuMaxIdx = 7
                            ioIdx = 0
                            vmIdx = 1
                            context.stopService(Intent(context, GameWatcherService::class.java))
                            runAction("Defaults restored") {
                                EngineBridge.applySavedSettings(context)
                                true
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Reset Saved Defaults")
                    }
                }
                Spacer(Modifier.height(12.dp))
                return@Column
            }
            // Root Status Banner
            val bannerColor = when {
                !status.rootOk || !status.enginePresent -> MaterialTheme.colorScheme.errorContainer
                !status.enabled -> MaterialTheme.colorScheme.surfaceContainerHigh
                else -> MaterialTheme.colorScheme.primaryContainer
            }
            val bannerContent = when {
                !status.rootOk || !status.enginePresent -> MaterialTheme.colorScheme.onErrorContainer
                !status.enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                else -> MaterialTheme.colorScheme.onPrimaryContainer
            }
            val bannerText = when {
                !status.rootOk -> "Root Denied — Grant su in KSU / Magisk"
                !status.enginePresent -> "Root Enabled • Flash Obsidian Engine kernel"
                !status.enabled -> "Root Enabled (KSU / Magisk) • Engine Dormant"
                else -> "Root Enabled (KSU / Magisk) • Engine v${status.version}"
            }
            val bannerIcon = if (status.rootOk && status.enginePresent) Icons.Rounded.VerifiedUser else Icons.Rounded.Warning

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { scope.launch { refreshOnce() } },
                shape = RoundedCornerShape(16.dp),
                color = bannerColor
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(bannerIcon, contentDescription = null, tint = bannerContent)
                    Text(
                        bannerText,
                        style = MaterialTheme.typography.titleSmall,
                        color = bannerContent,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Live Telemetry 2x2 Grid
            SectionCard(title = "Live Telemetry", icon = Icons.Rounded.MonitorHeart) {
                val displayCpuMax = if (status.realCpuMaxKhz > 0) status.realCpuMaxKhz else status.effMaxKhz
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricTile(
                        Modifier.weight(1f).fillMaxHeight(), Icons.Rounded.Speed, "CPU CLOCK",
                        "${status.realCpuCurKhz / 1000} MHz",
                        subValue = "Cap: ${status.effMinKhz / 1000}-${displayCpuMax / 1000} MHz"
                    )
                    MetricTile(
                        Modifier.weight(1f).fillMaxHeight(), Icons.Rounded.Thermostat, "THERMAL",
                        String.format("%.1f°C", status.tempMc / 1000.0),
                        subValue = "Stage ${status.thermalStage} • ${status.zone}"
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricTile(
                        Modifier.weight(1f).fillMaxHeight(), Icons.Rounded.Memory, "GPU CLOCK",
                        "${status.gpuCurHz / 1000000} MHz",
                        subValue = status.gpuGov
                    )
                    MetricTile(
                        Modifier.weight(1f).fillMaxHeight(), Icons.Rounded.Storage, "FREE RAM",
                        "${status.memAvailMb} MB",
                        subValue = "of ${status.memTotalMb} MB"
                    )
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "GPU: ${status.gpuGov}  •  I/O: ${status.ioSched}  •  PID: ${status.gamePid}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            // Engine & Profiles Card
            SectionCard(title = "Engine & Profiles", icon = Icons.Rounded.Tune) {
                SwitchRow(
                    label = "Engine Master Switch",
                    checked = engineEnabled,
                    onCheckedChange = { on ->
                        engineEnabled = on
                        prefs.edit().putBoolean(EngineBridge.KEY_ENABLED, on).apply()
                        runAction("Engine ${if (on) "ON" else "OFF"}") { EngineBridge.setEngineEnabled(on) }
                    }
                )
                val exBatteryActive = status.lowPower ||
                    (status.realCpuMaxKhz in 1..1700000 && status.gpuMaxHz in 1..650000000L)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    PROFILE_SHORT_NAMES.forEachIndexed { idx, name ->
                        SegmentedButton(
                            selected = !exBatteryActive && selectedProfile == idx,
                            onClick = {
                                selectedProfile = idx
                                prefs.edit().putInt(EngineBridge.KEY_PROFILE, idx).apply()
                                runAction("Profile: ${PROFILE_NAMES[idx]}") { EngineBridge.setProfile(idx) }
                            },
                            shape = SegmentedButtonDefaults.itemShape(idx, PROFILE_SHORT_NAMES.size),
                            icon = {}
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    name,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (!exBatteryActive && selectedProfile == idx) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                                Text(
                                    PROFILE_FREQS[idx],
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
                if (exBatteryActive) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.BatterySaver,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                "Ex Battery 1.69G Active (CPU 1.69G • GPU 650M • powersave)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                M3Dropdown("Screen-Off CPU Cap", SCREEN_OFF_LABELS, screenOffIdx) { idx ->
                    screenOffIdx = idx
                    val khz = SCREEN_OFF_CAPS[idx]
                    prefs.edit().putInt(EngineBridge.KEY_SCREEN_OFF_CAP, khz).apply()
                    runAction("Screen-off cap updated") { EngineBridge.setScreenOffCapKhz(khz) }
                }
                M3Dropdown("Thermal Guard", THERMAL_LABELS, thermalIdx) { idx ->
                    thermalIdx = idx
                    val valStr = THERMAL_VALUES[idx]
                    prefs.edit().putString(EngineBridge.KEY_THERMAL_PRESET, valStr).apply()
                    runAction("Thermal guard updated") { EngineBridge.setThermalThresholds(valStr) }
                }
            }

            // GPU, I/O & Memory Card
            SectionCard(title = "GPU, I/O & Memory", icon = Icons.Rounded.DeveloperBoard) {
                M3Dropdown("GPU Governor", GPU_GOVS, gpuGovIdx) { idx ->
                    gpuGovIdx = idx
                    val gov = GPU_GOVS[idx]
                    prefs.edit().putString(EngineBridge.KEY_GPU_GOV, gov).apply()
                    runAction("GPU gov: $gov") { EngineBridge.setGpuConfig(gov, 0, 0) }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f)) {
                        M3Dropdown("GPU Min", GPU_FREQ_LABELS, gpuMinIdx) { idx ->
                            gpuMinIdx = idx
                            val hz = GPU_FREQS[idx]
                            prefs.edit().putLong(EngineBridge.KEY_GPU_MIN, hz).apply()
                            runAction("GPU min: ${GPU_FREQ_LABELS[idx]}") { EngineBridge.setGpuConfig(null, hz, 0) }
                        }
                    }
                    Box(Modifier.weight(1f)) {
                        M3Dropdown("GPU Max", GPU_FREQ_LABELS, gpuMaxIdx) { idx ->
                            gpuMaxIdx = idx
                            val hz = GPU_FREQS[idx]
                            prefs.edit().putLong(EngineBridge.KEY_GPU_MAX, hz).apply()
                            runAction("GPU max: ${GPU_FREQ_LABELS[idx]}") { EngineBridge.setGpuConfig(null, 0, hz) }
                        }
                    }
                }
                M3Dropdown("eMMC I/O Scheduler", IO_SCHEDS, ioIdx) { idx ->
                    ioIdx = idx
                    val sched = IO_SCHEDS[idx]
                    prefs.edit().putString(EngineBridge.KEY_IO_SCHED, sched).apply()
                    runAction("I/O: $sched") { EngineBridge.setIoScheduler(sched) }
                }
                M3Dropdown("Memory / VM Profile", VM_LABELS, vmIdx) { idx ->
                    vmIdx = idx
                    prefs.edit().putInt(EngineBridge.KEY_VM_PRESET, idx).apply()
                    runAction("VM: ${VM_LABELS[idx]}") { EngineBridge.applyVmPreset(idx) }
                }
                FilledTonalButton(
                    onClick = {
                        runAction("RAM trimmed & recents cleared") {
                            EngineBridge.oneShotRamPrep(null)
                            true
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("One-Shot RAM Trim & Compact")
                }
            }

            // Per-Game Auto Booster Card
            SectionCard(title = "Per-Game Auto Booster", icon = Icons.Rounded.SportsEsports) {
                Text(
                    if (selectedGames.isEmpty()) "No games selected yet"
                    else "${selectedGames.size} game(s) configured for Perf 2.2 GHz",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(
                        onClick = { showPicker = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Apps, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Select Games")
                    }
                    Button(
                        onClick = {
                            if (selectedGames.isEmpty()) {
                                scope.launch { snackbar.showSnackbar("Select at least one game first") }
                            } else {
                                showLauncher = true
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.RocketLaunch, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Boost & Launch")
                    }
                }
                SwitchRow(
                    label = "Auto-Switch on Game Launch",
                    checked = autoGame,
                    onCheckedChange = { on ->
                        autoGame = on
                        prefs.edit().putBoolean(EngineBridge.KEY_AUTO_GAME, on).apply()
                        val svc = Intent(context, GameWatcherService::class.java)
                        if (on) context.startForegroundService(svc) else context.stopService(svc)
                        scope.launch { snackbar.showSnackbar(if (on) "Game watcher active" else "Game watcher stopped") }
                    }
                )
                SwitchRow(
                    label = "Apply Profile on Boot",
                    checked = applyBoot,
                    onCheckedChange = { on ->
                        applyBoot = on
                        prefs.edit().putBoolean(EngineBridge.KEY_APPLY_BOOT, on).apply()
                    }
                )
            }
            Spacer(Modifier.height(12.dp))
        }
    }

    if (showPicker) {
        val apps = remember { loadLaunchableUserApps(context) }
        val tempSelected = remember { mutableStateListOf<String>().apply { addAll(selectedGames) } }
        AlertDialog(
            onDismissRequest = { showPicker = false },
            title = { Text("Select Games") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(apps, key = { it.pkg }) { app ->
                        val checked = app.pkg in tempSelected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (checked) tempSelected.remove(app.pkg) else tempSelected.add(app.pkg)
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    if (it) tempSelected.add(app.pkg) else tempSelected.remove(app.pkg)
                                }
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(app.label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val newSet = tempSelected.toSet()
                    EngineBridge.setSelectedGames(context, newSet)
                    selectedGames = newSet
                    showPicker = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) { Text("Cancel") }
            }
        )
    }

    if (showLauncher) {
        val pm = context.packageManager
        val list = remember(selectedGames) {
            selectedGames.map { pkg ->
                val lbl = try {
                    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                } catch (_: Exception) {
                    pkg
                }
                AppEntry(lbl, pkg)
            }.sortedBy { it.label.lowercase() }
        }
        AlertDialog(
            onDismissRequest = { showLauncher = false },
            title = { Text("Boost & Launch") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    items(list, key = { it.pkg }) { entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showLauncher = false
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            EngineBridge.setProfile(2)
                                            EngineBridge.setGpuConfig("msm-adreno-tz", 320000000L, 725000000L)
                                            EngineBridge.applyVmPreset(2)
                                            EngineBridge.oneShotRamPrep(entry.pkg)
                                        }
                                        val svc = Intent(context, GameWatcherService::class.java)
                                        svc.putExtra(GameWatcherService.EXTRA_BOOST_PKG, entry.pkg)
                                        context.startForegroundService(svc)
                                        val launch = pm.getLaunchIntentForPackage(entry.pkg)
                                        if (launch != null) context.startActivity(launch)
                                        else snackbar.showSnackbar("Cannot launch ${entry.label}")
                                    }
                                }
                                .padding(vertical = 12.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.SportsEsports, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Text(entry.label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLauncher = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun SectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable ColumnScope.() -> Unit
) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth().animateContentSize(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Icon(
                            icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(6.dp).size(18.dp)
                        )
                    }
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            content()
        }
    }
}

@Composable
private fun MetricTile(
    modifier: Modifier,
    icon: ImageVector,
    label: String,
    value: String,
    subValue: String? = null
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (subValue != null) {
                Text(
                    subValue,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            thumbContent = if (checked) {
                { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
            } else null
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun M3Dropdown(label: String, options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
        OutlinedTextField(
            value = options.getOrElse(selectedIndex) { "" },
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(14.dp)
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEachIndexed { idx, opt ->
                DropdownMenuItem(
                    text = { Text(opt) },
                    onClick = {
                        expanded = false
                        if (idx != selectedIndex) onSelect(idx)
                    }
                )
            }
        }
    }
}

private fun loadLaunchableUserApps(context: android.content.Context): List<AppEntry> {
    val pm = context.packageManager
    return pm.getInstalledApplications(0)
        .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 && it.packageName != context.packageName }
        .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
        .map { AppEntry(pm.getApplicationLabel(it).toString(), it.packageName) }
        .sortedBy { it.label.lowercase() }
}

package com.mrtt.client

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrtt.client.ui.MrttDialog
import com.mrtt.client.ui.mrttGlass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
internal fun ConnectionHome(
    settingsStore: SettingsStore,
    openProfiles: () -> Unit,
    onConnectRequested: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { AwgStore.ensureLoaded(context) }

    val engineMode by AwgStore.engineMode.collectAsStateWithLifecycle()
    val isAwgMode = engineMode == CrimsonEngineMode.AWG

    val awgProfiles by AwgStore.profiles.collectAsStateWithLifecycle()
    val awgActiveId by AwgStore.activeId.collectAsStateWithLifecycle()
    val awgProfile = awgProfiles.firstOrNull { it.id == awgActiveId } ?: awgProfiles.firstOrNull()
    val awgRunning by AwgManager.running.collectAsStateWithLifecycle()
    val awgStarting by AwgManager.isConnecting.collectAsStateWithLifecycle()
    val awgSince by AwgManager.connectedSinceMs.collectAsStateWithLifecycle()
    val awgRates by AwgManager.trafficRates.collectAsStateWithLifecycle()
    val awgTotal by AwgManager.totalBytes.collectAsStateWithLifecycle()
    val awgError by AwgManager.lastError.collectAsStateWithLifecycle()

    val peer by settingsStore.peer.collectAsStateWithLifecycle(initialValue = null)
    val hideAddress by settingsStore.hideProfileAddress.collectAsStateWithLifecycle(initialValue = true)
    val loadedProfileId by settingsStore.currentProfileId.collectAsStateWithLifecycle<String?>(initialValue = null)
    val profilesStore = remember(context) { ProfilesStore(context) }
    val profiles by profilesStore.profiles.collectAsStateWithLifecycle<List<ConnectionProfile>?>(initialValue = null)
    val mrttProfile = profiles?.firstOrNull { it.id == loadedProfileId }
    val mrttRunning by TunnelManager.running.collectAsStateWithLifecycle()
    val mrttStarting by TunnelManager.isConnecting.collectAsStateWithLifecycle()
    val mrttReconnecting by TunnelManager.isReconnecting.collectAsStateWithLifecycle()
    val mrttStats by TunnelManager.stats.collectAsStateWithLifecycle()
    val mrttSince by TunnelManager.connectedSinceMs.collectAsStateWithLifecycle()

    var showAwgSheet by remember { mutableStateOf(false) }

    val colors = MaterialTheme.colorScheme
    val running = if (isAwgMode) awgRunning else mrttRunning
    val busy = if (isAwgMode) awgStarting else (mrttStarting || mrttReconnecting)
    val otherRunning = if (isAwgMode) (mrttRunning || mrttStarting) else (awgRunning || awgStarting)
    val activeSince = if (isAwgMode) awgSince else mrttSince
    val action = if (running || busy) "РћС‚РєР»СЋС‡РёС‚СЊ" else "РџРѕРґРєР»СЋС‡РёС‚СЊ"

    fun importFromClipboard() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val raw = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
        if (raw.isBlank()) {
            Toast.makeText(context, "Р‘СѓС„РµСЂ РѕР±РјРµРЅР° РїСѓСЃС‚ вЂ” СЃРєРѕРїРёСЂСѓР№С‚Рµ РєР»СЋС‡ РёР· Р±РѕС‚Р°", Toast.LENGTH_SHORT).show()
            return
        }
        val parsedAwg = AwgParser.parse(raw)
        if (parsedAwg != null) {
            val saved = AwgStore.upsertAndSelect(context, parsedAwg)
            AwgStore.setEngineMode(context, CrimsonEngineMode.AWG)
            Toast.makeText(context, "вњ… РџСЂРѕС„РёР»СЊ В«${saved.name}В» РґРѕР±Р°РІР»РµРЅ", Toast.LENGTH_SHORT).show()
            return
        }
        val parsedMrtt = LegacyMrttLink.importProfile(raw)
        if (parsedMrtt != null) {
            scope.launch {
                profilesStore.saveProfile(parsedMrtt)
                profilesStore.applyProfile(context, parsedMrtt.id)
                AwgStore.setEngineMode(context, CrimsonEngineMode.MRTT)
                Toast.makeText(context, "вњ… РћР±С…РѕРґ В«${parsedMrtt.name}В» РґРѕР±Р°РІР»РµРЅ", Toast.LENGTH_SHORT).show()
            }
            return
        }
        Toast.makeText(context, "РЎРєРѕРїРёСЂСѓР№С‚Рµ РєР»СЋС‡ awg://, .conf РёР»Рё mrtt:// РёР· Р±РѕС‚Р°", Toast.LENGTH_LONG).show()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ModePillSwitcher(
            isAwgMode = isAwgMode,
            awgActive = awgRunning || awgStarting,
            mrttActive = mrttRunning || mrttStarting || mrttReconnecting,
            onSelect = { targetMode ->
                AwgStore.setEngineMode(context, targetMode)
            },
        )

        Spacer(Modifier.height(6.dp))

        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val orbSize = minOf(252.dp, maxWidth, (maxHeight - if (running) 136.dp else 64.dp).coerceAtLeast(92.dp))
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ConnectionOrb(running, busy, action, Modifier.size(orbSize)) {
                    if (isAwgMode) {
                        when {
                            awgRunning || awgStarting -> AwgManager.stop(context)
                            awgProfile == null -> {
                                Toast.makeText(context, "Р’СЃС‚Р°РІСЊС‚Рµ РєР»СЋС‡ Р¤РёРЅР»СЏРЅРґРёСЏ (awg://) РёР· Р±РѕС‚Р°", Toast.LENGTH_SHORT).show()
                            }
                            else -> MainActivity.currentActivity?.prepareVpnThen {
                                if (mrttRunning || mrttStarting) TunnelControl.stopMrttOnly(context)
                                AwgManager.start(context, awgProfile)
                            }
                        }
                    } else {
                        when {
                            mrttRunning || mrttStarting || mrttReconnecting -> TunnelControl.stop(context)
                            mrttProfile == null || peer.isNullOrBlank() ->
                                Toast.makeText(context, "Р’СЃС‚Р°РІСЊС‚Рµ РєР»СЋС‡ РѕР±С…РѕРґР° (mrtt://) РёР»Рё РІС‹Р±РµСЂРёС‚Рµ РїСЂРѕС„РёР»СЊ", Toast.LENGTH_SHORT).show()
                            else -> MainActivity.currentActivity?.prepareVpnThen {
                                if (awgRunning || awgStarting) AwgManager.stop(context)
                                onConnectRequested()
                                TunnelControl.startFromSavedSettings(context)
                            }
                        }
                    }
                }

                Text(
                    when {
                        isAwgMode && awgStarting -> "РџРѕРґРєР»СЋС‡РµРЅРёРµ AmneziaWGвЂ¦"
                        isAwgMode && awgRunning -> "Р—Р°С‰РёС‰РµРЅРѕ В· Р¤РёРЅР»СЏРЅРґРёСЏ"
                        !isAwgMode && busy && mrttStats.startsWith("VK:") -> mrttStats
                        !isAwgMode && mrttReconnecting -> "РџРµСЂРµРїРѕРґРєР»СЋС‡РµРЅРёРµвЂ¦"
                        !isAwgMode && mrttStarting -> "РџРѕРґРєР»СЋС‡РµРЅРёРµ РѕР±С…РѕРґР°вЂ¦"
                        !isAwgMode && mrttRunning -> "Р—Р°С‰РёС‰РµРЅРѕ В· Р¤РёРЅР»СЏРЅРґРёСЏ (Р‘РЎ)"
                        otherRunning -> if (isAwgMode) "РђРєС‚РёРІРµРЅ СЂРµР¶РёРј Р‘РЎ (РЅР°Р¶РјРёС‚Рµ РґР»СЏ РїРµСЂРµРєР»СЋС‡РµРЅРёСЏ)" else "РђРєС‚РёРІРµРЅ СЂРµР¶РёРј Wi-Fi (РЅР°Р¶РјРёС‚Рµ РґР»СЏ РїРµСЂРµРєР»СЋС‡РµРЅРёСЏ)"
                        else -> "РћС‚РєР»СЋС‡РµРЅРѕ"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (running || busy) colors.primary else colors.onSurfaceVariant,
                )

                ConnectionUptime(since = activeSince)

                if (isAwgMode) {
                    if (awgRunning) {
                        val (down, up) = awgRates
                        Text(
                            String.format(Locale.getDefault(), "в†“ %.2f   в†‘ %.2f РњР±РёС‚/СЃ", down * 0.000008, up * 0.000008),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        val totalMb = (awgTotal.first + awgTotal.second) / (1024.0 * 1024.0)
                        Text(
                            String.format(Locale.getDefault(), "РЎРµСЃСЃРёСЏ: %.1f РњР‘ В· AmneziaWG", totalMb),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                        )
                    } else if (awgError.isNotBlank()) {
                        Text(
                            awgError,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.error,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    if (mrttRunning) TrafficRates()
                    if (mrttRunning || busy) {
                        val workers by TunnelManager.activeWorkers.collectAsStateWithLifecycle()
                        Text("РђРєС‚РёРІРЅС‹С… РїРѕС‚РѕРєРѕРІ Р‘РЎ: $workers", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                    }
                }
            }
        }

        val cardShape = RoundedCornerShape(22.dp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val loadingProfile = !isAwgMode && (loadedProfileId == null || profiles == null)
            val titleText = if (isAwgMode) {
                awgProfile?.name ?: "РљР»СЋС‡ Р¤РёРЅР»СЏРЅРґРёСЏ РЅРµ РґРѕР±Р°РІР»РµРЅ"
            } else {
                mrttProfile?.name ?: if (loadingProfile) "" else "РљР»СЋС‡ РѕР±С…РѕРґР° (Р‘РЎ) РЅРµ РІС‹Р±СЂР°РЅ"
            }
            val subText = if (isAwgMode) {
                if (awgProfile != null) {
                    if (hideAddress) "AmneziaWG В· Р¤РёРЅР»СЏРЅРґРёСЏ" else awgProfile.endpoint
                } else {
                    "РќР°Р¶РјРёС‚Рµ рџ“‹ СЃРїСЂР°РІР°, С‡С‚РѕР±С‹ РІСЃС‚Р°РІРёС‚СЊ РєР»СЋС‡"
                }
            } else {
                if (hideAddress && mrttProfile != null && android.os.Build.VERSION.SDK_INT < 31) "вЂўвЂўвЂўвЂўвЂўвЂўвЂўвЂў"
                else mrttProfile?.peer ?: if (loadingProfile) "" else "РќР°Р¶РјРёС‚Рµ рџ“‹ РёР»Рё РІС‹Р±РµСЂРёС‚Рµ РїСЂРѕС„РёР»СЊ"
            }

            Surface(
                onClick = { if (isAwgMode) showAwgSheet = true else openProfiles() },
                modifier = Modifier.weight(1f).mrttGlass(cardShape),
                shape = cardShape,
                color = Color.Transparent,
                contentColor = colors.onSurface,
            ) {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 13.dp)) {
                    Text(
                        titleText,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val shouldBlur = !isAwgMode && hideAddress && mrttProfile != null
                    Text(
                        subText,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = if (shouldBlur) Modifier.blur(7.dp).clearAndSetSemantics {} else Modifier,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Surface(
                onClick = { importFromClipboard() },
                modifier = Modifier
                    .size(58.dp)
                    .mrttGlass(cardShape, selected = true),
                shape = cardShape,
                color = Color.Transparent,
                contentColor = colors.primary,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.ContentPaste,
                        contentDescription = "Р’СЃС‚Р°РІРёС‚СЊ РєР»СЋС‡ РёР· Р±СѓС„РµСЂР°",
                        tint = colors.primary,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }

    if (showAwgSheet) {
        AwgProfilesDialog(
            profiles = awgProfiles,
            activeId = awgActiveId,
            onSelect = { id ->
                AwgStore.selectProfile(context, id)
                showAwgSheet = false
            },
            onDelete = { id ->
                AwgStore.deleteProfile(context, id)
            },
            onPaste = {
                importFromClipboard()
                showAwgSheet = false
            },
            onClose = { showAwgSheet = false },
        )
    }
}

@Composable
private fun ModePillSwitcher(
    isAwgMode: Boolean,
    awgActive: Boolean,
    mrttActive: Boolean,
    onSelect: (String) -> Unit,
) {
    val outerShape = RoundedCornerShape(22.dp)
    val pillShape = RoundedCornerShape(18.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .mrttGlass(outerShape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ModePillItem(
            selected = isAwgMode,
            live = awgActive,
            title = "рџ‡«рџ‡® Р¤РёРЅР»СЏРЅРґРёСЏ",
            subtitle = "Wi-Fi В· AWG",
            icon = Icons.Filled.Wifi,
            shape = pillShape,
            modifier = Modifier.weight(1f),
            onClick = { onSelect(CrimsonEngineMode.AWG) },
        )
        ModePillItem(
            selected = !isAwgMode,
            live = mrttActive,
            title = "рџ‡«рџ‡® Р¤РёРЅР»СЏРЅРґРёСЏ В· Р‘РЎ",
            subtitle = "РњРѕР±РёР»СЊРЅС‹Р№ РѕР±С…РѕРґ",
            icon = Icons.Filled.Shield,
            shape = pillShape,
            modifier = Modifier.weight(1f),
            onClick = { onSelect(CrimsonEngineMode.MRTT) },
        )
    }
}

@Composable
private fun ModePillItem(
    selected: Boolean,
    live: Boolean,
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    shape: RoundedCornerShape,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val mod = if (selected) {
        modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(colors.primary.copy(alpha = 0.28f), colors.primary.copy(alpha = 0.12f))
                )
            )
            .border(1.dp, colors.primary.copy(alpha = 0.65f), shape)
            .clickable(onClick = onClick)
    } else {
        modifier
            .clip(shape)
            .clickable(onClick = onClick)
    }

    Row(
        modifier = mod.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) colors.primary else colors.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(7.dp))
        Column(modifier = Modifier.weight(1f, fill = false)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.5.sp),
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) colors.onSurface else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (live) {
                    Spacer(Modifier.width(5.dp))
                    Box(Modifier.size(6.dp).background(colors.primary, CircleShape))
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = if (selected) colors.primary.copy(alpha = 0.9f) else colors.onSurfaceVariant.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AwgProfilesDialog(
    profiles: List<AwgProfile>,
    activeId: String?,
    onSelect: (String) -> Unit,
    onDelete: (String) -> Unit,
    onPaste: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    MrttDialog(
        onDismissRequest = onClose,
        title = { Text("РџСЂРѕС„РёР»Рё AmneziaWG") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (profiles.isEmpty()) {
                    Text(
                        "РќРµС‚ РґРѕР±Р°РІР»РµРЅРЅС‹С… РєР»СЋС‡РµР№ AmneziaWG. РЎРєРѕРїРёСЂСѓР№С‚Рµ СЃСЃС‹Р»РєСѓ awg:// РёР»Рё .conf РёР· Р±РѕС‚Р° Рё РЅР°Р¶РјРёС‚Рµ В«Р’СЃС‚Р°РІРёС‚СЊ РёР· Р±СѓС„РµСЂР°В».",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                } else {
                    profiles.forEach { p ->
                        val selected = p.id == activeId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) colors.primary.copy(alpha = 0.16f) else colors.surfaceVariant.copy(alpha = 0.4f))
                                .clickable { onSelect(p.id) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = if (selected) "вњ“ ${p.name}" else p.name,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) colors.primary else colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = p.endpoint,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                            IconButton(onClick = { onDelete(p.id) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Filled.Delete, contentDescription = "РЈРґР°Р»РёС‚СЊ", tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onPaste) { Text("Р’СЃС‚Р°РІРёС‚СЊ РёР· Р±СѓС„РµСЂР°") }
        },
        dismissButton = {
            TextButton(onClick = onClose) { Text("Р—Р°РєСЂС‹С‚СЊ") }
        },
    )
}

@Composable
private fun ConnectionUptime(since: Long) {
    var seconds by remember(since) { mutableStateOf(0L) }
    LaunchedEffect(since) {
        if (since <= 0L) {
            seconds = 0L
            return@LaunchedEffect
        }
        while (since > 0) {
            seconds = ((System.currentTimeMillis() - since) / 1000).coerceAtLeast(0)
            delay(1000)
        }
    }
    Text(
        String.format(Locale.getDefault(), "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60),
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .75f),
    )
}

@Composable
internal fun BindingDialog(profileId: String, peer: String, initialProvider: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var provider by remember { mutableStateOf(initialProvider) }
    var input by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    val bindings = remember(context) { TurnBindings(context) }
    var linked by remember(bindings, profileId, peer) { mutableStateOf(false) }
    LaunchedEffect(bindings, profileId, peer) { linked = bindings.hasBinding(profileId, peer) }
    MrttDialog(
        onDismissRequest = onClose,
        title = { Text("РЎРµСЂРІРµСЂРЅР°СЏ РїСЂРёРІСЏР·РєР°") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(onClick = { provider = "vk" }) {
                    Text(if (provider == "vk") "вњ“ РЎРµСЂРІРµСЂРЅР°СЏ РїСЂРёРІСЏР·РєР° VK" else "РЎРµСЂРІРµСЂРЅР°СЏ РїСЂРёРІСЏР·РєР° VK")
                }
                TextButton(onClick = { provider = "max" }) {
                    Text(if (provider == "max") "вњ“ РЎРµСЂРІРµСЂРЅР°СЏ РїСЂРёРІСЏР·РєР° MAX" else "РЎРµСЂРІРµСЂРЅР°СЏ РїСЂРёРІСЏР·РєР° MAX")
                }
                Text("РРјРїРѕСЂС‚РёСЂСѓР№С‚Рµ JSON РѕС‚ РІР»Р°РґРµР»СЊС†Р° СЃРµСЂРІРµСЂР° РґР»СЏ РІС‹Р±СЂР°РЅРЅРѕРіРѕ РїСЂРѕС„РёР»СЏ ($peer). Р Р°РЅРµРµ РёРјРїРѕСЂС‚РёСЂРѕРІР°РЅРЅС‹Рµ РїРѕ Р°РґСЂРµСЃСѓ РїСЂРёРІСЏР·РєРё РЅСѓР¶РЅРѕ РёРјРїРѕСЂС‚РёСЂРѕРІР°С‚СЊ Р·Р°РЅРѕРІРѕ.")
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.take(4096) },
                    label = { Text("РљРѕРЅС„РёРіСѓСЂР°С†РёСЏ РїСЂРёРІСЏР·РєРё") },
                    visualTransformation = PasswordVisualTransformation(),
                    shape = MaterialTheme.shapes.small,
                    maxLines = 4,
                )
                if (message.isNotEmpty()) Text(message)
                if (linked) {
                    TextButton(onClick = {
                        scope.launch {
                            message = withContext(Dispatchers.IO) {
                                runCatching { bindings.remove(profileId, peer) }
                                    .fold({ "РџСЂРёРІСЏР·РєР° СѓРґР°Р»РµРЅР° РґР»СЏ $peer" }, { "РќРµ СѓРґР°Р»РѕСЃСЊ СѓРґР°Р»РёС‚СЊ РїСЂРёРІСЏР·РєСѓ" })
                            }
                            linked = bindings.hasBinding(profileId, peer)
                        }
                    }) { Text("РЈРґР°Р»РёС‚СЊ РїСЂРёРІСЏР·РєСѓ: $peer") }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = input.isNotBlank() && !saving,
                onClick = {
                    saving = true
                    val configText = input
                    val selectedProvider = provider
                    scope.launch {
                        message = withContext(Dispatchers.IO) {
                            runCatching { bindings.save(profileId, peer, configText, selectedProvider) }
                                .fold({ "${it.label} СЃРѕС…СЂР°РЅРµРЅР° РґР»СЏ ${it.peer}" }, { "РќРµ СѓРґР°Р»РѕСЃСЊ РёРјРїРѕСЂС‚РёСЂРѕРІР°С‚СЊ РєРѕРЅС„РёРіСѓСЂР°С†РёСЋ РІС‹Р±СЂР°РЅРЅРѕРіРѕ СЂРµР¶РёРјР°" })
                        }
                        linked = bindings.hasBinding(profileId, peer)
                        input = ""
                        saving = false
                    }
                },
            ) { Text("РЎРѕС…СЂР°РЅРёС‚СЊ") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Р—Р°РєСЂС‹С‚СЊ") } },
    )
}

@Composable
private fun TrafficRates() {
    val samples by TunnelManager.trafficRates.collectAsStateWithLifecycle()
    val (download, upload) = samples.lastOrNull() ?: (0L to 0L)
    Text(
        String.format(Locale.getDefault(), "в†“ %.2f   в†‘ %.2f РњР±РёС‚/СЃ", download * 0.000008, upload * 0.000008),
        style = MaterialTheme.typography.bodyMedium,
    )
}

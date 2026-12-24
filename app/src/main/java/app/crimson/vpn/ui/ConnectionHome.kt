package app.crimson.vpn

import android.content.ClipboardManager
import android.content.Context
import android.view.HapticFeedbackConstants
import android.widget.Toast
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.crimson.vpn.ui.MrttDialog
import app.crimson.vpn.ui.mrttGlass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConnectionHome(
    settingsStore: SettingsStore,
    openLocations: () -> Unit,
    openDiagnostics: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    val profilesStore = remember(context) { ProfilesStore(context) }
    val awgProfiles by AwgStore.profiles.collectAsStateWithLifecycle()
    val mrttProfiles by profilesStore.profiles.collectAsStateWithLifecycle(initialValue = emptyList())
    val locations by LocationStore.locations.collectAsStateWithLifecycle()
    val activeLocId by LocationStore.activeId.collectAsStateWithLifecycle()
    val activeLocation = locations.firstOrNull { it.id == activeLocId }
        ?: locations.firstOrNull()
        ?: CrimsonLocation(id = "default-fi", name = "Финляндия", countryCode = "FI")

    val awgRunning by AwgManager.running.collectAsStateWithLifecycle()
    val awgStarting by AwgManager.isConnecting.collectAsStateWithLifecycle()
    val awgSince by AwgManager.connectedSinceMs.collectAsStateWithLifecycle()
    val awgRates by AwgManager.trafficRates.collectAsStateWithLifecycle()
    val awgError by AwgManager.lastError.collectAsStateWithLifecycle()

    val mrttRunning by TunnelManager.running.collectAsStateWithLifecycle()
    val mrttStarting by TunnelManager.isConnecting.collectAsStateWithLifecycle()
    val mrttReconnecting by TunnelManager.isReconnecting.collectAsStateWithLifecycle()
    val mrttStats by TunnelManager.stats.collectAsStateWithLifecycle()
    val mrttSince by TunnelManager.connectedSinceMs.collectAsStateWithLifecycle()
    val mrttRates by TunnelManager.trafficRates.collectAsStateWithLifecycle()

    val livePingMs by CrimsonController.livePingMs.collectAsStateWithLifecycle()
    val speedHistory by CrimsonController.speedHistory.collectAsStateWithLifecycle()
    val autoHint by CrimsonController.autoStatusHint.collectAsStateWithLifecycle()
    val diagReport by CrimsonController.fullDiag.collectAsStateWithLifecycle()
    val diagBusy by CrimsonController.diagBusy.collectAsStateWithLifecycle()
    val trafficSummary by TrafficStatsStore.summary.collectAsStateWithLifecycle()
    val updateState by CrimsonUpdater.state.collectAsStateWithLifecycle()

    val compactHome by CrimsonPrefs.compactHome.collectAsStateWithLifecycle()
    val reducedMotion by CrimsonPrefs.reducedMotion.collectAsStateWithLifecycle()
    val haptics by CrimsonPrefs.hapticsEnabled.collectAsStateWithLifecycle()
    val hideIp by CrimsonPrefs.hideIpOnHome.collectAsStateWithLifecycle()

    var showLocationSheet by remember { mutableStateOf(false) }

    // Синхронизация локаций при изменении ключей (миграция с v2.40 без потери данных)
    LaunchedEffect(awgProfiles, mrttProfiles) {
        LocationStore.syncFromProfiles(context, awgProfiles, mrttProfiles)
    }

    val running = awgRunning || mrttRunning
    val busy = awgStarting || mrttStarting || mrttReconnecting
    val activeSince = if (awgRunning) awgSince else if (mrttRunning) mrttSince else 0L
    val activeEngineLabel = when {
        awgRunning -> "AWG"
        mrttRunning -> "БС"
        else -> activeLocation.preferredMode.label
    }

    val (downBps, upBps) = when {
        awgRunning -> awgRates
        mrttRunning -> mrttRates.lastOrNull() ?: (0L to 0L)
        else -> 0L to 0L
    }

    // Записываем точки для графика скорости и честный TCP-пинг ТОЛЬКО пока экран открыт
    LaunchedEffect(lifecycle, running) {
        if (!running) {
            CrimsonController.clearSpeedHistory()
            return@LaunchedEffect
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var tick = 0
            while (true) {
                val curDown = if (AwgManager.running.value) AwgManager.trafficRates.value.first
                else (TunnelManager.trafficRates.value.lastOrNull()?.first ?: 0L)
                CrimsonController.recordSpeedSample((curDown * 0.000008).toFloat())
                if (tick % 3 == 0) {
                    CrimsonController.measureRealPing()
                }
                tick++
                delay(2000L)
            }
        }
    }

    // Автопроверка обновлений (не чаще 1 раза в 6 часов)
    LaunchedEffect(running) {
        delay(2200)
        CrimsonUpdater.checkForUpdate(silent = true)
    }

    fun pasteKeyFromClipboard() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val raw = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
        if (raw.isBlank()) {
            Toast.makeText(context, "Буфер пуст — скопируйте ключ из бота", Toast.LENGTH_SHORT).show()
            return
        }
        val bundle = CrimsonLinkParser.parse(raw)
        if (bundle != null) {
            scope.launch {
                val savedAwg = bundle.awg?.let { AwgStore.upsertAndSelect(context, it) }
                val savedMrtt = bundle.mrtt?.let {
                    profilesStore.saveProfile(it)
                    profilesStore.applyProfile(context, it.id)
                    it
                }
                val loc = CrimsonLocation(
                    name = bundle.name,
                    countryCode = bundle.countryCode,
                    host = savedAwg?.endpoint?.substringBefore(':') ?: savedMrtt?.peer?.substringBefore(':') ?: "",
                    awgProfileId = savedAwg?.id,
                    mrttProfileId = savedMrtt?.id,
                    preferredMode = PreferredMode.AUTO,
                )
                LocationStore.upsertLocation(context, loc)
                Toast.makeText(context, "Локация «${bundle.name}» добавлена (Wi-Fi + БС)", Toast.LENGTH_SHORT).show()
            }
            return
        }
        val parsedAwg = AwgParser.parse(raw)
        if (parsedAwg != null) {
            val saved = AwgStore.upsertAndSelect(context, parsedAwg)
            Toast.makeText(context, "Ключ «${saved.name}» добавлен (Wi-Fi)", Toast.LENGTH_SHORT).show()
            return
        }
        val parsedMrtt = LegacyMrttLink.importProfile(raw)
        if (parsedMrtt != null) {
            scope.launch {
                profilesStore.saveProfile(parsedMrtt)
                profilesStore.applyProfile(context, parsedMrtt.id)
                Toast.makeText(context, "Ключ «${parsedMrtt.name}» добавлен (БС)", Toast.LENGTH_SHORT).show()
            }
            return
        }
        Toast.makeText(context, "Скопируйте ключ crimson://, awg:// или mrtt:// из бота", Toast.LENGTH_LONG).show()
    }

    fun onOrbTap() {
        if (haptics) view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        if (running || busy) {
            CrimsonController.disconnectAll(context)
            return
        }
        val hasAnyKey = activeLocation.awgProfileId != null || activeLocation.mrttProfileId != null ||
            awgProfiles.isNotEmpty() || mrttProfiles.isNotEmpty()
        if (!hasAnyKey) {
            Toast.makeText(context, "Сначала добавьте ключ кнопкой «Вставить ключ»", Toast.LENGTH_SHORT).show()
            return
        }
        MainActivity.currentActivity?.prepareVpnThen {
            CrimsonController.connectLocation(context, activeLocation, profilesStore)
        }
    }

    fun onOrbLongPress() {
        if (!running && !busy) return
        if (haptics) view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        Toast.makeText(context, "Быстрый реконнект…", Toast.LENGTH_SHORT).show()
        CrimsonController.quickReconnect(context, profilesStore)
    }

    val colors = MaterialTheme.colorScheme

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp)
            .padding(bottom = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            UpdateBannerIfNeeded(
                state = updateState,
                onDownload = { info -> scope.launch { CrimsonUpdater.downloadAndInstall(context, info) } },
                onInstall = { file -> CrimsonUpdater.launchInstaller(context, file) },
            )

            Spacer(Modifier.height(4.dp))

            // ═══ Таймер ═══
            ConnectionUptime(since = activeSince, active = running)

            Spacer(Modifier.height(6.dp))

            // ═══ Статус ═══
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val dotColor = when {
                    running -> colors.secondary
                    busy -> Color(0xFFFFB74D)
                    else -> Color(0xFF5F5D66)
                }
                Box(Modifier.size(8.dp).background(dotColor, CircleShape))
                Text(
                    text = when {
                        autoHint.isNotBlank() -> autoHint
                        awgStarting -> "Подключение · ${activeLocation.name}…"
                        mrttReconnecting -> "Переподключение БС…"
                        mrttStarting && mrttStats.isNotBlank() -> mrttStats
                        mrttStarting -> "Подключение БС…"
                        running -> "Защищено · ${activeLocation.name} · $activeEngineLabel"
                        else -> "Отключено"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (running || busy) colors.onBackground else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Компактная строка шагов подключения БС (видна ТОЛЬКО во время подключения БС)
            if (mrttStarting || mrttReconnecting) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "DNS → VK → WRAP → TURN",
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                    color = colors.secondary.copy(alpha = 0.85f),
                )
            }

            Spacer(Modifier.height(14.dp))

            // ═══ Кнопка-ядро CRIMSON (долгое нажатие = быстрый реконнект) ═══
            ConnectionOrb(
                connected = running,
                busy = busy,
                label = if (running || busy) "Отключить" else "Подключить",
                reducedMotion = reducedMotion,
                modifier = Modifier.size(196.dp),
                onLongClick = ::onOrbLongPress,
                onClick = ::onOrbTap,
            )

            Spacer(Modifier.height(10.dp))

            // ═══ 3 мгновенно считываемые метрики: ↓ Скорость | ↑ Скорость | ⏱ Пинг ═══
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MetricTile(
                    icon = Icons.Filled.ArrowDownward,
                    value = formatRate(downBps),
                    label = "Загрузка",
                    accent = if (running) colors.secondary else colors.onSurfaceVariant,
                )
                MetricTile(
                    icon = Icons.Filled.ArrowUpward,
                    value = formatRate(upBps),
                    label = "Отдача",
                    accent = if (running) colors.tertiary else colors.onSurfaceVariant,
                )
                MetricTile(
                    icon = Icons.Filled.Timer,
                    value = if (livePingMs > 0) "$livePingMs мс" else "—",
                    label = "Пинг",
                    accent = when {
                        livePingMs in 1..60 -> Color(0xFF66BB6A)
                        livePingMs in 61..140 -> Color(0xFFFFB74D)
                        livePingMs > 140 -> colors.error
                        else -> colors.onSurfaceVariant
                    },
                )
            }

            // Тонкий график за 60с (только когда подключено и выключен компактный режим)
            if (running && !compactHome && speedHistory.size >= 2) {
                Spacer(Modifier.height(10.dp))
                SpeedSparkline(
                    samples = speedHistory,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(26.dp)
                        .padding(horizontal = 6.dp),
                )
            }

            // Компактная информационная строка: IP · Страна · Сегодня трафик
            Spacer(Modifier.height(10.dp))
            val ipPart = when {
                hideIp -> "IP скрыт"
                diagReport?.ip?.isNotBlank() == true -> "${diagReport!!.ip} · ${diagReport!!.country}"
                running -> "Канал активен · AdGuard"
                else -> "Нажмите для подключения"
            }
            val todayPart = if (trafficSummary.todayBytes > 0L) " · Сегодня ${formatBytesShort(trafficSummary.todayBytes)}" else ""
            Text(
                text = "$ipPart$todayPart",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            if (!running && awgError.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = awgError,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(16.dp))
        }

        // ═══ Единая плашка локации + режима (масштабируется под любое число стран!) ═══
        val locShape = RoundedCornerShape(20.dp)
        val hasAwg = activeLocation.awgProfileId != null
        val hasTurn = activeLocation.mrttProfileId != null
        val endpointsSubtitle = when {
            hasAwg && hasTurn -> "Wi-Fi (AWG) + Обход БС"
            hasAwg -> "Только Wi-Fi (AWG)"
            hasTurn -> "Только Обход БС"
            else -> "Нет ключей — нажмите «Вставить ключ»"
        }

        Surface(
            onClick = { showLocationSheet = true },
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp)
                .mrttGlass(locShape, selected = running),
            shape = locShape,
            color = Color.Transparent,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CountryFlagBadge(activeLocation.countryCode, size = 30.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = activeLocation.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = endpointsSubtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.primary.copy(alpha = 0.20f))
                        .border(0.75.dp, colors.primary.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = activeLocation.preferredMode.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.secondary,
                    )
                    Icon(
                        Icons.Filled.ExpandMore,
                        contentDescription = null,
                        tint = colors.secondary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // ═══ Нижние 2 понятные кнопки: Вставить ключ + Проверить ═══
        val btnShape = RoundedCornerShape(16.dp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                onClick = ::pasteKeyFromClipboard,
                modifier = Modifier
                    .weight(1.15f)
                    .height(50.dp)
                    .mrttGlass(btnShape, selected = true),
                shape = btnShape,
                color = Color.Transparent,
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(Icons.Filled.ContentPaste, contentDescription = null, tint = colors.secondary, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(7.dp))
                    Text("Вставить ключ", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }

            Surface(
                onClick = {
                    if (!diagBusy) {
                        scope.launch {
                            CrimsonController.runFullDiagnostics()
                            openDiagnostics()
                        }
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .mrttGlass(btnShape),
                shape = btnShape,
                color = Color.Transparent,
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    if (diagBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = colors.primary)
                    } else {
                        Icon(Icons.Filled.Speed, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(17.dp))
                    }
                    Spacer(Modifier.width(7.dp))
                    Text(if (diagBusy) "Тест…" else "Проверить", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
    }

    // Нижняя панель выбора локации и режима (без вложенных скроллов, 100% стабильная!)
    if (showLocationSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showLocationSheet = false },
            sheetState = sheetState,
            containerColor = colors.surfaceContainer,
            contentColor = colors.onSurface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Режим для «${activeLocation.name}»", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PreferredMode.entries.forEach { mode ->
                        val sel = activeLocation.preferredMode == mode
                        val shape = RoundedCornerShape(14.dp)
                        Surface(
                            onClick = {
                                LocationStore.setLocationMode(context, activeLocation.id, mode)
                                if (running) {
                                    CrimsonController.quickReconnect(context, profilesStore)
                                }
                                showLocationSheet = false
                            },
                            modifier = Modifier.weight(1f).mrttGlass(shape, selected = sel),
                            shape = shape,
                            color = Color.Transparent,
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = mode.label,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                    color = if (sel) colors.secondary else colors.onSurface,
                                )
                                Text(
                                    text = when (mode) {
                                        PreferredMode.AUTO -> "Wi-Fi / БС"
                                        PreferredMode.AWG -> "AmneziaWG"
                                        PreferredMode.TURN -> "Обход БС"
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Локации (${locations.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        showLocationSheet = false
                        openLocations()
                    }) { Text("Управлять") }
                }

                locations.forEach { loc ->
                    val sel = loc.id == activeLocation.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (sel) colors.primary.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.04f))
                            .border(
                                width = if (sel) 1.dp else 0.5.dp,
                                color = if (sel) colors.primary.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.08f),
                                shape = RoundedCornerShape(14.dp),
                            )
                            .clickable {
                                LocationStore.selectLocation(context, loc.id)
                                showLocationSheet = false
                                if (running) CrimsonController.quickReconnect(context, profilesStore)
                            }
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CountryFlagBadge(loc.countryCode, size = 26.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(loc.name, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium)
                            val tags = listOfNotNull(
                                if (loc.awgProfileId != null) "AWG" else null,
                                if (loc.mrttProfileId != null) "БС" else null,
                            ).joinToString(" · ").ifBlank { "Нет ключей" }
                            Text(tags, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        }
                        Text(
                            text = loc.preferredMode.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (sel) colors.secondary else colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    value: String,
    label: String,
    accent: Color,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(3.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

internal fun formatRate(bytesPerSec: Long): String {
    if (bytesPerSec <= 0L) return "0.0 Мб/с"
    val mbps = bytesPerSec * 0.000008
    return if (mbps < 1.0) {
        val kbps = bytesPerSec * 0.008
        String.format(Locale.getDefault(), "%.0f Кб/с", kbps)
    } else {
        String.format(Locale.getDefault(), "%.1f Мб/с", mbps)
    }
}

internal fun formatBytesShort(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format(Locale.getDefault(), "%.2f ГБ", mb / 1024.0)
    } else {
        String.format(Locale.getDefault(), "%.0f МБ", mb)
    }
}

@Composable
private fun UpdateBannerIfNeeded(
    state: UpdateUiState,
    onDownload: (CrimsonUpdateInfo) -> Unit,
    onInstall: (java.io.File) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    when (state) {
        is UpdateUiState.Available -> {
            Surface(
                onClick = { onDownload(state.info) },
                shape = RoundedCornerShape(16.dp),
                color = colors.primaryContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .border(1.dp, colors.primary.copy(alpha = 0.6f), RoundedCornerShape(16.dp)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = colors.secondary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Доступно обновление CRIMSON ${state.info.versionName}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        Text("Источник: ${state.info.source} · Нажмите для установки", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
        is UpdateUiState.Downloading -> {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.primaryContainer.copy(alpha = 0.7f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .border(1.dp, colors.primary.copy(alpha = 0.45f), RoundedCornerShape(16.dp)),
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text("Загрузка CRIMSON ${state.info.versionName}: ${(state.progress * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp)),
                        color = colors.primary,
                        trackColor = Color.White.copy(alpha = 0.1f),
                    )
                }
            }
        }
        is UpdateUiState.ReadyToInstall -> {
            Surface(
                onClick = { onInstall(state.apkFile) },
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF152919),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .border(1.dp, Color(0xFF4CAF50).copy(alpha = 0.6f), RoundedCornerShape(16.dp)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = Color(0xFF66BB6A), modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("CRIMSON ${state.info.versionName} готов — нажмите для установки", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
            }
        }
        else -> Unit
    }
}

@Composable
private fun ConnectionUptime(since: Long, active: Boolean) {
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
        text = String.format(Locale.getDefault(), "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60),
        style = MaterialTheme.typography.displaySmall.copy(
            fontSize = 36.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp,
        ),
        color = if (active) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.88f),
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
        title = { Text("Серверная привязка") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { provider = "vk" }) {
                    Text(if (provider == "vk") "✓ Серверная привязка VK" else "Серверная привязка VK")
                }
                TextButton(onClick = { provider = "max" }) {
                    Text(if (provider == "max") "✓ Серверная привязка MAX" else "Серверная привязка MAX")
                }
                Text("Импортируйте JSON от владельца сервера для выбранного профиля ($peer).")
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.take(4096) },
                    label = { Text("Конфигурация привязки") },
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
                                    .fold({ "Привязка удалена для $peer" }, { "Не удалось удалить привязку" })
                            }
                            linked = bindings.hasBinding(profileId, peer)
                        }
                    }) { Text("Удалить привязку: $peer") }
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
                                .fold({ "${it.label} сохранена для ${it.peer}" }, { "Не удалось импортировать конфигурацию" })
                        }
                        linked = bindings.hasBinding(profileId, peer)
                        input = ""
                        saving = false
                    }
                },
            ) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Закрыть") } },
    )
}

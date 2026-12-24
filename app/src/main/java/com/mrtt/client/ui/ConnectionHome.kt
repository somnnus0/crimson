package com.mrtt.client

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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
    LaunchedEffect(Unit) {
        AwgStore.ensureLoaded(context)
        if (AwgStore.autoNetworkSwitch.value && !AwgManager.running.value && !TunnelManager.running.value) {
            if (CrimsonDiagnostics.isOnCellular(context)) {
                AwgStore.setEngineMode(context, CrimsonEngineMode.MRTT)
            } else if (CrimsonDiagnostics.isOnWifi(context)) {
                AwgStore.setEngineMode(context, CrimsonEngineMode.AWG)
            }
        }
    }

    val engineMode by AwgStore.engineMode.collectAsStateWithLifecycle()
    val isAwgMode = engineMode == CrimsonEngineMode.AWG
    val ecoMode by AwgStore.ecoMode.collectAsStateWithLifecycle()
    val dnsPreset by AwgStore.dnsPreset.collectAsStateWithLifecycle()
    val customMtu by AwgStore.customMtu.collectAsStateWithLifecycle()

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
    val loadedProfileId by settingsStore.currentProfileId.collectAsStateWithLifecycle<String?>(initialValue = null)
    val profilesStore = remember(context) { ProfilesStore(context) }
    val mrttProfiles by profilesStore.profiles.collectAsStateWithLifecycle<List<ConnectionProfile>?>(initialValue = null)
    val mrttProfile = mrttProfiles?.firstOrNull { it.id == loadedProfileId }
    val mrttRunning by TunnelManager.running.collectAsStateWithLifecycle()
    val mrttStarting by TunnelManager.isConnecting.collectAsStateWithLifecycle()
    val mrttReconnecting by TunnelManager.isReconnecting.collectAsStateWithLifecycle()
    val mrttStats by TunnelManager.stats.collectAsStateWithLifecycle()
    val mrttSince by TunnelManager.connectedSinceMs.collectAsStateWithLifecycle()
    val mrttRates by TunnelManager.trafficRates.collectAsStateWithLifecycle()

    val diagResult by CrimsonDiagnostics.result.collectAsStateWithLifecycle()
    val diagChecking by CrimsonDiagnostics.checking.collectAsStateWithLifecycle()

    var cardExpanded by rememberSaveable { mutableStateOf(true) }
    var showServerPicker by remember { mutableStateOf(false) }

    val colors = MaterialTheme.colorScheme
    val running = if (isAwgMode) awgRunning else mrttRunning
    val busy = if (isAwgMode) awgStarting else (mrttStarting || mrttReconnecting)
    val otherRunning = if (isAwgMode) (mrttRunning || mrttStarting) else (awgRunning || awgStarting)
    val activeSince = if (isAwgMode) awgSince else mrttSince
    val actionLabel = if (running || busy) "Отключить" else "Подключить"

    fun importFromClipboard() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val raw = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
        if (raw.isBlank()) {
            Toast.makeText(context, "Буфер обмена пуст — скопируйте ключ из бота", Toast.LENGTH_SHORT).show()
            return
        }
        val parsedAwg = AwgParser.parse(raw)
        if (parsedAwg != null) {
            val saved = AwgStore.upsertAndSelect(context, parsedAwg)
            AwgStore.setEngineMode(context, CrimsonEngineMode.AWG)
            Toast.makeText(context, "Профиль «${saved.name}» добавлен", Toast.LENGTH_SHORT).show()
            return
        }
        val parsedMrtt = LegacyMrttLink.importProfile(raw)
        if (parsedMrtt != null) {
            scope.launch {
                profilesStore.saveProfile(parsedMrtt)
                profilesStore.applyProfile(context, parsedMrtt.id)
                AwgStore.setEngineMode(context, CrimsonEngineMode.MRTT)
                Toast.makeText(context, "Обход «${parsedMrtt.name}» добавлен", Toast.LENGTH_SHORT).show()
            }
            return
        }
        Toast.makeText(context, "Скопируйте ключ awg://, .conf или mrtt:// из бота", Toast.LENGTH_LONG).show()
    }

    fun toggleConnection() {
        if (isAwgMode) {
            when {
                awgRunning || awgStarting -> AwgManager.stop(context)
                awgProfile == null -> {
                    Toast.makeText(context, "Добавьте ключ Финляндия (awg://) кнопкой справа внизу", Toast.LENGTH_SHORT).show()
                }
                else -> MainActivity.currentActivity?.prepareVpnThen {
                    if (mrttRunning || mrttStarting) TunnelControl.stopMrttOnly(context)
                    AwgManager.start(context, awgProfile)
                }
            }
        } else {
            when {
                mrttRunning || mrttStarting || mrttReconnecting -> TunnelControl.stop(context)
                mrttProfile == null || peer.isNullOrBlank() -> {
                    Toast.makeText(context, "Добавьте ключ обхода (mrtt://) кнопкой справа внизу", Toast.LENGTH_SHORT).show()
                }
                else -> MainActivity.currentActivity?.prepareVpnThen {
                    if (awgRunning || awgStarting) AwgManager.stop(context)
                    onConnectRequested()
                    TunnelControl.startFromSavedSettings(context)
                }
            }
        }
    }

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
            Spacer(Modifier.height(6.dp))

            // ═══ Большой таймер сессии ═══
            ConnectionUptime(since = activeSince, active = running)

            Spacer(Modifier.height(6.dp))

            // ═══ Статус-пилюля ═══
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val dotColor = when {
                    running -> colors.primary
                    busy -> Color(0xFFFFB74D)
                    otherRunning -> colors.primary.copy(alpha = 0.65f)
                    else -> Color(0xFF6E6E78)
                }
                Box(
                    Modifier
                        .size(8.dp)
                        .background(dotColor, CircleShape)
                )
                Text(
                    text = when {
                        isAwgMode && awgStarting -> "Подключение AmneziaWG…"
                        isAwgMode && awgRunning -> "Защищено · Финляндия"
                        !isAwgMode && busy && mrttStats.startsWith("VK:") -> mrttStats
                        !isAwgMode && mrttReconnecting -> "Переподключение…"
                        !isAwgMode && mrttStarting -> "Подключение обхода БС…"
                        !isAwgMode && mrttRunning -> "Защищено · Обход БС"
                        otherRunning -> if (isAwgMode) "Работает Обход БС" else "Работает Wi-Fi (AWG)"
                        else -> "Отключено"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (running || busy) colors.onBackground else colors.onSurfaceVariant,
                )
                if (diagResult?.ok == true && diagResult!!.pingMs > 0) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colors.primary.copy(alpha = 0.16f),
                    ) {
                        Text(
                            text = "${diagResult!!.pingMs} мс",
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.secondary,
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // ═══ Центральное ядро подключения CRIMSON ═══
            ConnectionOrb(
                connected = running,
                busy = busy,
                label = actionLabel,
                modifier = Modifier.size(198.dp),
                onClick = ::toggleConnection,
            )

            Spacer(Modifier.height(8.dp))

            // Подпись под кнопкой / живая скорость
            if (running) {
                val (downBps, upBps) = if (isAwgMode) awgRates else (mrttRates.lastOrNull() ?: (0L to 0L))
                Text(
                    text = String.format(
                        Locale.getDefault(),
                        "↓ %.2f   ↑ %.2f Мбит/с",
                        downBps * 0.000008,
                        upBps * 0.000008,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground,
                )
                val meta = if (isAwgMode) {
                    val mb = (awgTotal.first + awgTotal.second) / (1024.0 * 1024.0)
                    String.format(Locale.getDefault(), "Сессия: %.1f МБ · AmneziaWG", mb)
                } else {
                    val workers by TunnelManager.activeWorkers.collectAsStateWithLifecycle()
                    "Активных потоков БС: $workers"
                }
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            } else {
                Text(
                    text = if (busy) "Установка защищённого канала…" else "Нажмите для подключения",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
                if (isAwgMode && awgError.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = awgError,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            // ═══ Быстрые действия: Тест IP/пинга и Смена режима ═══
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val pillShape = RoundedCornerShape(16.dp)
                Surface(
                    onClick = {
                        if (!diagChecking) scope.launch { CrimsonDiagnostics.runCheck() }
                    },
                    modifier = Modifier.weight(1f).mrttGlass(pillShape),
                    shape = pillShape,
                    color = Color.Transparent,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        if (diagChecking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(15.dp),
                                strokeWidth = 2.dp,
                                color = colors.primary,
                            )
                        } else {
                            Icon(
                                Icons.Filled.Speed,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = if (diagChecking) "Проверка…" else "Тест IP и пинга",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                            maxLines = 1,
                        )
                    }
                }

                Surface(
                    onClick = {
                        val next = if (isAwgMode) CrimsonEngineMode.MRTT else CrimsonEngineMode.AWG
                        AwgStore.setEngineMode(context, next)
                    },
                    modifier = Modifier.weight(1f).mrttGlass(pillShape),
                    shape = pillShape,
                    color = Color.Transparent,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            Icons.Filled.SwapHoriz,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = if (isAwgMode) "В режим БС" else "В режим Wi-Fi",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                            maxLines = 1,
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // ═══ Инфо-карточка канала CRIMSON (сворачиваемая) ═══
            val infoShape = RoundedCornerShape(22.dp)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .mrttGlass(infoShape),
                shape = infoShape,
                color = Color.Transparent,
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { cardExpanded = !cardExpanded },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Канал CRIMSON · Безлимит ∞",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface,
                            )
                            Text(
                                text = if (isAwgMode) "Режим: Wi-Fi / Дом (AmneziaWG)" else "Режим: Мобильный обход БС (MRTT)",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(colors.primary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (cardExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = null,
                                tint = colors.secondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    AnimatedVisibility(visible = cardExpanded) {
                        Column(
                            modifier = Modifier.padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CapabilityRow(
                                icon = Icons.Filled.Shield,
                                text = "AdGuard 480k — блокировка рекламы на DNS",
                                accent = Color(0xFFFF4D5A),
                            )
                            CapabilityRow(
                                icon = Icons.Filled.Public,
                                text = "Чистый финский IP · YouTube, Gemini, игры",
                                accent = Color(0xFFFFB74D),
                            )
                            CapabilityRow(
                                icon = Icons.Filled.Bolt,
                                text = if (ecoMode) "Эко-движок включён — мин. нагрев и батарея"
                                else "Максимальная производительность",
                                accent = Color(0xFF4CAF50),
                            )

                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 2.dp),
                                color = Color.White.copy(alpha = 0.08f),
                            )

                            val check = diagResult
                            if (check != null && check.ok) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        tint = Color(0xFF4CAF50),
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Spacer(Modifier.width(7.dp))
                                    Text(
                                        text = "IP: ${check.ip} (${check.country}) · ${check.pingMs} мс · AdGuard ${if (check.adguardActive) "ОК" else "—"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            } else {
                                val dnsLabel = when (dnsPreset) {
                                    CrimsonDnsPreset.ADGUARD_VPS -> "AdGuard VPS"
                                    CrimsonDnsPreset.CLOUDFLARE -> "Cloudflare 1.1.1.1"
                                    CrimsonDnsPreset.QUAD9 -> "Quad9 9.9.9.9"
                                    else -> "Свой DNS"
                                }
                                Text(
                                    text = "DNS: $dnsLabel  ·  MTU: $customMtu  ·  Обход БС готов",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }

        // ═══ Нижний плавающий док выбора сервера + быстрая вставка ключа ═══
        val dockShape = RoundedCornerShape(22.dp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val serverTitle = if (isAwgMode) {
                awgProfile?.name ?: "Финляндия (нет ключа)"
            } else {
                mrttProfile?.name ?: "Финляндия · БС (нет ключа)"
            }
            val protocolTag = if (isAwgMode) "AWG" else "БС"

            Surface(
                onClick = { showServerPicker = true },
                modifier = Modifier
                    .weight(1f)
                    .height(60.dp)
                    .mrttGlass(dockShape),
                shape = dockShape,
                color = Color.Transparent,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FinlandFlagBadge(size = 28.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = serverTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (isAwgMode) "Wi-Fi · Быстрый канал" else "Мобильная сеть · Обход БС",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.primary.copy(alpha = 0.18f))
                            .border(0.75.dp, colors.primary.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = protocolTag,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            fontWeight = FontWeight.Bold,
                            color = colors.secondary,
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // Правая кнопка: быстрая вставка ключа из буфера
            Surface(
                onClick = ::importFromClipboard,
                modifier = Modifier
                    .size(60.dp)
                    .mrttGlass(dockShape, selected = true),
                shape = dockShape,
                color = Color.Transparent,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.ContentPaste,
                        contentDescription = "Вставить ключ из буфера",
                        tint = colors.secondary,
                        modifier = Modifier.size(23.dp),
                    )
                }
            }
        }
    }

    if (showServerPicker) {
        UnifiedServerPickerDialog(
            isAwgMode = isAwgMode,
            awgProfiles = awgProfiles,
            awgActiveId = awgActiveId,
            mrttProfiles = mrttProfiles.orEmpty(),
            mrttActiveId = loadedProfileId,
            onPickAwg = { id ->
                AwgStore.selectProfile(context, id)
                AwgStore.setEngineMode(context, CrimsonEngineMode.AWG)
                showServerPicker = false
            },
            onDeleteAwg = { id ->
                AwgStore.deleteProfile(context, id)
            },
            onPickMrtt = { id ->
                scope.launch {
                    profilesStore.applyProfile(context, id)
                    AwgStore.setEngineMode(context, CrimsonEngineMode.MRTT)
                    showServerPicker = false
                }
            },
            onPasteKey = {
                importFromClipboard()
                showServerPicker = false
            },
            onOpenAllProfiles = {
                showServerPicker = false
                openProfiles()
            },
            onClose = { showServerPicker = false },
        )
    }
}

@Composable
private fun CapabilityRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    accent: Color,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(9.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.90f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun UnifiedServerPickerDialog(
    isAwgMode: Boolean,
    awgProfiles: List<AwgProfile>,
    awgActiveId: String?,
    mrttProfiles: List<ConnectionProfile>,
    mrttActiveId: String?,
    onPickAwg: (String) -> Unit,
    onDeleteAwg: (String) -> Unit,
    onPickMrtt: (String) -> Unit,
    onPasteKey: () -> Unit,
    onOpenAllProfiles: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    MrttDialog(
        onDismissRequest = onClose,
        title = { Text("Выбор сервера и режима") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Wi-Fi / Дом (AmneziaWG)",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.secondary,
                    fontWeight = FontWeight.Bold,
                )
                if (awgProfiles.isEmpty()) {
                    Text(
                        text = "Нет ключей awg:// — нажмите «Вставить из буфера» ниже.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                } else {
                    awgProfiles.forEach { p ->
                        val selected = isAwgMode && p.id == awgActiveId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (selected) colors.primary.copy(alpha = 0.18f)
                                    else Color.White.copy(alpha = 0.04f)
                                )
                                .border(
                                    width = if (selected) 1.dp else 0.5.dp,
                                    color = if (selected) colors.primary.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.08f),
                                    shape = RoundedCornerShape(14.dp),
                                )
                                .clickable { onPickAwg(p.id) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Filled.Wifi,
                                contentDescription = null,
                                tint = if (selected) colors.secondary else colors.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = p.name,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) colors.onSurface else colors.onSurface.copy(alpha = 0.85f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "AmneziaWG · ${p.endpoint}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                            IconButton(onClick = { onDeleteAwg(p.id) }, modifier = Modifier.size(30.dp)) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = "Удалить",
                                    tint = colors.onSurfaceVariant,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Мобильный обход БС (MRTT)",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.secondary,
                    fontWeight = FontWeight.Bold,
                )
                if (mrttProfiles.isEmpty()) {
                    Text(
                        text = "Нет ключей mrtt:// — скопируйте из бота и нажмите «Вставить из буфера».",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                } else {
                    mrttProfiles.forEach { p ->
                        val selected = !isAwgMode && p.id == mrttActiveId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (selected) colors.primary.copy(alpha = 0.18f)
                                    else Color.White.copy(alpha = 0.04f)
                                )
                                .border(
                                    width = if (selected) 1.dp else 0.5.dp,
                                    color = if (selected) colors.primary.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.08f),
                                    shape = RoundedCornerShape(14.dp),
                                )
                                .clickable { onPickMrtt(p.id) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Filled.Shield,
                                contentDescription = null,
                                tint = if (selected) colors.secondary else colors.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = p.name,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) colors.onSurface else colors.onSurface.copy(alpha = 0.85f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "Обход БС · ${p.peer}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = onOpenAllProfiles) { Text("Все профили") }
                TextButton(onClick = onPasteKey) { Text("Вставить") }
            }
        },
        dismissButton = {
            TextButton(onClick = onClose) { Text("Закрыть") }
        },
    )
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
        color = if (active) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.90f),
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

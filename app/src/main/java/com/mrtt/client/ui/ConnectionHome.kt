package com.mrtt.client

import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
    val loadedProfileId by settingsStore.currentProfileId.collectAsStateWithLifecycle<String?>(initialValue = null)
    val profilesStore = remember(context) { ProfilesStore(context) }
    val mrttProfiles by profilesStore.profiles.collectAsStateWithLifecycle<List<ConnectionProfile>?>(initialValue = null)
    val mrttProfile = mrttProfiles?.firstOrNull { it.id == loadedProfileId } ?: mrttProfiles?.firstOrNull()
    val mrttRunning by TunnelManager.running.collectAsStateWithLifecycle()
    val mrttStarting by TunnelManager.isConnecting.collectAsStateWithLifecycle()
    val mrttReconnecting by TunnelManager.isReconnecting.collectAsStateWithLifecycle()
    val mrttStats by TunnelManager.stats.collectAsStateWithLifecycle()
    val mrttSince by TunnelManager.connectedSinceMs.collectAsStateWithLifecycle()
    val mrttRates by TunnelManager.trafficRates.collectAsStateWithLifecycle()

    val diagResult by CrimsonDiagnostics.result.collectAsStateWithLifecycle()
    val diagChecking by CrimsonDiagnostics.checking.collectAsStateWithLifecycle()
    val updateState by CrimsonUpdater.state.collectAsStateWithLifecycle()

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

    // Тихая автопроверка обновлений при активном VPN
    val anyRunning = awgRunning || mrttRunning
    LaunchedEffect(anyRunning) {
        if (anyRunning) {
            delay(2500)
            CrimsonUpdater.checkForUpdate(silent = true)
        }
    }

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
            Toast.makeText(context, "Ключ «${saved.name}» добавлен (Wi-Fi)", Toast.LENGTH_SHORT).show()
            return
        }
        val parsedMrtt = LegacyMrttLink.importProfile(raw)
        if (parsedMrtt != null) {
            scope.launch {
                profilesStore.saveProfile(parsedMrtt)
                profilesStore.applyProfile(context, parsedMrtt.id)
                AwgStore.setEngineMode(context, CrimsonEngineMode.MRTT)
                Toast.makeText(context, "Ключ «${parsedMrtt.name}» добавлен (Обход БС)", Toast.LENGTH_SHORT).show()
            }
            return
        }
        Toast.makeText(context, "Скопируйте ключ из бота @fi_panel_42_bot", Toast.LENGTH_LONG).show()
    }

    fun toggleConnection() {
        runCatching {
            if (isAwgMode) {
                when {
                    awgRunning || awgStarting -> AwgManager.stop(context)
                    awgProfile == null -> {
                        Toast.makeText(context, "Сначала добавьте ключ «Финляндия» кнопкой «Вставить ключ»", Toast.LENGTH_SHORT).show()
                    }
                    else -> MainActivity.currentActivity?.prepareVpnThen {
                        if (mrttRunning || mrttStarting) TunnelControl.stopMrttOnly(context)
                        AwgManager.start(context, awgProfile)
                    }
                }
            } else {
                when {
                    mrttRunning || mrttStarting || mrttReconnecting -> TunnelControl.stop(context)
                    mrttProfile == null -> {
                        Toast.makeText(context, "Сначала добавьте ключ «Обход БС» кнопкой «Вставить ключ»", Toast.LENGTH_SHORT).show()
                    }
                    else -> {
                        scope.launch {
                            if (peer.isNullOrBlank()) {
                                profilesStore.applyProfile(context, mrttProfile.id)
                            }
                            withContext(Dispatchers.Main) {
                                MainActivity.currentActivity?.prepareVpnThen {
                                    if (awgRunning || awgStarting) AwgManager.stop(context)
                                    onConnectRequested()
                                    TunnelControl.startFromSavedSettings(context)
                                }
                            }
                        }
                    }
                }
            }
        }.onFailure { e ->
            Toast.makeText(context, "Ошибка: ${e.message}", Toast.LENGTH_SHORT).show()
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
            // Баннер OTA-обновления (появляется только когда на VPS вышла новая версия!)
            UpdateBannerIfNeeded(
                state = updateState,
                onDownload = { info -> scope.launch { CrimsonUpdater.downloadAndInstall(context, info) } },
                onInstall = { file -> CrimsonUpdater.launchInstaller(context, file) },
            )

            Spacer(Modifier.height(8.dp))

            // ═══ Таймер ═══
            ConnectionUptime(since = activeSince, active = running)

            Spacer(Modifier.height(6.dp))

            // ═══ Понятный статус ═══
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
                Box(Modifier.size(8.dp).background(dotColor, CircleShape))
                Text(
                    text = when {
                        isAwgMode && awgStarting -> "Подключение к Финляндии…"
                        isAwgMode && awgRunning -> "Защищено · Финляндия"
                        !isAwgMode && busy && mrttStats.startsWith("VK:") -> mrttStats
                        !isAwgMode && mrttReconnecting -> "Переподключение БС…"
                        !isAwgMode && mrttStarting -> "Подключение Обхода БС…"
                        !isAwgMode && mrttRunning -> "Защищено · Обход БС"
                        otherRunning -> if (isAwgMode) "Сейчас активен Обход БС" else "Сейчас активна Финляндия"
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

            Spacer(Modifier.height(18.dp))

            // ═══ Центральная кнопка CRIMSON ═══
            ConnectionOrb(
                connected = running,
                busy = busy,
                label = actionLabel,
                modifier = Modifier.size(204.dp),
                onClick = ::toggleConnection,
            )

            Spacer(Modifier.height(10.dp))

            // Подсказка или живая скорость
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
                    String.format(Locale.getDefault(), "Сессия: %.1f МБ · Безлимит ∞ · AdGuard", mb)
                } else {
                    val workers by TunnelManager.activeWorkers.collectAsStateWithLifecycle()
                    "Потоков БС: $workers · Безлимит ∞ · AdGuard"
                }
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            } else {
                Text(
                    text = if (busy) "Устанавливаем защищённый канал…" else "Нажмите для подключения",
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

            Spacer(Modifier.height(22.dp))

            // ═══ Две кристально понятные карточки выбора режима (НИКАКИХ вылетающих окон!) ═══
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ModeSelectCard(
                    selected = isAwgMode,
                    live = awgRunning || awgStarting,
                    hasKey = awgProfile != null,
                    title = awgProfile?.name?.ifBlank { "Финляндия" } ?: "Финляндия",
                    subtitle = "Дом и Wi-Fi · максимальная скорость",
                    badgeText = if (awgProfile != null) "Готов" else "Нет ключа",
                    leading = { FinlandFlagBadge(size = 30.dp) },
                    onClick = { AwgStore.setEngineMode(context, CrimsonEngineMode.AWG) },
                )

                ModeSelectCard(
                    selected = !isAwgMode,
                    live = mrttRunning || mrttStarting || mrttReconnecting,
                    hasKey = mrttProfile != null,
                    title = mrttProfile?.name?.ifBlank { "Финляндия · БС" } ?: "Финляндия · БС",
                    subtitle = "Мобильная сеть · обход белых списков",
                    badgeText = if (mrttProfile != null) "Готов" else "Нет ключа",
                    leading = {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF280D12))
                                .border(1.dp, colors.primary.copy(alpha = 0.55f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Filled.Shield,
                                contentDescription = null,
                                tint = colors.secondary,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    },
                    onClick = { AwgStore.setEngineMode(context, CrimsonEngineMode.MRTT) },
                )
            }

            // Строка результата теста IP (показывается сразу после нажатия «Проверить IP»)
            val check = diagResult
            if (check != null) {
                Spacer(Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF141114),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.75.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = if (check.ok) Color(0xFF4CAF50) else colors.error,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (check.ok) {
                                "IP: ${check.ip} (${check.country}) · ${check.pingMs} мс · AdGuard ${if (check.adguardActive) "ОК" else "выкл"}"
                            } else {
                                "Ошибка проверки: ${check.error}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
        }

        // ═══ Нижняя панель из 2 понятных кнопок: Вставить ключ + Проверить IP ═══
        val btnShape = RoundedCornerShape(18.dp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                onClick = ::importFromClipboard,
                modifier = Modifier
                    .weight(1.15f)
                    .height(52.dp)
                    .mrttGlass(btnShape, selected = true),
                shape = btnShape,
                color = Color.Transparent,
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        Icons.Filled.ContentPaste,
                        contentDescription = null,
                        tint = colors.secondary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Вставить ключ",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                        maxLines = 1,
                    )
                }
            }

            Surface(
                onClick = { if (!diagChecking) scope.launch { CrimsonDiagnostics.runCheck() } },
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .mrttGlass(btnShape),
                shape = btnShape,
                color = Color.Transparent,
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    if (diagChecking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = colors.primary,
                        )
                    } else {
                        Icon(
                            Icons.Filled.Speed,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (diagChecking) "Тест…" else "Проверить IP",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurface,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun ModeSelectCard(
    selected: Boolean,
    live: Boolean,
    hasKey: Boolean,
    title: String,
    subtitle: String,
    badgeText: String,
    leading: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    val bg = if (selected) {
        Brush.horizontalGradient(
            listOf(colors.primary.copy(alpha = 0.22f), Color(0xFF171114))
        )
    } else {
        Brush.horizontalGradient(
            listOf(Color(0xFF141215), Color(0xFF100F12))
        )
    }
    val borderColor = if (selected) colors.primary.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.08f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .border(width = if (selected) 1.2.dp else 0.75.dp, color = borderColor, shape = shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (live) {
                    Spacer(Modifier.width(7.dp))
                    Box(Modifier.size(7.dp).background(colors.primary, CircleShape))
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (hasKey) Color(0xFF15291A) else Color.White.copy(alpha = 0.06f)
                )
                .padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Text(
                text = badgeText,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                fontWeight = FontWeight.SemiBold,
                color = if (hasKey) Color(0xFF66BB6A) else colors.onSurfaceVariant,
            )
        }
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
                color = Color(0xFF2B0B10),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .border(1.dp, colors.primary.copy(alpha = 0.6f), RoundedCornerShape(16.dp)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = colors.secondary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Доступно обновление CRIMSON ${state.info.versionName}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                        )
                        Text(
                            text = "Нажмите, чтобы скачать и установить",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        is UpdateUiState.Downloading -> {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF1D0C10),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .border(1.dp, colors.primary.copy(alpha = 0.45f), RoundedCornerShape(16.dp)),
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(
                        text = "Загрузка CRIMSON ${state.info.versionName}: ${(state.progress * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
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
                color = Color(0xFF162B1A),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .border(1.dp, Color(0xFF4CAF50).copy(alpha = 0.6f), RoundedCornerShape(16.dp)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = Color(0xFF66BB6A), modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "CRIMSON ${state.info.versionName} скачан — нажмите для установки",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                    )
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

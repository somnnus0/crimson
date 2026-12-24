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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrtt.client.ui.AppSectionCard
import com.mrtt.client.ui.ExceptionsTab
import com.mrtt.client.ui.LogsTab
import com.mrtt.client.ui.mrttGlass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Единый понятный экран управления ключами (Финляндия Wi-Fi + Обход БС).
 */
@Composable
internal fun CrimsonKeysScreen(
    settingsStore: SettingsStore,
    profilesStore: ProfilesStore,
    onScanQr: () -> Unit,
    onOpenAdvancedProfiles: () -> Unit,
    onKeySelectedAndGoHome: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { AwgStore.ensureLoaded(context) }

    val awgProfiles by AwgStore.profiles.collectAsStateWithLifecycle()
    val awgActiveId by AwgStore.activeId.collectAsStateWithLifecycle()
    val mrttProfiles by profilesStore.profiles.collectAsStateWithLifecycle(initialValue = emptyList())
    val mrttActiveId by settingsStore.currentProfileId.collectAsStateWithLifecycle(initialValue = "")
    val colors = MaterialTheme.colorScheme

    fun pasteKey() {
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
            Toast.makeText(context, "Ключ «${saved.name}» добавлен", Toast.LENGTH_SHORT).show()
            return
        }
        val parsedMrtt = LegacyMrttLink.importProfile(raw)
        if (parsedMrtt != null) {
            scope.launch {
                profilesStore.saveProfile(parsedMrtt)
                profilesStore.applyProfile(context, parsedMrtt.id)
                AwgStore.setEngineMode(context, CrimsonEngineMode.MRTT)
                Toast.makeText(context, "Ключ обхода «${parsedMrtt.name}» добавлен", Toast.LENGTH_SHORT).show()
            }
            return
        }
        Toast.makeText(context, "Не найден ключ awg://, .conf или mrtt://", Toast.LENGTH_LONG).show()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Быстрые кнопки добавления
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = ::pasteKey,
                colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(7.dp))
                Text("Из буфера")
            }
            Button(
                onClick = onScanQr,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF221417)),
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Filled.QrCodeScanner, contentDescription = null, tint = colors.secondary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(7.dp))
                Text("QR-код", color = colors.onSurface)
            }
        }

        // Блок 1: Ключи Финляндия (Wi-Fi / AmneziaWG)
        AppSectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FinlandFlagBadge(size = 24.dp)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("Финляндия (Дом и Wi-Fi)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Быстрый канал AmneziaWG", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
            }

            if (awgProfiles.isEmpty()) {
                Text(
                    "Ключ ещё не добавлен. Скопируйте ссылку awg:// в боте @fi_panel_42_bot и нажмите «Из буфера» выше.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    awgProfiles.forEach { p ->
                        val active = p.id == awgActiveId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (active) colors.primary.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.04f))
                                .border(
                                    width = if (active) 1.dp else 0.5.dp,
                                    color = if (active) colors.primary.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.08f),
                                    shape = RoundedCornerShape(14.dp),
                                )
                                .clickable {
                                    AwgStore.selectProfile(context, p.id)
                                    AwgStore.setEngineMode(context, CrimsonEngineMode.AWG)
                                    onKeySelectedAndGoHome()
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.Wifi, contentDescription = null, tint = if (active) colors.secondary else colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.name, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(if (active) "Выбран · ${p.endpoint}" else p.endpoint, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                            }
                            IconButton(onClick = { AwgStore.deleteProfile(context, p.id) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Filled.Delete, contentDescription = "Удалить", tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        // Блок 2: Ключи Обход БС (Мобильный)
        AppSectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Shield, contentDescription = null, tint = colors.primary)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Обход БС (Мобильная сеть)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Для работы при белых списках", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
            }

            if (mrttProfiles.isEmpty()) {
                Text(
                    "Ключ обхода ещё не добавлен. Скопируйте ссылку mrtt:// в боте @fi_panel_42_bot и нажмите «Из буфера» выше.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    mrttProfiles.forEach { p ->
                        val active = p.id == mrttActiveId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (active) colors.primary.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.04f))
                                .border(
                                    width = if (active) 1.dp else 0.5.dp,
                                    color = if (active) colors.primary.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.08f),
                                    shape = RoundedCornerShape(14.dp),
                                )
                                .clickable {
                                    scope.launch {
                                        profilesStore.applyProfile(context, p.id)
                                        AwgStore.setEngineMode(context, CrimsonEngineMode.MRTT)
                                        onKeySelectedAndGoHome()
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.Shield, contentDescription = null, tint = if (active) colors.secondary else colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.name, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(if (active) "Выбран · ${p.peer}" else p.peer, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                            }
                            IconButton(
                                onClick = { scope.launch { profilesStore.deleteProfile(p.id) } },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(Icons.Filled.Delete, contentDescription = "Удалить", tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenAdvancedProfiles)
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Расширенный импорт (файлы, подписки, экспорт)",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.secondary,
                    modifier = Modifier.weight(1f),
                )
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = colors.secondary, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/**
 * Экран маршрутизации: сверху в 1 тап пресет РФ-банков, снизу — полный выбор приложений и сайтов.
 */
@Composable
internal fun CrimsonRoutingScreen(settingsStore: SettingsStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .mrttGlass(RoundedCornerShape(18.dp), selected = true),
            shape = RoundedCornerShape(18.dp),
            color = Color.Transparent,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        scope.launch {
                            val added = withContext(Dispatchers.IO) {
                                applyRussianBanksPreset(context, settingsStore)
                            }
                            val msg = if (added > 0) {
                                "Добавлено в исключения: $added РФ-приложений (переподключите VPN)"
                            } else {
                                "Все установленные РФ-банки и сервисы уже исключены"
                            }
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.AccountBalance, contentDescription = null, tint = colors.secondary, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Исключить РФ-банки и сервисы", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("Сбер, Т-Банк, Альфа, ВТБ, Госуслуги, Ozon, WB, Яндекс", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = colors.secondary)
            }
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            ExceptionsTab()
        }
    }
}

/**
 * Единый понятный экран настроек: Обновление OTA, DNS/AdGuard, Батарея/Сеть/MTU, Транспорт БС.
 */
@Composable
internal fun CrimsonSettingsScreen(
    settingsStore: SettingsStore,
    onOpenTransport: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { AwgStore.ensureLoaded(context) }

    val updateState by CrimsonUpdater.state.collectAsStateWithLifecycle()
    val preset by AwgStore.dnsPreset.collectAsStateWithLifecycle()
    val savedCustomDns by AwgStore.customDns.collectAsStateWithLifecycle()
    var customDnsInput by remember(savedCustomDns) { mutableStateOf(savedCustomDns) }
    val ecoMode by AwgStore.ecoMode.collectAsStateWithLifecycle()
    val autoSwitch by AwgStore.autoNetworkSwitch.collectAsStateWithLifecycle()
    val mtu by AwgStore.customMtu.collectAsStateWithLifecycle()
    val stopOnWifi by settingsStore.stopOnWifi.collectAsStateWithLifecycle(initialValue = false)
    val colors = MaterialTheme.colorScheme

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. Обновление через приложение (OTA)
        AppSectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = colors.primary)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Обновление CRIMSON", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Текущая версия: ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
            }

            when (val st = updateState) {
                is UpdateUiState.Checking -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = colors.primary)
                        Spacer(Modifier.width(10.dp))
                        Text("Проверяем сервер обновлений…", style = MaterialTheme.typography.bodySmall)
                    }
                }
                is UpdateUiState.UpToDate -> {
                    Text("Установлена самая свежая версия (${st.currentVersion}).", style = MaterialTheme.typography.bodySmall, color = Color(0xFF66BB6A))
                }
                is UpdateUiState.Available -> {
                    Text("Доступна версия ${st.info.versionName}!", fontWeight = FontWeight.Bold, color = colors.secondary)
                    if (st.info.changelog.isNotBlank()) {
                        Text(st.info.changelog, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    Button(
                        onClick = { scope.launch { CrimsonUpdater.downloadAndInstall(context, st.info) } },
                        colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Скачать и установить ${st.info.versionName}")
                    }
                }
                is UpdateUiState.Downloading -> {
                    Text("Загрузка ${st.info.versionName}: ${(st.progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                    LinearProgressIndicator(
                        progress = { st.progress },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
                        color = colors.primary,
                    )
                }
                is UpdateUiState.ReadyToInstall -> {
                    Button(
                        onClick = { CrimsonUpdater.launchInstaller(context, st.apkFile) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Установить CRIMSON ${st.info.versionName}")
                    }
                }
                is UpdateUiState.Error -> {
                    Text(st.message, style = MaterialTheme.typography.bodySmall, color = colors.error)
                }
                UpdateUiState.Idle -> {
                    Text(
                        "Обновления скачиваются напрямую с твоего VPS внутри VPN и устанавливаются поверх текущей версии без потери ключей.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }

            if (updateState !is UpdateUiState.Downloading && updateState !is UpdateUiState.Available && updateState !is UpdateUiState.ReadyToInstall) {
                Button(
                    enabled = updateState !is UpdateUiState.Checking,
                    onClick = { scope.launch { CrimsonUpdater.checkForUpdate(silent = false) } },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Проверить обновления")
                }
            }
        }

        // 2. DNS и AdGuard
        AppSectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Dns, contentDescription = null, tint = colors.primary)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("DNS и блокировка рекламы", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Применяется для канала «Финляндия»", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
            }

            val dnsOptions = listOf(
                Triple(CrimsonDnsPreset.ADGUARD_VPS, "AdGuard Home (VPS)", "10.88.0.1 · 480k фильтров без рекламы"),
                Triple(CrimsonDnsPreset.CLOUDFLARE, "Cloudflare", "1.1.1.1 · Максимальная скорость"),
                Triple(CrimsonDnsPreset.QUAD9, "Quad9", "9.9.9.9 · Защита от фишинга"),
                Triple(CrimsonDnsPreset.CUSTOM, "Свой DNS", "Указать IPv4 вручную"),
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                dnsOptions.forEach { (id, title, sub) ->
                    val sel = preset == id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (sel) colors.primary.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.03f))
                            .clickable { AwgStore.setDnsPreset(context, id) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = sel,
                            onClick = { AwgStore.setDnsPreset(context, id) },
                            colors = RadioButtonDefaults.colors(selectedColor = colors.primary),
                        )
                        Spacer(Modifier.width(6.dp))
                        Column(Modifier.weight(1f)) {
                            Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                            Text(sub, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        }
                    }
                }
            }

            if (preset == CrimsonDnsPreset.CUSTOM) {
                OutlinedTextField(
                    value = customDnsInput,
                    onValueChange = { customDnsInput = it.take(40) },
                    label = { Text("IPv4 DNS (например 94.140.14.14)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        AwgStore.setDnsPreset(context, CrimsonDnsPreset.CUSTOM, customDnsInput)
                        Toast.makeText(context, "Свой DNS сохранён", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Сохранить DNS")
                }
            }
        }

        // 3. Батарея и сеть
        AppSectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.BatteryChargingFull, contentDescription = null, tint = colors.primary)
                Spacer(Modifier.width(10.dp))
                Text("Батарея и сеть", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }

            PowerToggleRow(
                title = "Эко-режим батареи",
                subtitle = "Снижает нагрев и нагрузку на процессор (оптимизирует Go и потоки БС)",
                checked = ecoMode,
                onCheckedChange = { AwgStore.setEcoMode(context, it) },
            )
            PowerToggleRow(
                title = "Авто-выбор Wi-Fi / Мобильный",
                subtitle = "На Wi-Fi выбирает «Финляндия», на мобильной сети — «Обход БС»",
                checked = autoSwitch,
                onCheckedChange = { AwgStore.setAutoNetworkSwitch(context, it) },
            )
            PowerToggleRow(
                title = "Автопауза Обхода БС на Wi-Fi",
                subtitle = "Приостанавливает мобильный обход при возврате домой на Wi-Fi",
                checked = stopOnWifi,
                onCheckedChange = { enabled -> scope.launch { settingsStore.saveStopOnWifi(enabled) } },
            )

            Text("Размер пакета MTU", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(1280, 1360, 1420).forEach { value ->
                    val sel = mtu == value
                    val shape = RoundedCornerShape(14.dp)
                    Surface(
                        onClick = { AwgStore.setCustomMtu(context, value) },
                        modifier = Modifier.weight(1f).mrttGlass(shape, selected = sel),
                        shape = shape,
                        color = Color.Transparent,
                    ) {
                        Box(modifier = Modifier.padding(vertical = 9.dp), contentAlignment = Alignment.Center) {
                            Text(
                                text = "$value",
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                color = if (sel) colors.secondary else colors.onSurface,
                            )
                        }
                    }
                }
            }
        }

        // 4. Тонкая настройка транспорта БС (VK / MAX)
        AppSectionCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenTransport),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.VpnKey, contentDescription = null, tint = colors.primary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Настройка транспорта БС (VK / MAX)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("Токены звонков, выбор VK Teams или MAX", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant)
            }
        }
    }
}

private suspend fun applyRussianBanksPreset(context: Context, store: SettingsStore): Int {
    val pm = context.packageManager
    val installedPreset = RussianServicesPreset.packages.filter { pkg ->
        runCatching {
            pm.getApplicationInfo(pkg, 0)
            true
        }.getOrDefault(false)
    }
    if (installedPreset.isEmpty()) return 0
    val current = store.excludedApps.first()
        .split(',')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .toMutableSet()
    val before = current.size
    current.addAll(installedPreset)
    store.saveExceptionsMode(current.joinToString(","), false)
    return current.size - before
}

@Composable
private fun PowerToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
            ),
        )
    }
}

@Composable
internal fun CrimsonDiagnosticsScreen() {
    val scope = rememberCoroutineScope()
    val result by CrimsonDiagnostics.result.collectAsStateWithLifecycle()
    val checking by CrimsonDiagnostics.checking.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .mrttGlass(RoundedCornerShape(20.dp)),
            shape = RoundedCornerShape(20.dp),
            color = Color.Transparent,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val icon = when {
                    result == null -> Icons.Filled.Refresh
                    result!!.ok -> Icons.Filled.CheckCircle
                    else -> Icons.Filled.ErrorOutline
                }
                val tint = when {
                    result == null -> colors.primary
                    result!!.ok -> Color(0xFF4CAF50)
                    else -> colors.error
                }
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = when {
                            checking -> "Проверяем соединение…"
                            result == null -> "Нажмите «Тест» для проверки IP и пинга"
                            result!!.ok -> "${result!!.ip} · ${result!!.country} (${result!!.colo}) · ${result!!.pingMs} мс"
                            else -> "Ошибка: ${result!!.error}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (result?.ok == true) {
                        Text(
                            text = if (result!!.adguardActive) "AdGuard DNS активен (реклама режется)"
                            else "AdGuard DNS не активен",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
                Button(
                    enabled = !checking,
                    onClick = { scope.launch { CrimsonDiagnostics.runCheck() } },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                ) {
                    Text("Тест")
                }
            }
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LogsTab()
        }
    }
}

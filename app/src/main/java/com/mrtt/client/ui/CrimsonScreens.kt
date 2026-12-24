package com.mrtt.client

import android.content.pm.PackageManager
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
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrtt.client.ui.AppSectionCard
import com.mrtt.client.ui.LogsTab
import com.mrtt.client.ui.mrttGlass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun CrimsonDnsScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { AwgStore.ensureLoaded(context) }

    val preset by AwgStore.dnsPreset.collectAsStateWithLifecycle()
    val savedCustom by AwgStore.customDns.collectAsStateWithLifecycle()
    var customInput by remember(savedCustom) { mutableStateOf(savedCustom) }
    val diag by CrimsonDiagnostics.result.collectAsStateWithLifecycle()
    val checking by CrimsonDiagnostics.checking.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme

    val options = listOf(
        Triple(CrimsonDnsPreset.ADGUARD_VPS, "AdGuard Home (VPS)", "10.88.0.1 · 480k фильтров без рекламы и трекеров"),
        Triple(CrimsonDnsPreset.CLOUDFLARE, "Cloudflare DNS", "1.1.1.1 · Максимальная скорость резолвинга"),
        Triple(CrimsonDnsPreset.QUAD9, "Quad9 Security", "9.9.9.9 · Защита от фишинга и вредоносных доменов"),
        Triple(CrimsonDnsPreset.CUSTOM, "Свой DNS-сервер", "Укажите IPv4-адрес вручную"),
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        AppSectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Dns, contentDescription = null, tint = colors.primary)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("DNS для AmneziaWG", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Применяется при следующем подключении к каналу Финляндия",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { (id, title, subtitle) ->
                    val selected = preset == id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) colors.primary.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.03f))
                            .border(
                                width = if (selected) 1.dp else 0.5.dp,
                                color = if (selected) colors.primary.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.08f),
                                shape = RoundedCornerShape(16.dp),
                            )
                            .clickable {
                                AwgStore.setDnsPreset(context, id)
                                Toast.makeText(context, "DNS выбран: $title", Toast.LENGTH_SHORT).show()
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = { AwgStore.setDnsPreset(context, id) },
                            colors = RadioButtonDefaults.colors(selectedColor = colors.primary),
                        )
                        Spacer(Modifier.width(6.dp))
                        Column(Modifier.weight(1f)) {
                            Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        }
                    }
                }
            }

            if (preset == CrimsonDnsPreset.CUSTOM) {
                OutlinedTextField(
                    value = customInput,
                    onValueChange = { customInput = it.take(40) },
                    label = { Text("IPv4 DNS (например 94.140.14.14)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        AwgStore.setDnsPreset(context, CrimsonDnsPreset.CUSTOM, customInput)
                        Toast.makeText(context, "Свой DNS сохранён", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Сохранить DNS")
                }
            }
        }

        AppSectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Shield, contentDescription = null, tint = colors.primary)
                Spacer(Modifier.width(10.dp))
                Text("Проверка блокировки рекламы", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Text(
                "Проверяет внешний IP и блокировку рекламного домена doubleclick.net через активный VPN-туннель.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            Button(
                enabled = !checking,
                onClick = { scope.launch { CrimsonDiagnostics.runCheck() } },
                colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (checking) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("Проверяем…")
                } else {
                    Text("Проверить AdGuard и IP")
                }
            }
            diag?.let { r ->
                if (r.ok) {
                    Text(
                        text = "IP: ${r.ip} (${r.country}, ${r.colo}) · ${r.pingMs} мс\n" +
                            "AdGuard Home: ${if (r.adguardActive) "Активен (реклама блокируется)" else "Не обнаружен (проверь, что VPN включён)"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (r.adguardActive) Color(0xFF66BB6A) else colors.onSurfaceVariant,
                    )
                } else {
                    Text("Ошибка проверки: ${r.error}", style = MaterialTheme.typography.bodySmall, color = colors.error)
                }
            }
        }
    }
}

@Composable
internal fun CrimsonPowerScreen(settingsStore: SettingsStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { AwgStore.ensureLoaded(context) }

    val ecoMode by AwgStore.ecoMode.collectAsStateWithLifecycle()
    val autoSwitch by AwgStore.autoNetworkSwitch.collectAsStateWithLifecycle()
    val mtu by AwgStore.customMtu.collectAsStateWithLifecycle()
    val stopOnWifi by settingsStore.stopOnWifi.collectAsStateWithLifecycle(initialValue = false)
    val colors = MaterialTheme.colorScheme

    val netType = remember {
        when {
            CrimsonDiagnostics.isOnWifi(context) -> "Wi-Fi (рекомендуется AmneziaWG)"
            CrimsonDiagnostics.isOnCellular(context) -> "Мобильная сеть (подходит Обход БС)"
            else -> "Сеть определяется"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        AppSectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.BatteryChargingFull, contentDescription = null, tint = colors.primary)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("Оптимизация нагрева и батареи", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Текущая сеть: $netType", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
            }

            PowerToggleRow(
                title = "Эко-режим батареи",
                subtitle = "Ограничивает нагрузку Go-движка (GOGC/CPU), снижает нагрев и фоновые пробуждения",
                checked = ecoMode,
                onCheckedChange = { AwgStore.setEcoMode(context, it) },
            )

            PowerToggleRow(
                title = "Умный выбор режима Wi-Fi / БС",
                subtitle = "При открытии автоматически подставляет AmneziaWG на Wi-Fi и Обход БС на мобильной сети",
                checked = autoSwitch,
                onCheckedChange = { AwgStore.setAutoNetworkSwitch(context, it) },
            )

            PowerToggleRow(
                title = "Автопауза Обхода БС при Wi-Fi",
                subtitle = "Ставит мобильный обход на паузу, когда телефон подключается к домашнему Wi-Fi",
                checked = stopOnWifi,
                onCheckedChange = { enabled ->
                    scope.launch { settingsStore.saveStopOnWifi(enabled) }
                },
            )
        }

        AppSectionCard {
            Text("Размер пакета MTU (AmneziaWG)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "1280 — самый стабильный для российских провайдеров и мобильной сети; 1360/1420 — для идеального Wi-Fi.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(1280, 1360, 1420).forEach { value ->
                    val selected = mtu == value
                    val shape = RoundedCornerShape(14.dp)
                    Surface(
                        onClick = { AwgStore.setCustomMtu(context, value) },
                        modifier = Modifier
                            .weight(1f)
                            .mrttGlass(shape, selected = selected),
                        shape = shape,
                        color = Color.Transparent,
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "$value",
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) colors.secondary else colors.onSurface,
                            )
                        }
                    }
                }
            }
        }

        AppSectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.AccountBalance, contentDescription = null, tint = colors.primary)
                Spacer(Modifier.width(10.dp))
                Text("Пресет «РФ банки и сервисы»", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Text(
                "Одним нажатием добавит установленные Сбер, Т-Банк, Альфа, ВТБ, Госуслуги, Ozon, Wildberries, Яндекс Go/Карты и Авито в исключения VPN, чтобы они работали напрямую без отключения CRIMSON.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            Button(
                onClick = {
                    scope.launch {
                        val added = withContext(Dispatchers.IO) {
                            applyRussianBanksPreset(context, settingsStore)
                        }
                        val msg = if (added > 0) {
                            "Добавлено в исключения: $added прил. (применится при переподключении)"
                        } else {
                            "Все найденные РФ-приложения уже в исключениях"
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Исключить установленные РФ-банки и сервисы")
            }
        }
    }
}

private suspend fun applyRussianBanksPreset(context: android.content.Context, store: SettingsStore): Int {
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
    store.saveIsWhitelist(false)
    store.saveExcludedApps(current.joinToString(","))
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

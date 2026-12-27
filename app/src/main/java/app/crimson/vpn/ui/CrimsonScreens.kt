package app.crimson.vpn

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.StrokeCap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.cos
import kotlin.math.sin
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
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LocalTaxi
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.crimson.vpn.ui.AppSectionCard
import app.crimson.vpn.ui.ExceptionsTab
import app.crimson.vpn.ui.LogsTab
import app.crimson.vpn.ui.MrttDialog
import app.crimson.vpn.ui.mrttGlass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Экран «Локации и ключи» — масштабируемый список стран с привязанными эндпоинтами AWG + БС.
 */
@Composable
internal fun CrimsonLocationsScreen(
    settingsStore: SettingsStore,
    profilesStore: ProfilesStore,
    onScanQr: () -> Unit,
    onOpenAdvancedProfiles: () -> Unit,
    onLocationChosen: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val locations by LocationStore.locations.collectAsStateWithLifecycle()
    val activeLocId by LocationStore.activeId.collectAsStateWithLifecycle()
    val awgProfiles by AwgStore.profiles.collectAsStateWithLifecycle()
    val mrttProfiles by profilesStore.profiles.collectAsStateWithLifecycle(initialValue = emptyList())
    val colors = MaterialTheme.colorScheme

    var editingLoc by remember { mutableStateOf<CrimsonLocation?>(null) }

    LaunchedEffect(awgProfiles, mrttProfiles) {
        LocationStore.syncFromProfiles(context, awgProfiles, mrttProfiles)
    }

    fun pasteAnyKey() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val raw = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
        if (raw.isBlank()) {
            Toast.makeText(context, "Буфер обмена пуст", Toast.LENGTH_SHORT).show()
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
                Toast.makeText(context, "Локация «${bundle.name}» добавлена", Toast.LENGTH_SHORT).show()
            }
            return
        }
        val parsedAwg = AwgParser.parse(raw)
        if (parsedAwg != null) {
            val saved = AwgStore.upsertAndSelect(context, parsedAwg)
            Toast.makeText(context, "Ключ «${saved.name}» добавлен (AWG)", Toast.LENGTH_SHORT).show()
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
        Toast.makeText(context, "Поддерживаются helios://, crimson://, awg://, .conf и mrtt://", Toast.LENGTH_LONG).show()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = ::pasteAnyKey,
                colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(7.dp))
                Text("Из буфера")
            }
            OutlinedButton(
                onClick = onScanQr,
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Filled.QrCodeScanner, contentDescription = null, tint = colors.secondary, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(7.dp))
                Text("QR-код", color = colors.onSurface)
            }
        }

        locations.forEach { loc ->
            val selected = loc.id == activeLocId
            AppSectionCard(
                modifier = Modifier.clickable {
                    LocationStore.selectLocation(context, loc.id)
                    onLocationChosen()
                }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CountryFlagBadge(loc.countryCode, size = 32.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (selected) "✓ ${loc.name}" else loc.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) colors.secondary else colors.onSurface,
                        )
                        val eps = listOfNotNull(
                            if (loc.awgProfileId != null) "AWG (Wi-Fi)" else null,
                            if (loc.mrttProfileId != null) "Обход БС" else null,
                        ).joinToString(" · ").ifBlank { "Ключи не добавлены" }
                        Text(eps, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                    }
                    IconButton(onClick = { editingLoc = loc }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Filled.Edit, contentDescription = "Редактировать", tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                    if (locations.size > 1) {
                        IconButton(onClick = { LocationStore.deleteLocation(context, loc.id) }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Filled.Delete, contentDescription = "Удалить", tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                // Выбор режима по умолчанию для локации
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PreferredMode.entries.forEach { m ->
                        val active = loc.preferredMode == m
                        val shape = RoundedCornerShape(12.dp)
                        Surface(
                            onClick = { LocationStore.setLocationMode(context, loc.id, m) },
                            modifier = Modifier.weight(1f).mrttGlass(shape, selected = active),
                            shape = shape,
                            color = Color.Transparent,
                        ) {
                            Box(modifier = Modifier.padding(vertical = 7.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    text = m.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                    color = if (active) colors.secondary else colors.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        AppSectionCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenAdvancedProfiles),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Подписки, файлы и расширенный список", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text("Импорт .conf / подписок, сортировка по пингу, экспорт", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = colors.secondary)
            }
        }
    }

    editingLoc?.let { loc ->
        var nameInput by remember(loc.id) { mutableStateOf(loc.name) }
        var ccInput by remember(loc.id) { mutableStateOf(loc.countryCode) }
        MrttDialog(
            onDismissRequest = { editingLoc = null },
            title = { Text("Редактировать локацию") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it.take(40) },
                        label = { Text("Название локации") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = ccInput,
                        onValueChange = { ccInput = it.uppercase().take(2) },
                        label = { Text("Код страны (FI, DE, NL, SE, US…)") },
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    LocationStore.renameLocation(context, loc.id, nameInput, ccInput)
                    editingLoc = null
                }) { Text("Сохранить") }
            },
            dismissButton = { TextButton(onClick = { editingLoc = null }) { Text("Отмена") } },
        )
    }
}

/**
 * Экран «Приложения и сайты» с 3 быстрыми пресетами исключений.
 */
@Composable
internal fun CrimsonRoutingScreen(settingsStore: SettingsStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme

    fun applyPreset(title: String, packages: List<String>) {
        scope.launch {
            val added = withContext(Dispatchers.IO) {
                val pm = context.packageManager
                val installed = packages.filter { pkg ->
                    runCatching { pm.getApplicationInfo(pkg, 0); true }.getOrDefault(false)
                }
                if (installed.isEmpty()) return@withContext 0
                val current = settingsStore.excludedApps.first()
                    .split(',').map { it.trim() }.filter { it.isNotEmpty() }.toMutableSet()
                val before = current.size
                current.addAll(installed)
                settingsStore.saveExceptionsMode(current.joinToString(","), false)
                current.size - before
            }
            val msg = if (added > 0) "$title: добавлено $added прил." else "$title: все уже исключены"
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PresetChip(Icons.Filled.AccountBalance, "Банки", Modifier.weight(1f)) {
                applyPreset("РФ-банки", AppPresets.banksAndGov)
            }
            PresetChip(Icons.Filled.ShoppingCart, "Маркеты", Modifier.weight(1f)) {
                applyPreset("Маркетплейсы", AppPresets.marketplaces)
            }
            PresetChip(Icons.Filled.LocalTaxi, "Такси", Modifier.weight(1f)) {
                applyPreset("Такси и карты", AppPresets.taxiAndMaps)
            }
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            ExceptionsTab()
        }
    }
}

@Composable
private fun PresetChip(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.mrttGlass(shape, selected = true),
        shape = shape,
        color = Color.Transparent,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(5.dp))
            Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Структурированный экран настроек CRIMSON v1.0 с раскрывающимися блоками (чисто, без перегруза).
 */
@Composable
internal fun CrimsonSettingsScreen(
    settingsStore: SettingsStore,
    onOpenTransport: () -> Unit,
    onShowWhatsNew: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme

    val updateState by CrimsonUpdater.state.collectAsStateWithLifecycle()
    val themeId by CrimsonPrefs.themeId.collectAsStateWithLifecycle()
    val glassStyle by CrimsonPrefs.glassStyle.collectAsStateWithLifecycle()
    val glowLevel by CrimsonPrefs.glowLevel.collectAsStateWithLifecycle()
    val orbStyle by CrimsonPrefs.orbStyle.collectAsStateWithLifecycle()
    val amoledBlack by CrimsonPrefs.amoledBlack.collectAsStateWithLifecycle()
    val bgStyle by CrimsonPrefs.bgStyle.collectAsStateWithLifecycle()
    val particleMode by CrimsonPrefs.particleMode.collectAsStateWithLifecycle()
    val particleType by CrimsonPrefs.particleType.collectAsStateWithLifecycle()
    val particleDensity by CrimsonPrefs.particleDensity.collectAsStateWithLifecycle()
    val particleSpeed by CrimsonPrefs.particleSpeed.collectAsStateWithLifecycle()
    val compactHome by CrimsonPrefs.compactHome.collectAsStateWithLifecycle()
    val reducedMotion by CrimsonPrefs.reducedMotion.collectAsStateWithLifecycle()
    val haptics by CrimsonPrefs.hapticsEnabled.collectAsStateWithLifecycle()
    val hideIp by CrimsonPrefs.hideIpOnHome.collectAsStateWithLifecycle()
    val killSwitch by CrimsonPrefs.killSwitchInternal.collectAsStateWithLifecycle()
    val autoBoot by CrimsonPrefs.autoConnectOnBoot.collectAsStateWithLifecycle()
    val autoLaunch by CrimsonPrefs.autoConnectOnLaunch.collectAsStateWithLifecycle()
    val autoReconnect by CrimsonPrefs.autoReconnectOnDrop.collectAsStateWithLifecycle()
    val showNotifSpeed by CrimsonPrefs.showSpeedInNotif.collectAsStateWithLifecycle()

    val dnsPreset by AwgStore.dnsPreset.collectAsStateWithLifecycle()
    val savedCustomDns by AwgStore.customDns.collectAsStateWithLifecycle()
    var customDnsInput by remember(savedCustomDns) { mutableStateOf(savedCustomDns) }
    val ecoMode by AwgStore.ecoMode.collectAsStateWithLifecycle()
    val mtu by AwgStore.customMtu.collectAsStateWithLifecycle()

    val stopOnWifi by settingsStore.stopOnWifi.collectAsStateWithLifecycle(initialValue = false)
    val connMode by settingsStore.connectionMode.collectAsStateWithLifecycle(initialValue = SettingsStore.CONNECTION_MODE_RAWTUN)
    val hideAddresses by settingsStore.hideProfileAddress.collectAsStateWithLifecycle(initialValue = true)
    val traffic by TrafficStatsStore.summary.collectAsStateWithLifecycle()

    var showBackupDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Обновления (GitHub Releases + Зеркало VPS)
        CollapsibleCard(
            icon = Icons.Filled.SystemUpdate,
            title = "Обновления HELIOS",
            subtitle = "Версия ${BuildConfig.VERSION_NAME} · GitHub Releases + VPS",
            initiallyExpanded = true,
        ) {
            when (val st = updateState) {
                is UpdateUiState.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = colors.primary)
                    Spacer(Modifier.width(10.dp))
                    Text("Проверяем GitHub Releases…", style = MaterialTheme.typography.bodySmall)
                }
                is UpdateUiState.UpToDate -> Text("Установлена актуальная версия ${st.currentVersion}.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF66BB6A))
                is UpdateUiState.Available -> {
                    Text("Доступна версия ${st.info.versionName} (${st.info.source})", fontWeight = FontWeight.Bold, color = colors.secondary)
                    if (st.info.changelog.isNotBlank()) {
                        Text(st.info.changelog, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    Button(
                        onClick = { scope.launch { CrimsonUpdater.downloadAndInstall(context, st.info) } },
                        colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Скачать и установить ${st.info.versionName}") }
                }
                is UpdateUiState.Downloading -> {
                    Text("Загрузка ${st.info.versionName}: ${(st.progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                    LinearProgressIndicator(
                        progress = { st.progress },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
                        color = colors.primary,
                    )
                }
                is UpdateUiState.ReadyToInstall -> Button(
                    onClick = { CrimsonUpdater.launchInstaller(context, st.apkFile) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32), contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Установить HELIOS ${st.info.versionName}") }
                is UpdateUiState.Error -> Text(st.message, style = MaterialTheme.typography.bodySmall, color = colors.error)
                UpdateUiState.Idle -> Unit
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    enabled = updateState !is UpdateUiState.Checking && updateState !is UpdateUiState.Downloading,
                    onClick = { scope.launch { CrimsonUpdater.checkForUpdate(silent = false) } },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                    modifier = Modifier.weight(1f),
                ) { Text("Проверить") }
                OutlinedButton(
                    onClick = onShowWhatsNew,
                    modifier = Modifier.weight(1f),
                ) { Text("Что нового", color = colors.onSurface) }
            }
        }

        // 2. Подключение и защита (Kill Switch, Автоподключение, SOCKS5)
        CollapsibleCard(
            icon = Icons.Filled.Security,
            title = "Подключение и Kill Switch",
            subtitle = "Защита от утечек, автозапуск, режим SOCKS5",
        ) {
            SettingSwitch("Kill Switch при реконнекте", "Удерживает туннель при переподключении, не давая трафику уйти напрямую", killSwitch) {
                CrimsonPrefs.setKillSwitchInternal(context, it)
            }
            OutlinedButton(
                onClick = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) }
                        .onFailure { Toast.makeText(context, "Откройте Настройки → Сеть → VPN", Toast.LENGTH_LONG).show() }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Системный Kill Switch Android (Постоянная VPN)", color = colors.secondary, style = MaterialTheme.typography.labelMedium)
            }
            SettingSwitch("Автоподключение при включении телефона", "Поднимает VPN сразу после загрузки Android", autoBoot) {
                CrimsonPrefs.setAutoConnectOnBoot(context, it)
            }
            SettingSwitch("Автоподключение при запуске HELIOS", "Сразу подключается при открытии приложения", autoLaunch) {
                CrimsonPrefs.setAutoConnectOnLaunch(context, it)
            }
            SettingSwitch("Автореконнект при обрыве", "Восстанавливает канал при потере связи", autoReconnect) {
                CrimsonPrefs.setAutoReconnectOnDrop(context, it)
            }
            SettingSwitch("Автопауза БС на Wi-Fi", "Ставит мобильный обход на паузу дома", stopOnWifi) { v ->
                scope.launch { settingsStore.saveStopOnWifi(v) }
            }

            Text("Режим работы БС", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val isSocks = connMode == SettingsStore.CONNECTION_MODE_SOCKS
                ModeChip("VPN (весь телефон)", !isSocks, Modifier.weight(1f)) {
                    scope.launch { settingsStore.saveConnectionMode(SettingsStore.CONNECTION_MODE_RAWTUN) }
                }
                ModeChip("SOCKS5-прокси", isSocks, Modifier.weight(1f)) {
                    scope.launch { settingsStore.saveConnectionMode(SettingsStore.CONNECTION_MODE_SOCKS) }
                }
            }
        }

        // 3. Оформление и персонализация (6 тёмных тем: HELIOS Пепел, CRIMSON Алый, Графит, Сталь, Рубин, Аметист)
        CollapsibleCard(
            icon = Icons.Filled.Palette,
            title = "Темы, свечение и жидкое стекло",
            subtitle = "Живое превью: HELIOS Пепел, CRIMSON, AMOLED, стекло, снежинки",
        ) {
            CustomizationLivePreview()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CrimsonThemes.forEach { t ->
                    val sel = themeId == t.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (sel) colors.primary.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.03f))
                            .border(
                                width = if (sel) 1.dp else 0.5.dp,
                                color = if (sel) colors.primary.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.08f),
                                shape = RoundedCornerShape(14.dp),
                            )
                            .clickable { CrimsonPrefs.setThemeId(context, t.id) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(t.bgSwatch)
                                .border(2.dp, t.swatch, CircleShape)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(t.title, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, modifier = Modifier.weight(1f))
                        if (sel) Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = colors.secondary, modifier = Modifier.size(18.dp))
                    }
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            Text("Стиль поверхностей", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ModeChip("Жидкое", glassStyle == "liquid", Modifier.weight(1f)) { CrimsonPrefs.setGlassStyle(context, "liquid") }
                ModeChip("Матовое", glassStyle == "frosted", Modifier.weight(1f)) { CrimsonPrefs.setGlassStyle(context, "frosted") }
                ModeChip("Плоский", glassStyle == "flat", Modifier.weight(1f)) { CrimsonPrefs.setGlassStyle(context, "flat") }
            }

            Text("Интенсивность свечения (Glow)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ModeChip("Выкл", glowLevel == 0, Modifier.weight(1f)) { CrimsonPrefs.setGlowLevel(context, 0) }
                ModeChip("Мягкое", glowLevel == 1, Modifier.weight(1f)) { CrimsonPrefs.setGlowLevel(context, 1) }
                ModeChip("Яркое", glowLevel == 2, Modifier.weight(1f)) { CrimsonPrefs.setGlowLevel(context, 2) }
                ModeChip("Неон", glowLevel == 3, Modifier.weight(1f)) { CrimsonPrefs.setGlowLevel(context, 3) }
            }

            Text("Стиль кнопки подключения", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ModeChip("Линза", orbStyle == "lens", Modifier.weight(1f)) { CrimsonPrefs.setOrbStyle(context, "lens") }
                ModeChip("Кольца", orbStyle == "rings", Modifier.weight(1f)) { CrimsonPrefs.setOrbStyle(context, "rings") }
                ModeChip("Неон", orbStyle == "neon", Modifier.weight(1f)) { CrimsonPrefs.setOrbStyle(context, "neon") }
            }

            SettingSwitch("Умный AMOLED (True Black)", "Делает тёмно-серый фон настоящим #000000, сохраняя цвета, стекло и свечение", amoledBlack) {
                CrimsonPrefs.setAmoledBlack(context, it)
            }
            Text("Стиль фона", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ModeChip("Чистый", bgStyle == "clean", Modifier.weight(1f)) { CrimsonPrefs.setBgStyle(context, "clean") }
                ModeChip("Ореол", bgStyle == "halo", Modifier.weight(1f)) { CrimsonPrefs.setBgStyle(context, "halo") }
                ModeChip("Сияние", bgStyle == "aurora", Modifier.weight(1f)) { CrimsonPrefs.setBgStyle(context, "aurora") }
            }
            Text("Эффект на фоне", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ModeChip("Искры", particleType == "sparks", Modifier.weight(1f)) { CrimsonPrefs.setParticleType(context, "sparks") }
                ModeChip("❄ Снежинки", particleType == "snow", Modifier.weight(1f)) { CrimsonPrefs.setParticleType(context, "snow") }
            }
            Text("Режим частиц", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ModeChip("Выкл", particleMode == "off", Modifier.weight(1f)) { CrimsonPrefs.setParticleMode(context, "off") }
                ModeChip("Статика", particleMode == "static", Modifier.weight(1f)) { CrimsonPrefs.setParticleMode(context, "static") }
                ModeChip("Движение", particleMode == "moving", Modifier.weight(1f)) { CrimsonPrefs.setParticleMode(context, "moving") }
            }
            if (particleMode != "off") {
                Text("Плотность частиц", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ModeChip("Мало", particleDensity == 0, Modifier.weight(1f)) { CrimsonPrefs.setParticleDensity(context, 0) }
                    ModeChip("Средне", particleDensity == 1, Modifier.weight(1f)) { CrimsonPrefs.setParticleDensity(context, 1) }
                    ModeChip("Много", particleDensity == 2, Modifier.weight(1f)) { CrimsonPrefs.setParticleDensity(context, 2) }
                }
            }
            if (particleMode == "moving") {
                Text("Скорость движения", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ModeChip("Плавно", particleSpeed == 0, Modifier.weight(1f)) { CrimsonPrefs.setParticleSpeed(context, 0) }
                    ModeChip("Средне", particleSpeed == 1, Modifier.weight(1f)) { CrimsonPrefs.setParticleSpeed(context, 1) }
                    ModeChip("Быстро", particleSpeed == 2, Modifier.weight(1f)) { CrimsonPrefs.setParticleSpeed(context, 2) }
                }
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            SettingSwitch("Компактный главный экран", "Скрывает график скорости для максимальной лаконичности", compactHome) {
                CrimsonPrefs.setCompactHome(context, it)
            }
            SettingSwitch("Меньше анимаций", "Отключает анимацию подключения (экономия батареи)", reducedMotion) {
                CrimsonPrefs.setReducedMotion(context, it)
            }
            SettingSwitch("Виброотклик", "Тактильный отклик при нажатии на кнопку-ядро", haptics) {
                CrimsonPrefs.setHapticsEnabled(context, it)
            }
            SettingSwitch("Скрывать IP на главном экране", "Не показывать внешний адрес на главной", hideIp) {
                CrimsonPrefs.setHideIpOnHome(context, it)
            }
            SettingSwitch("Скрывать адреса серверов", "Скрывает хосты в списке профилей", hideAddresses) { v ->
                scope.launch { settingsStore.saveHideProfileAddress(v) }
            }
            SettingSwitch("Скорость в уведомлении", "Выключено по умолчанию для экономии заряда", showNotifSpeed) {
                CrimsonPrefs.setShowSpeedInNotif(context, it)
            }
        }

        // 4. DNS, Батарея и MTU
        CollapsibleCard(
            icon = Icons.Filled.Dns,
            title = "DNS, батарея и MTU",
            subtitle = "AdGuard, Cloudflare, Quad9, Эко-движок",
        ) {
            val dnsOptions = listOf(
                Triple(CrimsonDnsPreset.ADGUARD_VPS, "AdGuard Home (VPS)", "10.88.0.1 · 480k фильтров без рекламы"),
                Triple(CrimsonDnsPreset.CLOUDFLARE, "Cloudflare", "1.1.1.1 · Максимальная скорость"),
                Triple(CrimsonDnsPreset.QUAD9, "Quad9", "9.9.9.9 · Защита от фишинга"),
                Triple(CrimsonDnsPreset.CUSTOM, "Свой DNS", "Указать IPv4 вручную"),
            )
            dnsOptions.forEach { (id, title, sub) ->
                val sel = dnsPreset == id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (sel) colors.primary.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.03f))
                        .clickable { AwgStore.setDnsPreset(context, id) }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = sel, onClick = { AwgStore.setDnsPreset(context, id) }, colors = RadioButtonDefaults.colors(selectedColor = colors.primary))
                    Spacer(Modifier.width(6.dp))
                    Column {
                        Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                        Text(sub, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                    }
                }
            }
            if (dnsPreset == CrimsonDnsPreset.CUSTOM) {
                OutlinedTextField(
                    value = customDnsInput,
                    onValueChange = { customDnsInput = it.take(40) },
                    label = { Text("IPv4 DNS") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        AwgStore.setDnsPreset(context, CrimsonDnsPreset.CUSTOM, customDnsInput)
                        Toast.makeText(context, "Свой DNS сохранён", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Сохранить DNS") }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            SettingSwitch("Эко-режим батареи", "Оптимизирует Go GC, ядра CPU и потоки БС (минимум нагрева)", ecoMode) {
                AwgStore.setEcoMode(context, it)
            }
            Text("Размер пакета MTU", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1280, 1360, 1420).forEach { value ->
                    ModeChip("$value", mtu == value, Modifier.weight(1f)) { AwgStore.setCustomMtu(context, value) }
                }
            }
        }

        // 5. Статистика и резервная копия ключей
        CollapsibleCard(
            icon = Icons.Filled.DataUsage,
            title = "Трафик и резервная копия",
            subtitle = "Сегодня: ${formatBytesShort(traffic.todayBytes)} · Месяц: ${formatBytesShort(traffic.monthBytes)}",
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { showBackupDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.Backup, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Бэкап ключей")
                }
                OutlinedButton(
                    onClick = {
                        TrafficStatsStore.reset(context)
                        Toast.makeText(context, "Счётчик трафика сброшен", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("Сбросить счётчик", color = colors.onSurface) }
            }
        }

        // 6. Расширенные настройки Обхода БС (VK / MAX / SRTP / TCP-UDP)
        AppSectionCard {
            Row(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenTransport),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.VpnKey, contentDescription = null, tint = colors.primary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Расширенные настройки Обхода БС", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("VK Teams / MAX, TCP или UDP, SRTP, капча", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant)
            }
        }

        // 7. Бот Telegram
        AppSectionCard {
            Row(
                modifier = Modifier.fillMaxWidth().clickable {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://t.me/fi_panel_42_bot")).apply {
                                addCategory(Intent.CATEGORY_BROWSABLE)
                            }
                        )
                    }
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Telegram-бот @fi_panel_42_bot", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("Ключи, статус сервера, трафик и продление", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant)
            }
        }
    }

    if (showBackupDialog) {
        EncryptedBackupDialog(onClose = { showBackupDialog = false })
    }
}

@Composable
private fun CollapsibleCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    initiallyExpanded: Boolean = false,
    content: @Composable () -> Unit,
) {
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    val colors = MaterialTheme.colorScheme
    val rot by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(260, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)),
        label = "collapse_arrow",
    )
    AppSectionCard {
        Row(
            modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(21.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(
                imageVector = Icons.Filled.ExpandMore,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.rotate(rot),
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(260, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))) + fadeIn(tween(200)),
            exit = shrinkVertically(tween(220, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))) + fadeOut(tween(150)),
        ) {
            Column(
                modifier = Modifier.padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                content()
            }
        }
    }
}

@Composable
private fun ModeChip(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 38.dp).mrttGlass(shape, selected = selected),
        shape = shape,
        color = Color.Transparent,
    ) {
        Box(modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp), contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp, lineHeight = 14.sp),
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SettingSwitch(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
            ),
        )
    }
}

@Composable
private fun EncryptedBackupDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    var password by remember { mutableStateOf("") }
    var importInput by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }

    MrttDialog(
        onDismissRequest = onClose,
        title = { Text("Резервная копия ключей (AES-256)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Зашифруйте ключи паролем — строку можно сохранить в Избранном Telegram и восстановить после переустановки.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it.take(64) },
                    label = { Text("Пароль шифрования") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                )
                Button(
                    enabled = password.length >= 4,
                    onClick = {
                        runCatching {
                            val enc = CrimsonBackup.exportEncrypted(context, password)
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("HELIOS Backup", enc))
                            status = "Зашифрованная копия скопирована в буфер обмена!"
                        }.onFailure { status = "Ошибка экспорта: ${it.message}" }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Экспортировать в буфер") }

                OutlinedTextField(
                    value = importInput,
                    onValueChange = { importInput = it },
                    label = { Text("Вставьте CRIMSON-BACKUP-V1:…") },
                    maxLines = 3,
                )
                OutlinedButton(
                    enabled = password.length >= 4 && importInput.isNotBlank(),
                    onClick = {
                        runCatching {
                            val n = CrimsonBackup.importEncrypted(context, importInput, password)
                            status = "Восстановлено ключей: $n"
                            importInput = ""
                        }.onFailure { status = "Неверный пароль или формат копии" }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Восстановить из строки") }

                if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Готово") } },
    )
}

/**
 * Экран «Диагностика и логи» с 5-шаговой проверкой и кнопкой «Скопировать отчёт».
 */
@Composable
internal fun CrimsonDiagnosticsScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val report by CrimsonController.fullDiag.collectAsStateWithLifecycle()
    val busy by CrimsonController.diagBusy.collectAsStateWithLifecycle()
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
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Проверка соединения", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Button(
                        enabled = !busy,
                        onClick = { scope.launch { CrimsonController.runFullDiagnostics() } },
                        colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                    ) {
                        if (busy) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = colors.onPrimary)
                        } else {
                            Text("Проверить")
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    IconButton(
                        onClick = {
                            val text = CrimsonController.buildTextReport(context)
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("HELIOS Report", text))
                            Toast.makeText(context, "Отчёт скопирован в буфер", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = "Скопировать отчёт", tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }

                report?.steps?.forEach { st ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = if (st.ok) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                            contentDescription = null,
                            tint = if (st.ok) Color(0xFF66BB6A) else colors.error,
                            modifier = Modifier.padding(top = 2.dp).size(16.dp),
                        )
                        Spacer(Modifier.width(9.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = st.title,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                            )
                            Text(
                                text = st.detail,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                                maxLines = 3,
                            )
                        }
                    }
                }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            val i = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://1.1.1.1/cdn-cgi/trace")).apply {
                                addCategory(Intent.CATEGORY_BROWSABLE)
                            }
                            context.startActivity(i)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Проверить реальный IP в браузере", color = colors.secondary, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LogsTab()
        }
    }
}

@Composable
internal fun WhatsNewDialog(versionName: String, notes: String, onClose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    MrttDialog(
        onDismissRequest = onClose,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CrimsonShieldLogo(size = 26.dp)
                Spacer(Modifier.width(10.dp))
                Text("Что нового в HELIOS $versionName", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                notes.lines().forEach { line ->
                    val t = line.trim()
                    when {
                        t.startsWith("### ") -> Text(
                            text = t.removePrefix("### "),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.secondary,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        t.startsWith("•") || t.startsWith("- ") -> Text(
                            text = "• " + t.removePrefix("•").removePrefix("-").trim(),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurface,
                        )
                        t.isNotBlank() && !t.startsWith("#") -> Text(
                            text = t,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onClose) { Text("Отлично", color = colors.secondary, fontWeight = FontWeight.Bold) }
        },
    )
}


@Composable
private fun CustomizationLivePreview() {
    val colors = MaterialTheme.colorScheme
    val visual = LocalCrimsonVisual.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val reducedMotion by CrimsonPrefs.reducedMotion.collectAsStateWithLifecycle()
    val shape = RoundedCornerShape(20.dp)
    val dockShape = RoundedCornerShape(14.dp)
    val moving = visual.particleMode == "moving" && !reducedMotion
    val speed = visual.particleVelocity
    val isSnow = visual.particleType == "snow"
    val phaseState = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(lifecycle, moving, speed) {
        if (!moving) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var lastNs = 0L
            while (true) {
                withFrameNanos { nowNs ->
                    if (lastNs != 0L) {
                        val dt = ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                        phaseState.floatValue = (phaseState.floatValue + dt * 0.14f * speed) % 1000f
                    }
                    lastNs = nowNs
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(152.dp)
            .clip(shape)
            .background(colors.background)
            .border(0.85.dp, Color.White.copy(alpha = 0.12f), shape),
    ) {
        androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val glow = visual.glowFactor
            if (glow > 0.01f && visual.bgStyle != "clean") {
                drawRect(
                    brush = androidx.compose.ui.graphics.Brush.radialGradient(
                        listOf(colors.primary.copy(alpha = (0.24f * glow).coerceAtMost(0.42f)), Color.Transparent),
                        androidx.compose.ui.geometry.Offset(w * 0.50f, h * 0.42f),
                        w * 0.72f,
                    )
                )
            }
            if (visual.particleMode != "off") {
                val n = (visual.particleCount / 2 + 4).coerceAtLeast(8)
                val t = phaseState.floatValue
                val ice = Color(0xFFEAF4FF)
                for (i in 0 until n) {
                    val sx = ((i * 67 + 13) % 94 + 3) / 100f
                    val sy = ((i * 37 + 9) % 90 + 5) / 100f
                    val rate = 0.55f + (i % 4) * 0.22f
                    if (isSnow) {
                        val fy = (sy + t * rate * 0.45f) % 1f
                        val fx = ((sx + sin(t * 4.5f * rate + i) * 0.03f) + 1f) % 1f
                        val cx = w * fx
                        val cy = h * fy
                        val sz = if (i % 3 == 0) 5.5f else 2.2f
                        if (sz > 4f) {
                            val ang0 = t * 1.4f + i
                            for (a in 0 until 3) {
                                val ang = ang0 + a * 1.0471976f
                                val dx = cos(ang) * sz
                                val dy = sin(ang) * sz
                                drawLine(ice.copy(alpha = 0.55f), androidx.compose.ui.geometry.Offset(cx - dx, cy - dy), androidx.compose.ui.geometry.Offset(cx + dx, cy + dy), strokeWidth = 1.2f, cap = StrokeCap.Round)
                            }
                        } else {
                            drawCircle(ice.copy(alpha = 0.40f), radius = sz, center = androidx.compose.ui.geometry.Offset(cx, cy))
                        }
                    } else {
                        val fy = (((sy - t * rate * 0.40f) % 1f) + 1f) % 1f
                        val fx = (sx + sin(t * 5f + i) * 0.02f).coerceIn(0.02f, 0.98f)
                        drawCircle(
                            color = if (i % 4 == 0) colors.primary.copy(alpha = 0.38f) else Color.White.copy(alpha = 0.24f),
                            radius = if (i % 3 == 0) 2.2f else 1.4f,
                            center = androidx.compose.ui.geometry.Offset(w * fx, h * fy),
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Превью в реальном времени",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )

            ConnectionOrb(
                connected = true,
                busy = false,
                label = "Превью",
                reducedMotion = true,
                modifier = Modifier.size(66.dp),
                onClick = {},
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .mrttGlass(dockShape, selected = false)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CountryFlagBadge("FI", size = 18.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Финляндия · Авто",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(15.dp))
            }
        }
    }
}

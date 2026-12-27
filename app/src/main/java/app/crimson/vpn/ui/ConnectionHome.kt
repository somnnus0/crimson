package app.crimson.vpn

import android.content.ClipboardManager
import android.content.Context
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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

    var cardExpanded by rememberSaveable { mutableStateOf(true) }
    var showLocationSheet by remember { mutableStateOf(false) }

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
                Toast.makeText(context, "Локация «${bundle.name}» добавлена", Toast.LENGTH_SHORT).show()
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
        Toast.makeText(context, "Скопируйте ключ helios://, crimson://, awg:// или mrtt:// из бота", Toast.LENGTH_LONG).show()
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
            Toast.makeText(context, "Добавьте ключ кнопкой справа внизу", Toast.LENGTH_SHORT).show()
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

            // ═══ Большой чистый таймер ═══
            ConnectionUptime(since = activeSince, active = running)

            Spacer(Modifier.height(6.dp))

            // ═══ Статус ═══
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val dotColor by animateColorAsState(
                    targetValue = when {
                        running -> Color(0xFF4CAF50)
                        busy -> Color(0xFFFFB74D)
                        else -> Color(0xFF9E9EA8)
                    },
                    animationSpec = tween(300),
                    label = "status_dot",
                )
                Box(Modifier.size(8.dp).background(dotColor, CircleShape))
                Text(
                    text = when {
                        autoHint.isNotBlank() -> autoHint
                        awgStarting -> "Подключение · ${activeLocation.name}…"
                        mrttReconnecting -> "Переподключение БС…"
                        mrttStarting && mrttStats.isNotBlank() -> mrttStats
                        mrttStarting -> "Подключение БС…"
                        running -> "Подключено · ${activeLocation.name} ($activeEngineLabel)"
                        else -> "Отключено"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (running || busy) colors.onBackground else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (mrttStarting || mrttReconnecting) {
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "DNS → VK → WRAP → TURN",
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                        color = colors.secondary,
                    )
                    Surface(
                        onClick = {
                            TunnelManager.switchToTcpTurnNow()
                            Toast.makeText(context, "Переключаем на TCP TURN…", Toast.LENGTH_SHORT).show()
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = Color.Transparent,
                        modifier = Modifier.mrttGlass(RoundedCornerShape(10.dp), selected = false),
                    ) {
                        Text(
                            text = "TCP",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // ═══ Центральная кнопка Liquid Glass ═══
            ConnectionOrb(
                connected = running,
                busy = busy,
                label = if (running || busy) "Отключить" else "Подключить",
                reducedMotion = reducedMotion,
                modifier = Modifier.size(204.dp),
                onLongClick = ::onOrbLongPress,
                onClick = ::onOrbTap,
            )

            Spacer(Modifier.height(14.dp))

            // ═══ Плавная смена метрик (3 аккуратные стеклянные плитки) и подсказки ═══
            AnimatedContent(
                targetState = running,
                transitionSpec = {
                    fadeIn(tween(260, easing = FastOutSlowInEasing)) togetherWith fadeOut(tween(180))
                },
                label = "metrics_area",
            ) { isConnected ->
                if (isConnected) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MetricTile(Icons.Filled.ArrowDownward, formatRate(downBps), "Загрузка", colors.secondary, Modifier.weight(1f))
                            MetricTile(Icons.Filled.ArrowUpward, formatRate(upBps), "Отдача", colors.tertiary, Modifier.weight(1f))
                            MetricTile(
                                Icons.Filled.Timer,
                                if (livePingMs > 0) "$livePingMs мс" else "—",
                                "Пинг",
                                when {
                                    livePingMs in 1..60 -> Color(0xFF66BB6A)
                                    livePingMs in 61..140 -> Color(0xFFFFB74D)
                                    livePingMs > 140 -> colors.error
                                    else -> colors.onSurfaceVariant
                                },
                                Modifier.weight(1f),
                            )
                        }
                        if (!compactHome && speedHistory.size >= 2) {
                            Spacer(Modifier.height(10.dp))
                            SpeedSparkline(
                                samples = speedHistory,
                                modifier = Modifier.fillMaxWidth().height(24.dp).padding(horizontal = 4.dp),
                            )
                        }
                    }
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = if (busy) "Установка защищённого соединения…" else "Нажмите для подключения",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                        if (awgError.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(awgError, style = MaterialTheme.typography.labelSmall, color = colors.error, maxLines = 2)
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // ═══ Сворачиваемая Liquid Glass карточка канала (с аккуратной кнопкой ↻ внутри) ═══
            val cardShape = RoundedCornerShape(22.dp)
            val chevronRotation by animateFloatAsState(
                targetValue = if (cardExpanded) 180f else 0f,
                animationSpec = tween(260, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)),
                label = "card_chevron",
            )
            Surface(
                modifier = Modifier.fillMaxWidth().mrttGlass(cardShape),
                shape = cardShape,
                color = Color.Transparent,
            ) {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { cardExpanded = !cardExpanded },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Канал HELIOS · Безлимит ∞",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        // Аккуратная кнопка обновления пинга / проверки IP в шапке карточки
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.06f))
                                .clickable {
                                    if (running) {
                                        if (haptics) view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                        scope.launch {
                                            CrimsonController.measureRealPing()
                                            CrimsonController.runFullDiagnostics()
                                        }
                                        Toast.makeText(context, "Обновляем пинг и IP…", Toast.LENGTH_SHORT).show()
                                    } else if (!diagBusy) {
                                        scope.launch {
                                            CrimsonController.runFullDiagnostics()
                                            openDiagnostics()
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (diagBusy) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 1.8.dp, color = colors.primary)
                            } else {
                                Icon(Icons.Filled.Refresh, contentDescription = "Обновить", tint = colors.onSurfaceVariant, modifier = Modifier.size(16.dp))
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.06f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ExpandMore,
                                contentDescription = null,
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(18.dp).rotate(chevronRotation),
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = cardExpanded,
                        enter = expandVertically(tween(260, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))) + fadeIn(tween(200)),
                        exit = shrinkVertically(tween(220, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))) + fadeOut(tween(150)),
                    ) {
                        Column(
                            modifier = Modifier.padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FeatureLine(Icons.Filled.Bolt, "Без рекламы на YouTube и сайтах (AdGuard 480k)", colors.secondary)
                            FeatureLine(Icons.Filled.Star, "Чистый финский IP · работает Gemini и игры", colors.primary)
                            FeatureLine(Icons.Filled.Shield, "Умный режим «Авто» — обход БС на мобильной сети", colors.secondary)

                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 4.dp),
                                color = Color.White.copy(alpha = 0.08f),
                            )

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Public, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                val ipLabel = when {
                                    hideIp -> "IP скрыт"
                                    diagReport?.ip?.isNotBlank() == true -> "${diagReport!!.ip} (${diagReport!!.country})"
                                    running -> "Финляндия · Защищено"
                                    else -> "Нажмите ↻ для проверки IP"
                                }
                                Text(ipLabel, style = MaterialTheme.typography.bodySmall, color = colors.onSurface)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.DataUsage, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Трафик: сегодня ${formatBytesShort(trafficSummary.todayBytes)} · месяц ${formatBytesShort(trafficSummary.monthBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }

        // ═══ Нижний док Liquid Glass: [ 🇫🇮 Финляндия · Авто > ]  [ 📋 ] ═══
        val dockShape = RoundedCornerShape(20.dp)
        val locInteraction = remember { MutableInteractionSource() }
        val locPressed by locInteraction.collectIsPressedAsState()
        val locScale by animateFloatAsState(if (locPressed) 0.97f else 1f, spring(0.65f, 1400f), label = "loc_scale")
        val pasteInteraction = remember { MutableInteractionSource() }
        val pastePressed by pasteInteraction.collectIsPressedAsState()
        val pasteScale by animateFloatAsState(if (pastePressed) 0.93f else 1f, spring(0.65f, 1400f), label = "paste_scale")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                onClick = { showLocationSheet = true },
                interactionSource = locInteraction,
                modifier = Modifier
                    .weight(1f)
                    .height(58.dp)
                    .graphicsLayer { scaleX = locScale; scaleY = locScale }
                    .mrttGlass(dockShape, selected = false),
                shape = dockShape,
                color = Color.Transparent,
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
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
                            text = "Режим: ${activeLocation.preferredMode.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    Icon(
                        Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            Surface(
                onClick = ::pasteKeyFromClipboard,
                interactionSource = pasteInteraction,
                modifier = Modifier
                    .size(58.dp)
                    .graphicsLayer { scaleX = pasteScale; scaleY = pasteScale }
                    .mrttGlass(dockShape, selected = false),
                shape = dockShape,
                color = Color.Transparent,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.ContentPaste,
                        contentDescription = "Вставить ключ",
                        tint = colors.onSurface.copy(alpha = 0.88f),
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }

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
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PreferredMode.entries.forEach { mode ->
                        val sel = activeLocation.preferredMode == mode
                        val shape = RoundedCornerShape(16.dp)
                        Surface(
                            onClick = {
                                LocationStore.setLocationMode(context, activeLocation.id, mode)
                                if (running) CrimsonController.quickReconnect(context, profilesStore)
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
                                Text(mode.label, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, color = if (sel) colors.secondary else colors.onSurface)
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

                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Локации (${locations.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { showLocationSheet = false; openLocations() }) { Text("Управлять") }
                }

                locations.forEach { loc ->
                    val sel = loc.id == activeLocation.id
                    val shape = RoundedCornerShape(16.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .mrttGlass(shape, selected = sel)
                            .clickable {
                                LocationStore.selectLocation(context, loc.id)
                                showLocationSheet = false
                                if (running) CrimsonController.quickReconnect(context, profilesStore)
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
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
                        Text(loc.preferredMode.label, style = MaterialTheme.typography.labelSmall, color = if (sel) colors.secondary else colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun FeatureLine(icon: ImageVector, text: String, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(9.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.92f), maxLines = 2)
    }
}

@Composable
private fun MetricTile(icon: ImageVector, value: String, label: String, accent: Color, modifier: Modifier = Modifier) {
    val tileShape = RoundedCornerShape(16.dp)
    Surface(
        shape = tileShape,
        color = Color.Transparent,
        modifier = modifier.mrttGlass(tileShape, selected = false),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(3.dp))
                Text(
                    value,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

internal fun formatRate(bytesPerSec: Long): String {
    if (bytesPerSec <= 0L) return "0.0 Мб/с"
    val mbps = bytesPerSec * 0.000008
    return if (mbps < 1.0) String.format(Locale.getDefault(), "%.0f Кб/с", bytesPerSec * 0.008)
    else String.format(Locale.getDefault(), "%.1f Мб/с", mbps)
}

internal fun formatBytesShort(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) String.format(Locale.getDefault(), "%.2f ГБ", mb / 1024.0)
    else String.format(Locale.getDefault(), "%.0f МБ", mb)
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
            val shape = RoundedCornerShape(18.dp)
            Surface(
                onClick = { onDownload(state.info) },
                shape = shape,
                color = Color.Transparent,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).mrttGlass(shape, selected = true),
            ) {
                Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = colors.secondary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Доступно обновление HELIOS ${state.info.versionName}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        Text("Источник: ${state.info.source} · Нажмите для установки", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
        is UpdateUiState.Downloading -> {
            val shape = RoundedCornerShape(18.dp)
            Surface(shape = shape, color = Color.Transparent, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).mrttGlass(shape, selected = true)) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text("Загрузка HELIOS ${state.info.versionName}: ${(state.progress * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp)), color = colors.primary)
                }
            }
        }
        is UpdateUiState.ReadyToInstall -> {
            val shape = RoundedCornerShape(18.dp)
            Surface(
                onClick = { onInstall(state.apkFile) },
                shape = shape,
                color = Color(0xFF152919),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).border(1.dp, Color(0xFF4CAF50).copy(alpha = 0.6f), shape),
            ) {
                Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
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
        style = MaterialTheme.typography.displaySmall.copy(fontSize = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp),
        color = if (active) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.92f),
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
                TextButton(onClick = { provider = "vk" }) { Text(if (provider == "vk") "✓ Серверная привязка VK" else "Серверная привязка VK") }
                TextButton(onClick = { provider = "max" }) { Text(if (provider == "max") "✓ Серверная привязка MAX" else "Серверная привязка MAX") }
                Text("Импортируйте JSON от владельца сервера для выбранного профиля ($peer).")
                OutlinedTextField(value = input, onValueChange = { input = it.take(4096) }, label = { Text("Конфигурация привязки") }, visualTransformation = PasswordVisualTransformation(), shape = MaterialTheme.shapes.small, maxLines = 4)
                if (message.isNotEmpty()) Text(message)
                if (linked) {
                    TextButton(onClick = {
                        scope.launch {
                            message = withContext(Dispatchers.IO) { runCatching { bindings.remove(profileId, peer) }.fold({ "Привязка удалена для $peer" }, { "Не удалось удалить привязку" }) }
                            linked = bindings.hasBinding(profileId, peer)
                        }
                    }) { Text("Удалить привязку: $peer") }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = input.isNotBlank() && !saving, onClick = {
                saving = true
                val configText = input
                val selectedProvider = provider
                scope.launch {
                    message = withContext(Dispatchers.IO) { runCatching { bindings.save(profileId, peer, configText, selectedProvider) }.fold({ "${it.label} сохранена для ${it.peer}" }, { "Не удалось импортировать конфигурацию" }) }
                    linked = bindings.hasBinding(profileId, peer)
                    input = ""
                    saving = false
                }
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Закрыть") } },
    )
}

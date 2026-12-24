package com.mrtt.client

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AltRoute
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrtt.client.ui.MrttProfiles
import com.mrtt.client.ui.ProfileListState
import com.mrtt.client.ui.SettingsTab
import com.mrtt.client.ui.SshHostConfirmation
import com.mrtt.client.ui.rememberQrScanner
import com.mrtt.client.ui.rememberTransportDetails
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val batteryLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {}

    private val notificationLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        checkAndRequestBattery()
    }

    @Volatile
    private var pendingAfterVpnGranted: (() -> Unit)? = null

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val cont = pendingAfterVpnGranted
        pendingAfterVpnGranted = null
        if (cont == null) return@registerForActivityResult
        if (android.net.VpnService.prepare(this) == null) {
            cont()
        } else {
            TunnelManager.cancelConnectingIfNeeded()
            Toast.makeText(this, "VPN-разрешение не выдано", Toast.LENGTH_SHORT).show()
        }
    }

    fun prepareVpnThen(onGranted: () -> Unit) {
        val vpnIntent = android.net.VpnService.prepare(this)
        if (vpnIntent != null) {
            pendingAfterVpnGranted = onGranted
            vpnPermissionLauncher.launch(vpnIntent)
        } else {
            onGranted()
        }
    }

    companion object {
        var activeActivities = 0
        var isForeground: Boolean
            get() = activeActivities > 0
            set(_) {}

        var currentActivity: MainActivity? = null
        val pendingFileUri = mutableStateOf<Uri?>(null)
        val pendingProfileLink = mutableStateOf<String?>(null)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        when (intent?.action) {
            AppShortcuts.ACTION_START_TUNNEL, AppShortcuts.ACTION_STOP_TUNNEL -> {
                val start = intent.action == AppShortcuts.ACTION_START_TUNNEL
                val label = if (start) R.string.shortcut_start_long else R.string.shortcut_stop_long
                android.app.AlertDialog.Builder(this)
                    .setMessage(label)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        if (start) startTunnelFromShortcut() else TunnelControl.stop(applicationContext)
                    }.show()
            }
            Intent.ACTION_VIEW -> {
                val uri = intent.data
                if (uri != null) {
                    val scheme = uri.scheme?.lowercase()
                    if (scheme in setOf("awg", "wireguard")) {
                        val parsed = AwgParser.parse(uri.toString())
                        if (parsed != null) {
                            val saved = AwgStore.upsertAndSelect(applicationContext, parsed)
                            AwgStore.setEngineMode(applicationContext, CrimsonEngineMode.AWG)
                            Toast.makeText(this, "Ключ «${saved.name}» добавлен", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(this, "Не удалось разобрать ссылку AmneziaWG", Toast.LENGTH_SHORT).show()
                        }
                    } else if (scheme in setOf("mrtt", "mrttsub")) {
                        pendingProfileLink.value = uri.toString()
                    } else {
                        pendingFileUri.value = uri
                    }
                }
            }
        }
    }

    private fun startTunnelFromShortcut() {
        if (TunnelManager.running.value || TunnelManager.isConnecting.value || AwgManager.running.value) return
        AwgStore.ensureLoaded(applicationContext)
        prepareVpnThen {
            if (AwgStore.engineMode.value == CrimsonEngineMode.AWG) {
                val p = AwgStore.activeProfile(applicationContext)
                if (p != null) {
                    AwgManager.start(applicationContext, p)
                    return@prepareVpnThen
                }
            }
            TunnelControl.startFromSavedSettings(applicationContext)
        }
    }

    override fun onStart() {
        super.onStart()
        activeActivities++
        currentActivity = this
        ManlCaptchaWebViewManager.checkAndShowPendingCaptcha(this)
        VkAuthWebViewManager.checkAndShowPendingAuth(this)
    }

    override fun onStop() {
        super.onStop()
        activeActivities--
        if (currentActivity == this) {
            currentActivity = null
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        checkAndRequestNotifications()
        handleIncomingIntent(intent)

        setContent {
            val settingsStore = remember { SettingsStore(this) }
            MRTTTheme {
                MainScreen(settingsStore = settingsStore)
            }
        }
    }

    private fun checkAndRequestNotifications() {
        NotificationHelper.ensureTunnelChannel(this)
        if (Build.VERSION.SDK_INT >= 33) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                checkAndRequestBattery()
            }
        } else {
            checkAndRequestBattery()
        }
    }

    fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun openNotificationSettings() {
        NotificationHelper.openAppNotificationSettings(this)
    }

    private fun checkAndRequestBattery() {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        val prefs = getSharedPreferences("mrtt_prompts", MODE_PRIVATE)
        if (!pm.isIgnoringBatteryOptimizations(packageName) && !prefs.getBoolean("battery_asked", false)) {
            prefs.edit().putBoolean("battery_asked", true).apply()
            runCatching {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:$packageName")
                }
                batteryLauncher.launch(intent)
            }
        }
    }
}

private object ScreenId {
    const val HOME = 0
    const val KEYS = 1
    const val ROUTING = 2
    const val SETTINGS = 3
    const val DIAGNOSTICS = 4
    const val ADVANCED_PROFILES = 5
    const val TRANSPORT = 6
}

private data class DrawerMenuItem(
    val id: Int,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
)

private val drawerItems = listOf(
    DrawerMenuItem(ScreenId.HOME, "Главная", "Подключение и режимы", Icons.Filled.Home),
    DrawerMenuItem(ScreenId.KEYS, "Ключи и серверы", "Финляндия и Обход БС", Icons.Filled.Key),
    DrawerMenuItem(ScreenId.ROUTING, "Приложения и сайты", "РФ-банки и исключения", Icons.Filled.AltRoute),
    DrawerMenuItem(ScreenId.SETTINGS, "Настройки", "Обновление, DNS, батарея", Icons.Filled.Settings),
    DrawerMenuItem(ScreenId.DIAGNOSTICS, "Диагностика и логи", "Проверка IP, пинга и журнал", Icons.Filled.Terminal),
)

@Composable
fun MainScreen(settingsStore: SettingsStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    var currentScreen by rememberSaveable { mutableIntStateOf(ScreenId.HOME) }
    var handledSettingsRequest by rememberSaveable { mutableLongStateOf(0L) }
    val screenStateHolder = rememberSaveableStateHolder()

    val openAppSettingsRequest by TunnelManager.openAppSettingsRequest.collectAsStateWithLifecycle()
    val transportState by settingsStore.transportScreenState.collectAsStateWithLifecycle<SettingsStore.TransportScreenState?>(null)
    val vkTeamsCreds by settingsStore.vkTeamsCreds.collectAsStateWithLifecycle(initialValue = true)
    val profilesStore = remember(context) { ProfilesStore(context) }
    val profileList by remember(profilesStore, settingsStore) {
        combine(profilesStore.profiles, profilesStore.groups, profilesStore.subscriptions, settingsStore.currentProfileId) {
            profiles, groups, subscriptions, active -> ProfileListState(profiles, groups, subscriptions, active)
        }
    }.collectAsStateWithLifecycle<ProfileListState?>(null)
    val hideProfileAddress by settingsStore.hideProfileAddress.collectAsStateWithLifecycle(initialValue = true)
    val currentTransport = transportState
    val transportDetails = if (currentTransport != null) {
        val (profileId, endpoint) = currentTransport
        rememberTransportDetails(profileId, endpoint)
    } else null

    val updateState by CrimsonUpdater.state.collectAsStateWithLifecycle()
    val hasUpdate = updateState is UpdateUiState.Available || updateState is UpdateUiState.ReadyToInstall
    val currentVersion = remember { "v${BuildConfig.VERSION_NAME.removePrefix("v")}" }

    BackHandler(enabled = drawerState.isOpen || currentScreen != ScreenId.HOME) {
        if (drawerState.isOpen) {
            scope.launch { drawerState.close() }
        } else if (currentScreen == ScreenId.ADVANCED_PROFILES) {
            currentScreen = ScreenId.KEYS
        } else if (currentScreen == ScreenId.TRANSPORT) {
            currentScreen = ScreenId.SETTINGS
        } else {
            currentScreen = ScreenId.HOME
        }
    }

    LaunchedEffect(currentScreen) {
        if (currentScreen == ScreenId.DIAGNOSTICS) TunnelManager.clearUnreadErrors()
    }

    LaunchedEffect(openAppSettingsRequest) {
        if (openAppSettingsRequest > handledSettingsRequest) {
            handledSettingsRequest = openAppSettingsRequest
            currentScreen = ScreenId.SETTINGS
        }
    }

    val pendingFileUri = MainActivity.pendingFileUri.value
    val pendingProfileLink = MainActivity.pendingProfileLink.value
    LaunchedEffect(pendingFileUri, pendingProfileLink) {
        if (pendingFileUri != null || pendingProfileLink != null) {
            currentScreen = ScreenId.ADVANCED_PROFILES
        }
    }

    var pendingQrText by remember { mutableStateOf<String?>(null) }
    val scanQr = rememberQrScanner { contents ->
        val parsedAwg = AwgParser.parse(contents)
        if (parsedAwg != null) {
            val saved = AwgStore.upsertAndSelect(context, parsedAwg)
            AwgStore.setEngineMode(context, CrimsonEngineMode.AWG)
            Toast.makeText(context, "Ключ «${saved.name}» добавлен по QR", Toast.LENGTH_SHORT).show()
            currentScreen = ScreenId.HOME
        } else {
            val parsedMrtt = LegacyMrttLink.importProfile(contents)
            if (parsedMrtt != null) {
                scope.launch {
                    profilesStore.saveProfile(parsedMrtt)
                    profilesStore.applyProfile(context, parsedMrtt.id)
                    AwgStore.setEngineMode(context, CrimsonEngineMode.MRTT)
                    Toast.makeText(context, "Ключ обхода «${parsedMrtt.name}» добавлен", Toast.LENGTH_SHORT).show()
                    currentScreen = ScreenId.HOME
                }
            } else {
                pendingQrText = contents
                currentScreen = ScreenId.ADVANCED_PROFILES
            }
        }
    }

    val screenTitle = when (currentScreen) {
        ScreenId.KEYS -> "Ключи и серверы"
        ScreenId.ROUTING -> "Приложения и сайты"
        ScreenId.SETTINGS -> "Настройки"
        ScreenId.DIAGNOSTICS -> "Диагностика и логи"
        ScreenId.ADVANCED_PROFILES -> "Импорт и подписки"
        ScreenId.TRANSPORT -> "Транспорт БС (VK / MAX)"
        else -> null
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            CrimsonDrawerSheet(
                version = currentVersion,
                currentScreen = currentScreen,
                hasUpdate = hasUpdate,
                onSelectScreen = { id ->
                    currentScreen = id
                    scope.launch { drawerState.close() }
                },
                onScanQr = {
                    scope.launch { drawerState.close() }
                    scanQr()
                },
                onOpenBot = {
                    scope.launch { drawerState.close() }
                    openExternalUrl(context, "https://t.me/fi_panel_42_bot")
                },
                onClose = { scope.launch { drawerState.close() } },
            )
        },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AppBackdrop(modifier = Modifier.matchParentSize())

            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onBackground,
                topBar = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (screenTitle != null) {
                            IconButton(
                                onClick = {
                                    currentScreen = when (currentScreen) {
                                        ScreenId.ADVANCED_PROFILES -> ScreenId.KEYS
                                        ScreenId.TRANSPORT -> ScreenId.SETTINGS
                                        else -> ScreenId.HOME
                                    }
                                }
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Назад",
                                    tint = MaterialTheme.colorScheme.onBackground,
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = screenTitle,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            CrimsonShieldLogo(size = 30.dp)
                            Spacer(Modifier.width(10.dp))
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "CRIMSON",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleLarge.copy(letterSpacing = 1.4.sp),
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = currentVersion,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Box {
                                Icon(
                                    Icons.Filled.Menu,
                                    contentDescription = "Меню",
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(26.dp),
                                )
                                if (hasUpdate) {
                                    Box(
                                        Modifier
                                            .align(Alignment.TopEnd)
                                            .size(8.dp)
                                            .background(MaterialTheme.colorScheme.primary, CircleShape)
                                    )
                                }
                            }
                        }
                    }
                },
            ) { padding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .consumeWindowInsets(padding)
                ) {
                    screenStateHolder.SaveableStateProvider(currentScreen) {
                        when (currentScreen) {
                            ScreenId.HOME -> ConnectionHome(
                                settingsStore = settingsStore,
                                openProfiles = { currentScreen = ScreenId.KEYS },
                                onConnectRequested = {},
                            )
                            ScreenId.KEYS -> CrimsonKeysScreen(
                                settingsStore = settingsStore,
                                profilesStore = profilesStore,
                                onScanQr = scanQr,
                                onOpenAdvancedProfiles = { currentScreen = ScreenId.ADVANCED_PROFILES },
                                onKeySelectedAndGoHome = { currentScreen = ScreenId.HOME },
                            )
                            ScreenId.ROUTING -> CrimsonRoutingScreen(settingsStore)
                            ScreenId.SETTINGS -> CrimsonSettingsScreen(
                                settingsStore = settingsStore,
                                onOpenTransport = { currentScreen = ScreenId.TRANSPORT },
                            )
                            ScreenId.DIAGNOSTICS -> CrimsonDiagnosticsScreen()
                            ScreenId.ADVANCED_PROFILES -> MrttProfiles(
                                state = profileList,
                                store = profilesStore,
                                hideAddress = hideProfileAddress,
                                scanQr = scanQr,
                                file = MainActivity.pendingFileUri.value,
                                onFileHandled = { MainActivity.pendingFileUri.value = null },
                                requestImport = false,
                                onImportHandled = {},
                                link = pendingProfileLink ?: pendingQrText,
                                onLinkHandled = {
                                    if (pendingProfileLink != null) MainActivity.pendingProfileLink.value = null
                                    else pendingQrText = null
                                },
                            )
                            ScreenId.TRANSPORT -> if (currentTransport != null && transportDetails != null) {
                                SettingsTab(settingsStore, currentTransport, transportDetails, vkTeamsCreds)
                            }
                        }
                    }
                }
            }
        }
    }

    SshHostConfirmation()
}

@Composable
private fun CrimsonDrawerSheet(
    version: String,
    currentScreen: Int,
    hasUpdate: Boolean,
    onSelectScreen: (Int) -> Unit,
    onScanQr: () -> Unit,
    onOpenBot: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    ModalDrawerSheet(
        drawerContainerColor = Color(0xFF0A0A0D),
        drawerContentColor = colors.onBackground,
        modifier = Modifier.width(300.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CrimsonShieldLogo(size = 34.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "CRIMSON",
                        style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 1.4.sp),
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Личный VPN · $version",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onClose, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Закрыть", tint = colors.onSurfaceVariant)
                }
            }

            Spacer(Modifier.height(18.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                drawerItems.forEach { item ->
                    val selected = currentScreen == item.id
                    DrawerRowTile(
                        icon = item.icon,
                        title = item.title,
                        subtitle = if (item.id == ScreenId.SETTINGS && hasUpdate) "Доступно обновление!" else item.subtitle,
                        selected = selected,
                        badgeDot = item.id == ScreenId.SETTINGS && hasUpdate,
                        onClick = { onSelectScreen(item.id) },
                    )
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.08f), modifier = Modifier.padding(vertical = 12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onOpenBot)
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Бот @fi_panel_42_bot",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onBackground,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        Icons.Filled.OpenInNew,
                        contentDescription = null,
                        tint = colors.secondary,
                        modifier = Modifier.size(16.dp),
                    )
                }

                Surface(
                    onClick = onScanQr,
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF1A1416),
                    modifier = Modifier
                        .size(44.dp)
                        .border(0.75.dp, colors.primary.copy(alpha = 0.35f), RoundedCornerShape(14.dp)),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.QrCodeScanner,
                            contentDescription = "Сканировать QR",
                            tint = colors.onBackground,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerRowTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    badgeDot: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) colors.primary.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (selected) colors.primary.copy(alpha = 0.28f) else Color(0xFF230E12))
                .border(
                    width = 0.75.dp,
                    color = if (selected) colors.primary.copy(alpha = 0.65f) else colors.primary.copy(alpha = 0.22f),
                    shape = RoundedCornerShape(12.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) Color.White else colors.secondary,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    color = colors.onBackground,
                )
                if (badgeDot) {
                    Spacer(Modifier.width(7.dp))
                    Box(Modifier.size(7.dp).background(colors.primary, CircleShape))
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = if (badgeDot) colors.secondary else colors.onSurfaceVariant,
            )
        }
    }
}

private fun openExternalUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
            }
        )
    }.onFailure {
        Toast.makeText(context, "Не удалось открыть ссылку", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun AppBackdrop(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val background = scheme.background
    val primary = scheme.primary
    Box(
        modifier
            .background(background)
            .drawWithCache {
                val shades = if (size.width > 0f) {
                    listOf(
                        Brush.radialGradient(
                            listOf(primary.copy(alpha = 0.14f), Color.Transparent),
                            androidx.compose.ui.geometry.Offset(size.width * 0.50f, size.height * 0.24f),
                            size.width * 0.88f,
                        ),
                        Brush.radialGradient(
                            listOf(primary.copy(alpha = 0.06f), Color.Transparent),
                            androidx.compose.ui.geometry.Offset(size.width * 0.85f, size.height * 0.88f),
                            size.width * 0.75f,
                        ),
                    )
                } else {
                    emptyList()
                }
                onDrawBehind { shades.forEach { drawRect(it) } }
            }
    )
}

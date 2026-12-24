package app.crimson.vpn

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
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Public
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
import app.crimson.vpn.ui.MrttProfiles
import app.crimson.vpn.ui.ProfileListState
import app.crimson.vpn.ui.SettingsTab
import app.crimson.vpn.ui.rememberQrScanner
import app.crimson.vpn.ui.rememberTransportDetails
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
        val pendingCrimsonLink = mutableStateOf<String?>(null)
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
                        if (start) startTunnelFromShortcut() else CrimsonController.disconnectAll(applicationContext)
                    }.show()
            }
            Intent.ACTION_VIEW -> {
                val uri = intent.data
                if (uri != null) {
                    val scheme = uri.scheme?.lowercase()
                    when (scheme) {
                        "crimson" -> pendingCrimsonLink.value = uri.toString()
                        "awg", "wireguard" -> {
                            val parsed = AwgParser.parse(uri.toString())
                            if (parsed != null) {
                                val saved = AwgStore.upsertAndSelect(applicationContext, parsed)
                                Toast.makeText(this, "Ключ «${saved.name}» добавлен", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(this, "Не удалось разобрать ссылку AmneziaWG", Toast.LENGTH_SHORT).show()
                            }
                        }
                        "mrtt", "mrttsub" -> pendingProfileLink.value = uri.toString()
                        else -> pendingFileUri.value = uri
                    }
                }
            }
        }
    }

    private fun startTunnelFromShortcut() {
        if (TunnelManager.running.value || TunnelManager.isConnecting.value || AwgManager.running.value) return
        prepareVpnThen {
            val loc = LocationStore.activeLocation(applicationContext)
            CrimsonController.connectLocation(applicationContext, loc, ProfilesStore(applicationContext))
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

        CrimsonPrefs.ensureLoaded(this)
        AwgStore.ensureLoaded(this)
        LocationStore.ensureLoaded(this)
        TrafficStatsStore.ensureLoaded(this)

        checkAndRequestNotifications()
        handleIncomingIntent(intent)

        setContent {
            val settingsStore = remember { CrimsonApplication.sharedSettings(this) }
            val themeId by CrimsonPrefs.themeId.collectAsStateWithLifecycle()
            val glassStyle by CrimsonPrefs.glassStyle.collectAsStateWithLifecycle()
            val glowLevel by CrimsonPrefs.glowLevel.collectAsStateWithLifecycle()
            val orbStyle by CrimsonPrefs.orbStyle.collectAsStateWithLifecycle()
            val ambientParticles by CrimsonPrefs.ambientParticles.collectAsStateWithLifecycle()
            val visual = remember(glassStyle, glowLevel, orbStyle, ambientParticles) {
                CrimsonVisualConfig(glassStyle, glowLevel, orbStyle, ambientParticles)
            }
            CrimsonTheme(themeId = themeId, visualConfig = visual) {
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
        val prefs = getSharedPreferences("crimson_prompts", MODE_PRIVATE)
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
    const val LOCATIONS = 1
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
    DrawerMenuItem(ScreenId.HOME, "Главная", "Мониторинг и подключение", Icons.Filled.Home),
    DrawerMenuItem(ScreenId.LOCATIONS, "Локации и ключи", "Серверы, AWG и Обход БС", Icons.Filled.Public),
    DrawerMenuItem(ScreenId.ROUTING, "Приложения и сайты", "Пресеты РФ-банков и исключения", Icons.Filled.AltRoute),
    DrawerMenuItem(ScreenId.SETTINGS, "Настройки", "Темы, Kill Switch, DNS, OTA", Icons.Filled.Settings),
    DrawerMenuItem(ScreenId.DIAGNOSTICS, "Диагностика и логи", "5-шаговый тест и журнал", Icons.Filled.Terminal),
)

@Composable
fun MainScreen(settingsStore: SettingsStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    var currentScreen by rememberSaveable { mutableIntStateOf(ScreenId.HOME) }
    var handledSettingsRequest by rememberSaveable { mutableLongStateOf(0L) }
    var showWhatsNew by remember { mutableStateOf(false) }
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

    // Показать «Что нового» при первом запуске после установки/обновления
    LaunchedEffect(Unit) {
        if (CrimsonPrefs.lastSeenChangelogVersion(context) < BuildConfig.VERSION_CODE) {
            showWhatsNew = true
        }
        // Автоподключение при запуске приложения (если включено в настройках)
        if (CrimsonPrefs.autoConnectOnLaunch.value &&
            !AwgManager.running.value && !TunnelManager.running.value &&
            android.net.VpnService.prepare(context) == null
        ) {
            val loc = LocationStore.activeLocation(context)
            if (loc.awgProfileId != null || loc.mrttProfileId != null) {
                CrimsonController.connectLocation(context, loc, profilesStore)
            }
        }
    }

    // Импорт crimson:// ссылки при открытии из Telegram
    val pendingCrimson = MainActivity.pendingCrimsonLink.value
    LaunchedEffect(pendingCrimson) {
        val link = pendingCrimson ?: return@LaunchedEffect
        MainActivity.pendingCrimsonLink.value = null
        val bundle = CrimsonLinkParser.parse(link)
        if (bundle != null) {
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
            currentScreen = ScreenId.HOME
        }
    }

    BackHandler(enabled = drawerState.isOpen || currentScreen != ScreenId.HOME) {
        if (drawerState.isOpen) {
            scope.launch { drawerState.close() }
        } else if (currentScreen == ScreenId.ADVANCED_PROFILES) {
            currentScreen = ScreenId.LOCATIONS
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
        val bundle = CrimsonLinkParser.parse(contents)
        if (bundle != null) {
            MainActivity.pendingCrimsonLink.value = contents
            return@rememberQrScanner
        }
        val parsedAwg = AwgParser.parse(contents)
        if (parsedAwg != null) {
            val saved = AwgStore.upsertAndSelect(context, parsedAwg)
            Toast.makeText(context, "Ключ «${saved.name}» добавлен по QR", Toast.LENGTH_SHORT).show()
            currentScreen = ScreenId.HOME
        } else {
            val parsedMrtt = LegacyMrttLink.importProfile(contents)
            if (parsedMrtt != null) {
                scope.launch {
                    profilesStore.saveProfile(parsedMrtt)
                    profilesStore.applyProfile(context, parsedMrtt.id)
                    Toast.makeText(context, "Ключ БС «${parsedMrtt.name}» добавлен", Toast.LENGTH_SHORT).show()
                    currentScreen = ScreenId.HOME
                }
            } else {
                pendingQrText = contents
                currentScreen = ScreenId.ADVANCED_PROFILES
            }
        }
    }

    val screenTitle = when (currentScreen) {
        ScreenId.LOCATIONS -> "Локации и ключи"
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
                                        ScreenId.ADVANCED_PROFILES -> ScreenId.LOCATIONS
                                        ScreenId.TRANSPORT -> ScreenId.SETTINGS
                                        else -> ScreenId.HOME
                                    }
                                }
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = MaterialTheme.colorScheme.onBackground)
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
                                    fontFamily = AppFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 21.sp,
                                    letterSpacing = 1.4.sp,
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
                                Icon(Icons.Filled.Menu, contentDescription = "Меню", tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(26.dp))
                                if (hasUpdate) {
                                    Box(Modifier.align(Alignment.TopEnd).size(8.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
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
                                openLocations = { currentScreen = ScreenId.LOCATIONS },
                                openDiagnostics = { currentScreen = ScreenId.DIAGNOSTICS },
                            )
                            ScreenId.LOCATIONS -> CrimsonLocationsScreen(
                                settingsStore = settingsStore,
                                profilesStore = profilesStore,
                                onScanQr = scanQr,
                                onOpenAdvancedProfiles = { currentScreen = ScreenId.ADVANCED_PROFILES },
                                onLocationChosen = { currentScreen = ScreenId.HOME },
                            )
                            ScreenId.ROUTING -> CrimsonRoutingScreen(settingsStore)
                            ScreenId.SETTINGS -> CrimsonSettingsScreen(
                                settingsStore = settingsStore,
                                onOpenTransport = { currentScreen = ScreenId.TRANSPORT },
                                onShowWhatsNew = { showWhatsNew = true },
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

    if (showWhatsNew) {
        val notes = remember { CrimsonUpdater.loadBundledReleaseNotes(context) }
        WhatsNewDialog(
            versionName = BuildConfig.VERSION_NAME,
            notes = notes,
            onClose = {
                CrimsonPrefs.markChangelogSeen(context, BuildConfig.VERSION_CODE)
                showWhatsNew = false
            },
        )
    }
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
        drawerContainerColor = colors.surfaceContainerLowest,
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
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CrimsonShieldLogo(size = 34.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "CRIMSON",
                        fontFamily = AppFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        letterSpacing = 1.2.sp,
                    )
                    Text("Личный VPN · $version", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
                IconButton(onClick = onClose, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Закрыть", tint = colors.onSurfaceVariant)
                }
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.6f))
            Spacer(Modifier.height(14.dp))

            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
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

            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.6f), modifier = Modifier.padding(vertical = 12.dp))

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
                    Text("Бот @fi_panel_42_bot", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Icon(Icons.Filled.OpenInNew, contentDescription = null, tint = colors.secondary, modifier = Modifier.size(16.dp))
                }
                Surface(
                    onClick = onScanQr,
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surfaceContainerHigh,
                    modifier = Modifier.size(44.dp).border(0.75.dp, colors.primary.copy(alpha = 0.35f), RoundedCornerShape(14.dp)),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.QrCodeScanner, contentDescription = "QR", tint = colors.onBackground, modifier = Modifier.size(20.dp))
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
                .background(if (selected) colors.primary.copy(alpha = 0.28f) else colors.secondaryContainer)
                .border(
                    width = 0.75.dp,
                    color = if (selected) colors.primary.copy(alpha = 0.65f) else colors.outlineVariant,
                    shape = RoundedCornerShape(12.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = if (selected) Color.White else colors.secondary, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp), fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold)
                if (badgeDot) {
                    Spacer(Modifier.width(7.dp))
                    Box(Modifier.size(7.dp).background(colors.primary, CircleShape))
                }
            }
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = if (badgeDot) colors.secondary else colors.onSurfaceVariant)
        }
    }
}

private fun openExternalUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply { addCategory(Intent.CATEGORY_BROWSABLE) })
    }.onFailure {
        Toast.makeText(context, "Не удалось открыть ссылку", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun AppBackdrop(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val visual = LocalCrimsonVisual.current
    val background = scheme.background
    val primary = scheme.primary
    val secondary = scheme.secondary
    val glow = visual.glowFactor
    val particles = visual.ambientParticles
    val isAmoled = background == Color.Black

    Box(
        modifier
            .background(background)
            .drawWithCache {
                val w = size.width
                val h = size.height
                val shades = if (w > 0f && glow > 0.01f && !isAmoled) {
                    listOf(
                        Brush.radialGradient(
                            listOf(primary.copy(alpha = (0.20f * glow).coerceAtMost(0.36f)), Color.Transparent),
                            androidx.compose.ui.geometry.Offset(w * 0.50f, h * 0.34f),
                            w * 0.92f,
                        ),
                        Brush.radialGradient(
                            listOf(secondary.copy(alpha = (0.09f * glow).coerceAtMost(0.18f)), Color.Transparent),
                            androidx.compose.ui.geometry.Offset(w * 0.85f, h * 0.86f),
                            w * 0.78f,
                        ),
                    )
                } else {
                    emptyList()
                }
                // Deterministic 0-FPS micro-starfield computed ONCE in drawWithCache
                val dots = if (particles && w > 0f && !isAmoled) {
                    List(22) { i ->
                        val fx = ((i * 73 + 19) % 100) / 100f
                        val fy = ((i * 41 + 11) % 72) / 100f
                        val rad = if (i % 4 == 0) 2.2f else 1.3f
                        val alpha = if (i % 3 == 0) 0.22f else 0.11f
                        Triple(androidx.compose.ui.geometry.Offset(w * fx, h * fy), rad, alpha)
                    }
                } else emptyList()

                onDrawBehind {
                    shades.forEach { drawRect(it) }
                    dots.forEach { (pt, r, a) ->
                        drawCircle(Color.White.copy(alpha = a), radius = r, center = pt)
                    }
                }
            }
    )
}

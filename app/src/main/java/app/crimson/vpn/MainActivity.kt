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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.cos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AltRoute
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.crimson.vpn.ui.MrttProfiles
import app.crimson.vpn.ui.ProfileListState
import app.crimson.vpn.ui.SettingsTab
import app.crimson.vpn.ui.mrttGlass
import app.crimson.vpn.ui.rememberQrScanner
import app.crimson.vpn.ui.rememberTransportDetails
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlin.math.sin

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
                        "crimson", "helios" -> pendingCrimsonLink.value = uri.toString()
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
            val amoledBlack by CrimsonPrefs.amoledBlack.collectAsStateWithLifecycle()
            val glassStyle by CrimsonPrefs.glassStyle.collectAsStateWithLifecycle()
            val glowLevel by CrimsonPrefs.glowLevel.collectAsStateWithLifecycle()
            val orbStyle by CrimsonPrefs.orbStyle.collectAsStateWithLifecycle()
            val bgStyle by CrimsonPrefs.bgStyle.collectAsStateWithLifecycle()
            val particleMode by CrimsonPrefs.particleMode.collectAsStateWithLifecycle()
            val particleType by CrimsonPrefs.particleType.collectAsStateWithLifecycle()
            val particleDensity by CrimsonPrefs.particleDensity.collectAsStateWithLifecycle()
            val particleSpeed by CrimsonPrefs.particleSpeed.collectAsStateWithLifecycle()

            val visual = remember(amoledBlack, glassStyle, glowLevel, orbStyle, bgStyle, particleMode, particleType, particleDensity, particleSpeed) {
                CrimsonVisualConfig(
                    amoledBlack = amoledBlack,
                    glassStyle = glassStyle,
                    glowLevel = glowLevel,
                    orbStyle = orbStyle,
                    bgStyle = bgStyle,
                    particleMode = particleMode,
                    particleType = particleType,
                    particleDensity = particleDensity,
                    particleSpeed = particleSpeed,
                )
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

@Composable
fun MainScreen(settingsStore: SettingsStore) {
    val context = LocalContext.current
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

    LaunchedEffect(Unit) {
        if (CrimsonPrefs.lastSeenChangelogVersion(context) < BuildConfig.VERSION_CODE) {
            showWhatsNew = true
        }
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

    BackHandler(enabled = currentScreen != ScreenId.HOME) {
        currentScreen = when (currentScreen) {
            ScreenId.ADVANCED_PROFILES -> ScreenId.LOCATIONS
            ScreenId.TRANSPORT -> ScreenId.SETTINGS
            else -> ScreenId.HOME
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
            pendingQrText = contents
            currentScreen = ScreenId.ADVANCED_PROFILES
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

    Box(modifier = Modifier.fillMaxSize()) {
        // Оптимизированный фон + движущиеся частицы (работают ТОЛЬКО на главном экране в RESUMED)
        AppBackdrop(
            animateParticles = currentScreen == ScreenId.HOME || currentScreen == ScreenId.SETTINGS,
            modifier = Modifier.matchParentSize(),
        )

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            topBar = {
                val ease = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                AnimatedContent(
                    targetState = screenTitle,
                    transitionSpec = {
                        (fadeIn(tween(240, easing = ease)) + slideInHorizontally(tween(260, easing = ease)) {
                            if (targetState != null) it / 8 else -it / 8
                        }) togetherWith (fadeOut(tween(170)))
                    },
                    label = "topbar_transition",
                ) { title ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (title != null) {
                            TopGlassAction(Icons.AutoMirrored.Filled.ArrowBack, "Назад") {
                                currentScreen = when (currentScreen) {
                                    ScreenId.ADVANCED_PROFILES -> ScreenId.LOCATIONS
                                    ScreenId.TRANSPORT -> ScreenId.SETTINGS
                                    else -> ScreenId.HOME
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            CrimsonShieldLogo(size = 28.dp)
                            Spacer(Modifier.width(10.dp))
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "HELIOS",
                                    fontFamily = AppFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 19.sp,
                                    letterSpacing = 2.2.sp,
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    text = currentVersion,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TopGlassAction(Icons.Filled.AltRoute, "Приложения и сайты") { currentScreen = ScreenId.ROUTING }
                                TopGlassAction(Icons.Filled.Terminal, "Диагностика") { currentScreen = ScreenId.DIAGNOSTICS }
                                TopGlassAction(Icons.Filled.Settings, "Настройки", badgeDot = hasUpdate) { currentScreen = ScreenId.SETTINGS }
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
                val smoothEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                AnimatedContent(
                    targetState = currentScreen,
                    transitionSpec = {
                        val enteringSub = targetState != ScreenId.HOME && initialState == ScreenId.HOME
                        val returningHome = targetState == ScreenId.HOME && initialState != ScreenId.HOME
                        when {
                            enteringSub -> (
                                slideInHorizontally(tween(300, easing = smoothEase)) { it / 4 } +
                                    scaleIn(tween(300, easing = smoothEase), initialScale = 0.96f) +
                                    fadeIn(tween(240, easing = smoothEase))
                                ) togetherWith (
                                slideOutHorizontally(tween(240, easing = smoothEase)) { -it / 10 } +
                                    scaleOut(tween(240, easing = smoothEase), targetScale = 0.97f) +
                                    fadeOut(tween(180))
                                )
                            returningHome -> (
                                slideInHorizontally(tween(280, easing = smoothEase)) { -it / 8 } +
                                    scaleIn(tween(280, easing = smoothEase), initialScale = 0.97f) +
                                    fadeIn(tween(220, easing = smoothEase))
                                ) togetherWith (
                                slideOutHorizontally(tween(260, easing = smoothEase)) { it / 4 } +
                                    scaleOut(tween(260, easing = smoothEase), targetScale = 0.96f) +
                                    fadeOut(tween(180))
                                )
                            else -> (
                                slideInHorizontally(tween(250, easing = smoothEase)) { it / 6 } +
                                    fadeIn(tween(200))
                                ) togetherWith fadeOut(tween(160))
                        }
                    },
                    label = "screen_transition",
                ) { screen ->
                screenStateHolder.SaveableStateProvider(screen) {
                    when (screen) {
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
private fun TopGlassAction(
    icon: ImageVector,
    description: String,
    badgeDot: Boolean = false,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(13.dp)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 1400f),
        label = "top_action_scale",
    )
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = shape,
        color = Color.Transparent,
        modifier = Modifier
            .size(38.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .mrttGlass(shape),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                modifier = Modifier.size(19.dp),
            )
            if (badgeDot) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(7.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                )
            }
        }
    }
}

/**
 * Оптимизированный фон (Чистый / Ореол / Сияние) с VSync частицами или снежинками (0 аллокаций в кадре).
 */
@Composable
private fun AppBackdrop(
    animateParticles: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val visual = LocalCrimsonVisual.current
    val reducedMotion by CrimsonPrefs.reducedMotion.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    val background = scheme.background
    val primary = scheme.primary
    val secondary = scheme.secondary
    val glow = visual.glowFactor
    val bgStyle = visual.bgStyle
    val count = visual.particleCount
    val speed = visual.particleVelocity
    val isSnow = visual.particleType == "snow"
    val moving = animateParticles && visual.particleMode == "moving" && !reducedMotion

    val seedsX = remember(count) { FloatArray(count) { i -> ((i * 73 + 17) % 98 + 1) / 100f } }
    val seedsY = remember(count) { FloatArray(count) { i -> ((i * 41 + 13) % 100) / 100f } }
    val radii = remember(count) { FloatArray(count) { i -> if (i % 5 == 0) 2.6f else if (i % 2 == 0) 1.8f else 1.25f } }
    val snowSizes = remember(count) { FloatArray(count) { i -> when (i % 4) { 0 -> 8.5f; 1 -> 5.8f; 2 -> 3.6f; else -> 2.1f } } }
    val alphas = remember(count) { FloatArray(count) { i -> if (i % 4 == 0) 0.28f else if (i % 2 == 0) 0.18f else 0.12f } }
    val rates = remember(count) { FloatArray(count) { i -> 0.52f + (i % 5) * 0.20f } }

    val phaseState = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(lifecycle, moving, speed) {
        if (!moving) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var lastNs = 0L
            while (true) {
                withFrameNanos { nowNs ->
                    if (lastNs != 0L) {
                        val dtSec = ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                        phaseState.floatValue = (phaseState.floatValue + dtSec * 0.075f * speed) % 1000f
                    }
                    lastNs = nowNs
                }
            }
        }
    }

    Box(
        modifier
            .background(background)
            .drawWithCache {
                val w = size.width
                val h = size.height
                val shades = if (w > 0f && glow > 0.01f && bgStyle != "clean") {
                    when (bgStyle) {
                        "aurora" -> listOf(
                            Brush.radialGradient(
                                listOf(primary.copy(alpha = (0.17f * glow).coerceAtMost(0.30f)), Color.Transparent),
                                Offset(w * 0.22f, h * 0.20f),
                                w * 0.90f,
                            ),
                            Brush.radialGradient(
                                listOf(secondary.copy(alpha = (0.12f * glow).coerceAtMost(0.22f)), Color.Transparent),
                                Offset(w * 0.82f, h * 0.56f),
                                w * 0.85f,
                            ),
                        )
                        else -> listOf(
                            Brush.radialGradient(
                                listOf(primary.copy(alpha = (0.15f * glow).coerceAtMost(0.28f)), Color.Transparent),
                                Offset(w * 0.50f, h * 0.32f),
                                w * 0.88f,
                            ),
                        )
                    }
                } else emptyList()

                onDrawBehind { shades.forEach { drawRect(it) } }
            }
    ) {
        if (visual.particleMode != "off") {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val t = phaseState.floatValue
                if (isSnow) {
                    val iceTint = Color(0xFFEAF4FF)
                    for (i in 0 until count) {
                        val fallY = (seedsY[i] + t * rates[i] * 0.42f) % 1f
                        val sway = sin((t * 4.2f * rates[i]) + i * 1.3f) * (0.022f + (i % 3) * 0.006f)
                        val x = ((seedsX[i] + sway + 1f) % 1f) * w
                        val y = fallY * h
                        val sz = snowSizes[i]
                        val a = (alphas[i] * 1.55f).coerceAtMost(0.55f)
                        if (sz >= 5.0f) {
                            // 6-лучевая кристаллическая снежинка с плавным вращением
                            val baseAngle = t * (1.2f + (i % 3) * 0.45f) * (if (i % 2 == 0) 1f else -1f) + i
                            val strokeW = (sz * 0.13f).coerceAtLeast(1.1f)
                            val col = iceTint.copy(alpha = a)
                            for (arm in 0 until 3) {
                                val ang = baseAngle + arm * 1.0471976f // 60 deg
                                val dx = cos(ang) * sz
                                val dy = sin(ang) * sz
                                drawLine(col, Offset(x - dx, y - dy), Offset(x + dx, y + dy), strokeWidth = strokeW, cap = StrokeCap.Round)
                            }
                            drawCircle(iceTint.copy(alpha = a * 0.32f), radius = sz * 1.35f, center = Offset(x, y))
                        } else {
                            // Мягкая дальняя снежинка (боке)
                            drawCircle(iceTint.copy(alpha = a * 0.85f), radius = sz, center = Offset(x, y))
                        }
                    }
                } else {
                    for (i in 0 until count) {
                        val yNorm = (seedsY[i] - t * rates[i] * 0.35f)
                        val wrappedY = ((yNorm % 1f) + 1f) % 1f
                        val driftX = sin((t * 6.28f * rates[i]) + i) * 0.018f
                        val x = ((seedsX[i] + driftX).coerceIn(0.01f, 0.99f)) * w
                        val y = wrappedY * h
                        val col = if (i % 6 == 0) primary.copy(alpha = alphas[i] * 1.15f) else Color.White.copy(alpha = alphas[i])
                        drawCircle(color = col, radius = radii[i], center = Offset(x, y))
                    }
                }
            }
        }
    }
}

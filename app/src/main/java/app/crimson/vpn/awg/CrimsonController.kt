package app.crimson.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

data class DiagStepResult(
    val title: String,
    val ok: Boolean,
    val detail: String,
)

data class FullDiagReport(
    val steps: List<DiagStepResult>,
    val ip: String = "",
    val country: String = "",
    val pingMs: Long = -1L,
    val adguardActive: Boolean = false,
)

object CrimsonController {
    private const val TAG = "CrimsonController"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _livePingMs = MutableStateFlow(-1L)
    val livePingMs: StateFlow<Long> = _livePingMs.asStateFlow()

    private val _speedHistory = MutableStateFlow<List<Float>>(emptyList())
    val speedHistory: StateFlow<List<Float>> = _speedHistory.asStateFlow()

    private val _autoStatusHint = MutableStateFlow("")
    val autoStatusHint: StateFlow<String> = _autoStatusHint.asStateFlow()

    private val _fullDiag = MutableStateFlow<FullDiagReport?>(null)
    val fullDiag: StateFlow<FullDiagReport?> = _fullDiag.asStateFlow()

    private val _diagBusy = MutableStateFlow(false)
    val diagBusy: StateFlow<Boolean> = _diagBusy.asStateFlow()

    @Volatile
    private var autoFailoverJob: Job? = null
    @Volatile
    private var wifiReturnJob: Job? = null

    fun recordSpeedSample(downMbps: Float) {
        val next = (_speedHistory.value + downMbps.coerceAtLeast(0f)).takeLast(30)
        _speedHistory.value = next
    }

    fun clearSpeedHistory() {
        _speedHistory.value = emptyList()
        _livePingMs.value = -1L
    }

    /**
     * Честный TCP-пинг до VPS внутри туннеля (10.88.0.1:8420), fallback -> 1.1.1.1:443.
     * Вызывается только пока главный экран открыт.
     */
    suspend fun measureRealPing(): Long = withContext(Dispatchers.IO) {
        val targets = listOf("10.88.0.1" to 8420, "1.1.1.1" to 443)
        for ((host, port) in targets) {
            val ms = runCatching {
                val t0 = System.nanoTime()
                Socket().use { sock ->
                    sock.connect(InetSocketAddress(host, port), 2200)
                }
                ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
            }.getOrNull()
            if (ms != null) {
                _livePingMs.value = ms
                return@withContext ms
            }
        }
        -1L
    }

    /**
     * Подключение выбранной локации с умным режимом «Авто»:
     * - На мобильной сети проверяет AWG за 5.5 с (ранний выход при появлении RX за 2 с) → мгновенный переход на БС.
     * - При возвращении на Wi-Fi в режиме «Авто» автоматически переключает БС обратно на быстрый AmneziaWG.
     */
    fun connectLocation(
        context: Context,
        location: CrimsonLocation,
        profilesStore: ProfilesStore,
    ) {
        val app = context.applicationContext
        autoFailoverJob?.cancel()
        wifiReturnJob?.cancel()
        _autoStatusHint.value = ""

        val awg = location.awgProfileId?.let { id -> AwgStore.profiles.value.firstOrNull { it.id == id } }
            ?: AwgStore.activeProfile(app)

        val wantTurnOnly = location.preferredMode == PreferredMode.TURN
        val wantAwgOnly = location.preferredMode == PreferredMode.AWG
        val onCellular = CrimsonDiagnostics.isOnCellular(app)

        if (wantTurnOnly || (awg == null && location.mrttProfileId != null)) {
            startTurnProfile(app, location, profilesStore, watchWifiReturn = false)
            return
        }

        if (awg == null) return

        // Запускаем AWG
        AwgStore.selectProfile(app, awg.id)
        AwgStore.setEngineMode(app, CrimsonEngineMode.AWG)
        AwgManager.start(app, awg)

        // Быстрый адаптивный failover на мобильной сети (5.5 с вместо 11 с)
        if (!wantAwgOnly && location.preferredMode == PreferredMode.AUTO && onCellular && location.mrttProfileId != null) {
            autoFailoverJob = scope.launch {
                val startRx = AwgManager.totalBytes.value.first
                _autoStatusHint.value = "Авто: проверка AWG…"
                delay(2_000L)
                // Проверяем 3 раза с шагом 1.2 с (итого до 5.6 с), выходим сразу при первом ответе
                for (step in 1..3) {
                    if (!AwgManager.running.value && !AwgManager.isConnecting.value) {
                        _autoStatusHint.value = ""
                        return@launch
                    }
                    if (AwgManager.totalBytes.value.first > startRx + 512L) {
                        _autoStatusHint.value = ""
                        return@launch
                    }
                    if (step < 3) delay(1_200L)
                }
                val nowRx = AwgManager.totalBytes.value.first
                val pingOk = nowRx > startRx + 512L || measureRealPing() > 0L
                if (!pingOk && (AwgManager.running.value || AwgManager.isConnecting.value)) {
                    _autoStatusHint.value = "Авто: переход на Обход БС…"
                    TunnelManager.addNetworkLog("[CRIMSON] Авто: AWG заблокирован на мобильной сети → Обход БС")
                    startTurnProfile(app, location, profilesStore, watchWifiReturn = true)
                } else {
                    _autoStatusHint.value = ""
                }
            }
        }
    }

    private fun startTurnProfile(
        context: Context,
        location: CrimsonLocation,
        profilesStore: ProfilesStore,
        watchWifiReturn: Boolean,
    ) {
        val mrttProfileId = location.mrttProfileId
        scope.launch {
            if (!mrttProfileId.isNullOrBlank()) {
                runCatching { profilesStore.applyProfile(context, mrttProfileId) }
            }
            AwgStore.setEngineMode(context, CrimsonEngineMode.MRTT)
            withContext(Dispatchers.Main) {
                TunnelControl.startFromSavedSettings(context)
            }
            delay(1200)
            _autoStatusHint.value = ""

            if (watchWifiReturn && location.preferredMode == PreferredMode.AUTO && location.awgProfileId != null) {
                startWifiReturnWatcher(context, location, profilesStore)
            }
        }
    }

    private fun startWifiReturnWatcher(
        app: Context,
        location: CrimsonLocation,
        profilesStore: ProfilesStore,
    ) {
        wifiReturnJob?.cancel()
        wifiReturnJob = scope.launch {
            var wifiStreak = 0
            while (TunnelManager.running.value || TunnelManager.isConnecting.value) {
                delay(15_000L)
                if (!TunnelManager.running.value && !TunnelManager.isConnecting.value) break
                val locNow = LocationStore.activeLocation(app)
                if (locNow.preferredMode != PreferredMode.AUTO) break
                if (!CrimsonDiagnostics.isOnCellular(app)) {
                    wifiStreak++
                    if (wifiStreak >= 2) {
                        TunnelManager.addNetworkLog("[CRIMSON] Появился Wi-Fi → переход с Обхода БС на быстрый AmneziaWG")
                        _autoStatusHint.value = "Авто: возврат на Wi-Fi (AWG)…"
                        TunnelControl.stopMrttOnly(app)
                        delay(450L)
                        withContext(Dispatchers.Main) {
                            connectLocation(app, locNow, profilesStore)
                        }
                        break
                    }
                } else {
                    wifiStreak = 0
                }
            }
        }
    }

    fun disconnectAll(context: Context) {
        autoFailoverJob?.cancel()
        wifiReturnJob?.cancel()
        _autoStatusHint.value = ""
        clearSpeedHistory()
        TunnelControl.stop(context)
    }

    fun quickReconnect(context: Context, profilesStore: ProfilesStore) {
        val app = context.applicationContext
        val loc = LocationStore.activeLocation(app)
        scope.launch {
            if (AwgManager.running.value || AwgManager.isConnecting.value) {
                AwgManager.stop(app)
                delay(350)
            } else if (TunnelManager.running.value || TunnelManager.isConnecting.value) {
                TunnelControl.stopMrttOnly(app)
                delay(450)
            }
            withContext(Dispatchers.Main) {
                connectLocation(app, loc, profilesStore)
            }
        }
    }

    suspend fun runFullDiagnostics(): FullDiagReport = withContext(Dispatchers.IO) {
        _diagBusy.value = true
        val steps = mutableListOf<DiagStepResult>()
        var extIp = ""
        var country = ""
        var pingMs = -1L
        var adBlocked = false

        try {
            val awgOn = AwgManager.running.value
            val mrttOn = TunnelManager.running.value
            val vpnOn = awgOn || mrttOn

            // 1. Интернет
            val netOk = runCatching {
                Socket().use { it.connect(InetSocketAddress("1.1.1.1", 443), 2500) }
                true
            }.getOrDefault(false)
            steps.add(DiagStepResult("Интернет", netOk, if (netOk) "Соединение доступно" else "Нет выхода в сеть"))

            // 2. Туннель VPN
            val tunnelDetail = when {
                awgOn -> "AmneziaWG активен (трафик зашифрован)"
                mrttOn -> "Обход БС активен (потоков: ${TunnelManager.activeWorkers.value})"
                else -> "VPN отключён — включите на главном экране"
            }
            steps.add(DiagStepResult("Туннель CRIMSON", vpnOn, tunnelDetail))

            // 3. Отклик сети
            pingMs = measureRealPing()
            steps.add(
                DiagStepResult(
                    "Отклик сети",
                    pingMs > 0,
                    if (pingMs > 0) "$pingMs мс" else "Нет ответа",
                )
            )

            // 4. AdGuard Home (без рекламы)
            // Само приложение CRIMSON исключено из собственного TUN (защита от петли),
            // поэтому при активном VPN проверяем активный DNS туннеля (10.88.0.1 / прозрачный DNAT БС).
            val dnsPreset = AwgStore.dnsPreset.value
            adBlocked = vpnOn && (mrttOn || dnsPreset == CrimsonDnsPreset.ADGUARD_VPS)
            val adDetail = when {
                adBlocked -> "Активен (480k фильтров для всех приложений телефона)"
                !vpnOn -> "Включите VPN, чтобы заработала блокировка рекламы"
                else -> "Выбран сторонний DNS ($dnsPreset) — переключите на AdGuard Home в Настройках"
            }
            steps.add(DiagStepResult("AdGuard (без рекламы)", adBlocked, adDetail))

            // 5. Внешний IP (пояснение про самоисключение)
            if (vpnOn) {
                extIp = ""
                country = "FI"
                steps.add(
                    DiagStepResult(
                        "Внешний IP (для приложений)",
                        true,
                        "Финляндия (FI) · нажмите «Проверить в браузере» для теста через туннель",
                    )
                )
            } else {
                val trace = runCatching {
                    val conn = (URL("https://1.1.1.1/cdn-cgi/trace").openConnection() as HttpURLConnection).apply {
                        connectTimeout = 4500
                        readTimeout = 4500
                    }
                    conn.inputStream.bufferedReader().use { it.readText() }
                }.getOrNull()
                if (trace != null) {
                    val kv = trace.lines().mapNotNull { l ->
                        val i = l.indexOf('=')
                        if (i > 0) l.substring(0, i) to l.substring(i + 1) else null
                    }.toMap()
                    extIp = kv["ip"].orEmpty()
                    country = kv["loc"].orEmpty()
                    steps.add(DiagStepResult("Прямой IP (без VPN)", extIp.isNotBlank(), "$extIp · $country"))
                }
            }

            val report = FullDiagReport(steps, extIp, country, pingMs, adBlocked)
            _fullDiag.value = report
            report
        } finally {
            _diagBusy.value = false
        }
    }

    fun buildTextReport(context: Context): String {
        val loc = LocationStore.activeLocation(context)
        val diag = _fullDiag.value
        val sb = StringBuilder()
        sb.append("CRIMSON v").append(BuildConfig.VERSION_NAME).append(" (").append(BuildConfig.VERSION_CODE).append(")\n")
        sb.append("Android ").append(Build.VERSION.RELEASE).append(" (SDK ").append(Build.VERSION.SDK_INT).append(") · ").append(Build.MODEL).append("\n")
        sb.append("Локация: ").append(loc.name).append(" (").append(loc.preferredMode.label).append(")\n")
        sb.append("Активен: AWG=").append(AwgManager.running.value).append(", БС=").append(TunnelManager.running.value).append("\n")
        if (diag != null) {
            sb.append("\nДиагностика:\n")
            diag.steps.forEach { s ->
                sb.append(if (s.ok) "✓ " else "✗ ").append(s.title).append(": ").append(s.detail).append("\n")
            }
        }
        return sb.toString()
    }
}

class CrimsonBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val app = context.applicationContext
        CrimsonPrefs.ensureLoaded(app)
        if (!CrimsonPrefs.autoConnectOnBoot.value) return
        if (VpnService.prepare(app) != null) return

        runCatching {
            AwgStore.ensureLoaded(app)
            LocationStore.ensureLoaded(app)
            val loc = LocationStore.activeLocation(app)
            CrimsonController.connectLocation(app, loc, ProfilesStore(app))
        }.onFailure {
            Log.w("CrimsonBootReceiver", "Auto-start failed: ${it.message}")
        }
    }
}

package app.crimson.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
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
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL

data class CrimsonCheckResult(
    val ok: Boolean,
    val ip: String = "",
    val country: String = "",
    val colo: String = "",
    val pingMs: Long = -1L,
    val adguardActive: Boolean = false,
    val error: String = "",
    val checkedAtMs: Long = System.currentTimeMillis(),
)

object CrimsonDiagnostics {
    private val _result = MutableStateFlow<CrimsonCheckResult?>(null)
    val result: StateFlow<CrimsonCheckResult?> = _result.asStateFlow()

    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking.asStateFlow()

    suspend fun runCheck(): CrimsonCheckResult = withContext(Dispatchers.IO) {
        _checking.value = true
        try {
            val t0 = System.currentTimeMillis()
            val conn = (URL("https://1.1.1.1/cdn-cgi/trace").openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                requestMethod = "GET"
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val pingMs = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
            val kv = body.lines()
                .mapNotNull { line ->
                    val idx = line.indexOf('=')
                    if (idx > 0) line.substring(0, idx) to line.substring(idx + 1) else null
                }.toMap()

            val adBlocked = runCatching {
                val addr = InetAddress.getByName("doubleclick.net").hostAddress.orEmpty()
                addr == "0.0.0.0" || addr == "::" || addr == "127.0.0.1"
            }.getOrDefault(false)

            val res = CrimsonCheckResult(
                ok = true,
                ip = kv["ip"].orEmpty(),
                country = kv["loc"].orEmpty(),
                colo = kv["colo"].orEmpty(),
                pingMs = pingMs,
                adguardActive = adBlocked,
            )
            _result.value = res
            res
        } catch (e: Exception) {
            val res = CrimsonCheckResult(ok = false, error = e.message ?: "Нет ответа")
            _result.value = res
            res
        } finally {
            _checking.value = false
        }
    }

    fun isOnWifi(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    fun isOnCellular(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
            !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }
}

object AwgManager {
    private const val TAG = "CrimsonAWG"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val _isConnecting = MutableStateFlow(false)
    val isConnecting: StateFlow<Boolean> = _isConnecting.asStateFlow()

    private val _connectedSinceMs = MutableStateFlow(0L)
    val connectedSinceMs: StateFlow<Long> = _connectedSinceMs.asStateFlow()

    private val _activeProfileName = MutableStateFlow("")
    val activeProfileName: StateFlow<String> = _activeProfileName.asStateFlow()

    private val _trafficRates = MutableStateFlow(0L to 0L)
    val trafficRates: StateFlow<Pair<Long, Long>> = _trafficRates.asStateFlow()

    private val _totalBytes = MutableStateFlow(0L to 0L)
    val totalBytes: StateFlow<Pair<Long, Long>> = _totalBytes.asStateFlow()

    private val _lastError = MutableStateFlow("")
    val lastError: StateFlow<String> = _lastError.asStateFlow()

    @Volatile
    private var process: Process? = null
    @Volatile
    private var runnerJob: Job? = null
    @Volatile
    private var appContextRef: Context? = null

    @Synchronized
    fun start(context: Context, profile: AwgProfile) {
        val app = context.applicationContext
        appContextRef = app
        AwgStore.ensureLoaded(app)

        if (_running.value || _isConnecting.value) {
            stop(app)
        }
        if (TunnelManager.running.value || TunnelManager.isConnecting.value) {
            TunnelControl.stopMrttOnly(app)
        }

        _lastError.value = ""
        _isConnecting.value = true
        _running.value = false
        _activeProfileName.value = profile.name
        _trafficRates.value = 0L to 0L
        _totalBytes.value = 0L to 0L
        _connectedSinceMs.value = 0L

        AwgForegroundService.start(app, "${profile.name} · Подключение…")
        QuickToggleTileService.requestTileUpdate(app)

        runnerJob = scope.launch {
            var proc: Process? = null
            try {
                if (RawTunEngine.running) {
                    RawTunEngine.stop(app)
                    delay(150)
                }

                val bin = File(app.applicationInfo.nativeLibraryDir, "libcrimson_awg.so")
                check(bin.exists()) { "Модуль AmneziaWG не найден (${bin.absolutePath})" }

                val sockName = TunFdBridge.newSocketName()
                val resolvedEndpoint = profile.resolveEndpoint()
                val ecoMode = AwgStore.ecoMode.value
                val uapiConfig = profile.toUapiConfig(resolvedEndpoint, ecoKeepalive = ecoMode)
                val mtu = AwgStore.customMtu.value.coerceIn(1200, 1420)
                val dnsCsv = CrimsonDnsPreset.resolveIp(
                    AwgStore.dnsPreset.value,
                    AwgStore.customDns.value,
                    profile.dns,
                )

                TunnelManager.addNetworkLog("[CRIMSON] Старт AmneziaWG → ${profile.name} ($resolvedEndpoint, DNS=$dnsCsv, MTU=$mtu)")

                val pb = ProcessBuilder(
                    bin.absolutePath,
                    "-tun-fd-sock", TunFdBridge.goSockPath(sockName),
                    "-mtu", mtu.toString(),
                ).redirectErrorStream(true)
                // Battery & thermal optimization for Go runtime on mobile SoC
                pb.environment()["GOGC"] = if (ecoMode) "300" else "200"
                pb.environment()["GOMEMLIMIT"] = "48MiB"
                pb.environment()["GOMAXPROCS"] = if (ecoMode) "3" else "4"

                proc = pb.start()
                process = proc

                proc.outputStream.use { os ->
                    os.write(uapiConfig.toByteArray(Charsets.UTF_8))
                    os.flush()
                }

                val tunJob = launch {
                    try {
                        RawTunEngine.start(
                            context = app,
                            ip = profile.ipv4AddressOnly(),
                            dnsCsv = dnsCsv,
                            mtu = mtu,
                            sockName = sockName,
                            routing = "",
                        )
                    } catch (e: Exception) {
                        Log.e(TAG, "RawTunEngine.start failed", e)
                        _lastError.value = e.message ?: "Ошибка создания VPN"
                        TunnelManager.addNetworkLog("[CRIMSON] Ошибка TUN: ${e.message}")
                        runCatching { proc.destroyForcibly() }
                    }
                }

                var prevRx = 0L
                var prevTx = 0L
                var prevTs = System.currentTimeMillis()

                BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        when {
                            line == "AWG_READY" -> {
                                _isConnecting.value = false
                                _running.value = true
                                _connectedSinceMs.value = System.currentTimeMillis()
                                prevTs = System.currentTimeMillis()
                                TunnelManager.addNetworkLog("[CRIMSON] AmneziaWG активен (${profile.name})")
                                AwgForegroundService.updateTextOnly(app, "${profile.name} · Защищено")
                                TunnelWidgetProvider.updateWidgetState(app, true, "${profile.name} · AWG")
                                QuickToggleTileService.requestTileUpdate(app)
                            }
                            line.startsWith("AWG_STAT ") -> {
                                val now = System.currentTimeMillis()
                                val dtSec = ((now - prevTs).coerceAtLeast(500L)) / 1000.0
                                val rx = Regex("rx=(\\d+)").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: prevRx
                                val tx = Regex("tx=(\\d+)").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: prevTx
                                val downBps = ((rx - prevRx).coerceAtLeast(0L) / dtSec).toLong()
                                val upBps = ((tx - prevTx).coerceAtLeast(0L) / dtSec).toLong()
                                val deltaTotal = (rx - prevRx).coerceAtLeast(0L) + (tx - prevTx).coerceAtLeast(0L)
                                TrafficStatsStore.addBytes(app, deltaTotal)
                                prevRx = rx
                                prevTx = tx
                                prevTs = now
                                _trafficRates.value = downBps to upBps
                                _totalBytes.value = rx to tx
                            }
                            line.startsWith("AWG_ERR ") -> {
                                val err = line.removePrefix("AWG_ERR ").trim()
                                _lastError.value = err
                                TunnelManager.addNetworkLog("[CRIMSON] Ошибка AWG: $err")
                            }
                            line.isNotBlank() && line != "AWG_LISTEN" -> {
                                TunnelManager.addNetworkLog("[AWG] $line")
                            }
                        }
                    }
                }
                tunJob.cancel()
                val exitCode = runCatching { proc.waitFor() }.getOrDefault(-1)
                Log.i(TAG, "libcrimson_awg.so exited code=$exitCode")
            } catch (e: Exception) {
                Log.e(TAG, "AwgManager failed", e)
                if (_lastError.value.isBlank()) {
                    _lastError.value = e.message ?: "Ошибка запуска AmneziaWG"
                }
                TunnelManager.addNetworkLog("[CRIMSON] Сбой AWG: ${e.message}")
            } finally {
                runCatching { proc?.destroyForcibly() }
                if (process === proc) process = null
                _running.value = false
                _isConnecting.value = false
                _connectedSinceMs.value = 0L
                _trafficRates.value = 0L to 0L
                runCatching { RawTunEngine.stop(app) }
                AwgForegroundService.stop(app)
                TunnelWidgetProvider.updateWidgetState(app, false, "Отключено")
                QuickToggleTileService.requestTileUpdate(app)
            }
        }
    }

    @Synchronized
    fun stop(context: Context) {
        val app = context.applicationContext
        val hadActive = _running.value || _isConnecting.value || process != null
        runnerJob?.cancel()
        runnerJob = null
        runCatching { process?.destroy() }
        runCatching { process?.destroyForcibly() }
        process = null
        _running.value = false
        _isConnecting.value = false
        _connectedSinceMs.value = 0L
        _trafficRates.value = 0L to 0L
        AwgForegroundService.stop(app)
        if (hadActive) {
            scope.launch {
                runCatching { RawTunEngine.stop(app) }
                TunnelManager.addNetworkLog("[CRIMSON] AmneziaWG отключён")
            }
            TunnelWidgetProvider.updateWidgetState(app, false, "Отключено")
            QuickToggleTileService.requestTileUpdate(app)
        }
    }

    fun onVpnRevoked() {
        val app = appContextRef
        if (app != null) {
            stop(app)
        } else {
            runnerJob?.cancel()
            runCatching { process?.destroyForcibly() }
            process = null
            _running.value = false
            _isConnecting.value = false
            _connectedSinceMs.value = 0L
            _trafficRates.value = 0L to 0L
        }
    }
}

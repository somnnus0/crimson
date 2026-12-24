package com.mrtt.client

import android.content.Context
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
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.Locale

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

    fun start(context: Context, profile: AwgProfile) {
        val app = context.applicationContext
        appContextRef = app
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

        AwgForegroundService.startOrUpdate(app, "${profile.name} · Подключение…", update = false)
        QuickToggleTileService.requestTileUpdate(app)

        runnerJob = scope.launch {
            var proc: Process? = null
            try {
                // Подождём чуть-чуть, если MRTT освобождал TUN
                if (RawTunEngine.running) {
                    RawTunEngine.stop(app)
                    delay(150)
                }

                val bin = File(app.applicationInfo.nativeLibraryDir, "libcrimson_awg.so")
                check(bin.exists()) { "Модуль AmneziaWG не найден (${bin.absolutePath})" }

                val sockName = TunFdBridge.newSocketName()
                val resolvedEndpoint = profile.resolveEndpoint()
                val uapiConfig = profile.toUapiConfig(resolvedEndpoint)
                val mtu = profile.mtu.coerceIn(1200, 1500)

                TunnelManager.addNetworkLog("[CRIMSON] Старт AmneziaWG → ${profile.name} ($resolvedEndpoint)")

                proc = ProcessBuilder(
                    bin.absolutePath,
                    "-tun-fd-sock", TunFdBridge.goSockPath(sockName),
                    "-mtu", mtu.toString(),
                ).redirectErrorStream(true).start()
                process = proc

                // Отправляем UAPI-конфиг через stdin
                proc.outputStream.use { os ->
                    os.write(uapiConfig.toByteArray(Charsets.UTF_8))
                    os.flush()
                }

                // Поднимаем Android TUN и передаём fd в libcrimson_awg.so
                val tunJob = launch {
                    try {
                        RawTunEngine.start(
                            context = app,
                            ip = profile.ipv4AddressOnly(),
                            dnsCsv = profile.dns.ifBlank { "1.1.1.1" },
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
                var lastNotifAt = 0L

                BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        when {
                            line == "AWG_READY" -> {
                                _isConnecting.value = false
                                _running.value = true
                                _connectedSinceMs.value = System.currentTimeMillis()
                                TunnelManager.addNetworkLog("[CRIMSON] AmneziaWG подключён (${profile.name})")
                                AwgForegroundService.startOrUpdate(app, "${profile.name} · Подключено", update = true)
                                TunnelWidgetProvider.updateWidgetState(app, true, "${profile.name} · AWG")
                                QuickToggleTileService.requestTileUpdate(app)
                            }
                            line.startsWith("AWG_STAT ") -> {
                                val rx = Regex("rx=(\\d+)").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: prevRx
                                val tx = Regex("tx=(\\d+)").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: prevTx
                                val dRx = (rx - prevRx).coerceAtLeast(0L)
                                val dTx = (tx - prevTx).coerceAtLeast(0L)
                                prevRx = rx
                                prevTx = tx
                                _trafficRates.value = dRx to dTx
                                _totalBytes.value = rx to tx
                                val now = System.currentTimeMillis()
                                if (now - lastNotifAt >= 3000L) {
                                    lastNotifAt = now
                                    val downMbps = dRx * 0.000008
                                    val upMbps = dTx * 0.000008
                                    val notifText = String.format(
                                        Locale.getDefault(),
                                        "%s · ↓ %.1f ↑ %.1f Мбит/с",
                                        profile.name, downMbps, upMbps,
                                    )
                                    AwgForegroundService.startOrUpdate(app, notifText, update = true)
                                }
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

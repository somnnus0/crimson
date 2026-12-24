package com.mrtt.client

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class CrimsonUpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val sizeBytes: Long,
    val changelog: String,
)

sealed class UpdateUiState {
    data object Idle : UpdateUiState()
    data object Checking : UpdateUiState()
    data class UpToDate(val currentVersion: String) : UpdateUiState()
    data class Available(val info: CrimsonUpdateInfo) : UpdateUiState()
    data class Downloading(val info: CrimsonUpdateInfo, val progress: Float) : UpdateUiState()
    data class ReadyToInstall(val info: CrimsonUpdateInfo, val apkFile: File) : UpdateUiState()
    data class Error(val message: String) : UpdateUiState()
}

/**
 * Private VPN-only in-app OTA updater for CRIMSON.
 * Connects strictly to 10.88.0.1:8420 inside the user's Finland VPS tunnel.
 */
object CrimsonUpdater {
    private const val VERSION_URL = "http://10.88.0.1:8420/version.json"

    private val _state = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    @Volatile
    private var lastAutoCheckAt = 0L

    suspend fun checkForUpdate(silent: Boolean = false): UpdateUiState = withContext(Dispatchers.IO) {
        if (silent) {
            val now = System.currentTimeMillis()
            if (now - lastAutoCheckAt < 30 * 60 * 1000L) return@withContext _state.value
            lastAutoCheckAt = now
        } else {
            _state.value = UpdateUiState.Checking
        }

        try {
            val conn = (URL(VERSION_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4500
                readTimeout = 4500
                requestMethod = "GET"
                useCaches = false
            }
            val code = conn.responseCode
            if (code != 200) {
                throw IllegalStateException("Сервер обновлений вернул HTTP $code")
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(body)
            val remoteCode = json.getInt("versionCode")
            val remoteName = json.getString("versionName")
            val apkUrl = json.optString("apkUrl", "http://10.88.0.1:8420/CRIMSON-latest.apk")
            val sha256 = json.optString("sha256", "").trim().lowercase()
            val sizeBytes = json.optLong("sizeBytes", 0L)
            val changelog = json.optString("changelog", "")

            val next = if (remoteCode > BuildConfig.VERSION_CODE) {
                UpdateUiState.Available(
                    CrimsonUpdateInfo(
                        versionCode = remoteCode,
                        versionName = remoteName,
                        apkUrl = apkUrl,
                        sha256 = sha256,
                        sizeBytes = sizeBytes,
                        changelog = changelog,
                    )
                )
            } else {
                if (silent) UpdateUiState.Idle else UpdateUiState.UpToDate(BuildConfig.VERSION_NAME)
            }
            _state.value = next
            next
        } catch (e: Exception) {
            if (!silent) {
                val vpnOn = AwgManager.running.value || TunnelManager.running.value
                val msg = if (!vpnOn) {
                    "Включите VPN, чтобы проверить обновления (сервер доступен только внутри туннеля)"
                } else {
                    "Не удалось проверить обновления: ${e.message ?: "нет ответа"}"
                }
                _state.value = UpdateUiState.Error(msg)
            }
            _state.value
        }
    }

    suspend fun downloadAndInstall(context: Context, info: CrimsonUpdateInfo) {
        val app = context.applicationContext
        _state.value = UpdateUiState.Downloading(info, 0f)
        val resultFile = withContext(Dispatchers.IO) {
            try {
                val dir = File(app.cacheDir, "updates").apply { mkdirs() }
                val tmpFile = File(dir, "CRIMSON-${info.versionName}.apk.part")
                val finalFile = File(dir, "CRIMSON-${info.versionName}.apk")
                if (tmpFile.exists()) tmpFile.delete()

                val conn = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 20000
                    requestMethod = "GET"
                }
                if (conn.responseCode != 200) {
                    throw IllegalStateException("Ошибка скачивания HTTP ${conn.responseCode}")
                }
                val total = conn.contentLengthLong.takeIf { it > 0 } ?: info.sizeBytes
                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                var lastPct = -1

                conn.inputStream.use { input ->
                    FileOutputStream(tmpFile).use { out ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                            digest.update(buf, 0, read)
                            downloaded += read
                            if (total > 0) {
                                val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    _state.value = UpdateUiState.Downloading(info, pct / 100f)
                                }
                            }
                        }
                    }
                }

                if (info.sha256.isNotBlank()) {
                    val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
                    if (!actualHash.equals(info.sha256, ignoreCase = true)) {
                        tmpFile.delete()
                        throw IllegalStateException("Контрольная сумма APK не совпала")
                    }
                }

                if (finalFile.exists()) finalFile.delete()
                if (!tmpFile.renameTo(finalFile)) {
                    tmpFile.copyTo(finalFile, overwrite = true)
                    tmpFile.delete()
                }
                finalFile
            } catch (e: Exception) {
                _state.value = UpdateUiState.Error(e.message ?: "Ошибка загрузки обновления")
                null
            }
        }

        if (resultFile != null) {
            _state.value = UpdateUiState.ReadyToInstall(info, resultFile)
            withContext(Dispatchers.Main) {
                launchInstaller(context, resultFile)
            }
        }
    }

    fun launchInstaller(context: Context, apkFile: File) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
                Toast.makeText(
                    context,
                    "Разрешите CRIMSON установку обновлений и нажмите «Установить» ещё раз",
                    Toast.LENGTH_LONG,
                ).show()
                val permIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(permIntent)
                return
            }

            val apkUri = FileProvider.getUriForFile(
                context,
                "${BuildConfig.APPLICATION_ID}.fileprovider",
                apkFile,
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
        }.onFailure { e ->
            Toast.makeText(context, "Не удалось запустить установщик: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}

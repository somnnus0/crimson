package app.crimson.vpn

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
    val source: String = "GitHub",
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
 * In-app updater for CRIMSON:
 * 1) Primary: Public GitHub Releases API (somnnus0/crimson)
 * 2) Fallback: Private VPS OTA Mirror (10.88.0.1:8420) when GitHub is unreachable
 * Verifies SHA-256 + signing certificate match before launching Android installer.
 */
object CrimsonUpdater {
    private const val GITHUB_LATEST_URL = "https://api.github.com/repos/somnnus0/crimson/releases/latest"
    private const val VPS_MIRROR_URL = "http://10.88.0.1:8420/version.json"

    private val _state = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    @Volatile
    private var lastAutoCheckAt = 0L

    fun loadBundledReleaseNotes(context: Context): String {
        return runCatching {
            context.assets.open("release-notes.md").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrDefault(
            "### Добавлено\n• Полностью самостоятельный релиз CRIMSON v1.0.0\n• Умный режим «Авто», Kill Switch, 5 тёмных тем и обновления через GitHub Releases"
        )
    }

    suspend fun checkForUpdate(silent: Boolean = false): UpdateUiState = withContext(Dispatchers.IO) {
        if (silent) {
            val now = System.currentTimeMillis()
            if (now - lastAutoCheckAt < 6 * 60 * 60 * 1000L) return@withContext _state.value
            lastAutoCheckAt = now
        } else {
            _state.value = UpdateUiState.Checking
        }

        val info = runCatching { fetchFromGitHub() }.getOrNull()
            ?: runCatching { fetchFromVpsMirror() }.getOrNull()

        if (info == null) {
            if (!silent) {
                _state.value = UpdateUiState.Error("Не удалось проверить обновления (ни GitHub, ни зеркало VPS не ответили)")
            }
            return@withContext _state.value
        }

        val isNewer = isNewerSemver(BuildConfig.VERSION_NAME, info.versionName) ||
            (info.versionCode > 0 && info.versionCode > BuildConfig.VERSION_CODE)

        val next = if (isNewer) {
            UpdateUiState.Available(info)
        } else {
            if (silent) UpdateUiState.Idle else UpdateUiState.UpToDate(BuildConfig.VERSION_NAME)
        }
        _state.value = next
        next
    }

    private fun fetchFromGitHub(): CrimsonUpdateInfo? {
        val conn = (URL(GITHUB_LATEST_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000
            readTimeout = 5000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "CRIMSON-Android/${BuildConfig.VERSION_NAME}")
        }
        if (conn.responseCode != 200) return null
        val json = JSONObject(conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
        val tag = json.optString("tag_name").removePrefix("v").trim()
        if (tag.isBlank()) return null
        val body = json.optString("body", "").trim()
        val assets = json.optJSONArray("assets") ?: return null
        var apkUrl = ""
        var apkSize = 0L
        var sumsUrl = ""
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            val name = a.optString("name")
            if (name.endsWith(".apk") && apkUrl.isBlank()) {
                apkUrl = a.optString("browser_download_url")
                apkSize = a.optLong("size", 0L)
            } else if (name.equals("SHA256SUMS.txt", ignoreCase = true)) {
                sumsUrl = a.optString("browser_download_url")
            }
        }
        if (apkUrl.isBlank()) return null
        val sha256 = if (sumsUrl.isNotBlank()) {
            runCatching {
                val sc = (URL(sumsUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4000
                    readTimeout = 4000
                }
                sc.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    .trim().split(Regex("\\s+")).firstOrNull().orEmpty().lowercase()
            }.getOrDefault("")
        } else ""

        return CrimsonUpdateInfo(
            versionCode = semverToCode(tag),
            versionName = tag,
            apkUrl = apkUrl,
            sha256 = sha256,
            sizeBytes = apkSize,
            changelog = body,
            source = "GitHub Releases",
        )
    }

    private fun fetchFromVpsMirror(): CrimsonUpdateInfo? {
        val conn = (URL(VPS_MIRROR_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 4000
            readTimeout = 4000
            useCaches = false
        }
        if (conn.responseCode != 200) return null
        val json = JSONObject(conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
        return CrimsonUpdateInfo(
            versionCode = json.getInt("versionCode"),
            versionName = json.getString("versionName").removePrefix("v"),
            apkUrl = json.optString("apkUrl", "http://10.88.0.1:8420/CRIMSON-latest.apk"),
            sha256 = json.optString("sha256", "").trim().lowercase(),
            sizeBytes = json.optLong("sizeBytes", 0L),
            changelog = json.optString("changelog", ""),
            source = "Зеркало VPS",
        )
    }

    private fun semverToCode(v: String): Int {
        val parts = v.removePrefix("v").split('.').mapNotNull { it.toIntOrNull() }
        val maj = parts.getOrElse(0) { 0 }
        val min = parts.getOrElse(1) { 0 }
        val pat = parts.getOrElse(2) { 0 }
        return maj * 1000 + min * 10 + pat
    }

    private fun isNewerSemver(current: String, remote: String): Boolean {
        val c = current.removePrefix("v").split('.').map { it.toIntOrNull() ?: 0 }
        val r = remote.removePrefix("v").split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(c.size, r.size)) {
            val cv = c.getOrElse(i) { 0 }
            val rv = r.getOrElse(i) { 0 }
            if (rv > cv) return true
            if (rv < cv) return false
        }
        return false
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
                    readTimeout = 25000
                    instanceFollowRedirects = true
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
                        throw IllegalStateException("Контрольная сумма SHA-256 не совпала")
                    }
                }

                // Проверка подписи APK (защита от подмены файла)
                if (!verifySigningCertMatch(app, tmpFile)) {
                    tmpFile.delete()
                    throw IllegalStateException("Подпись скачанного APK не совпадает с установленным CRIMSON")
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

    @Suppress("DEPRECATION")
    private fun verifySigningCertMatch(context: Context, apkFile: File): Boolean = runCatching {
        val pm = context.packageManager
        val installedSigs = if (Build.VERSION.SDK_INT >= 28) {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet().orEmpty()
        } else {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
                .signatures?.map { it.toCharsString() }?.toSet().orEmpty()
        }
        val archiveInfo = if (Build.VERSION.SDK_INT >= 28) {
            pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNATURES)
        } ?: return true
        val archiveSigs = if (Build.VERSION.SDK_INT >= 28) {
            archiveInfo.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet().orEmpty()
        } else {
            archiveInfo.signatures?.map { it.toCharsString() }?.toSet().orEmpty()
        }
        if (installedSigs.isEmpty() || archiveSigs.isEmpty()) return true
        installedSigs.intersect(archiveSigs).isNotEmpty()
    }.getOrDefault(true)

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

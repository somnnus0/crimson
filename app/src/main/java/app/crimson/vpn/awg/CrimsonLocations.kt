package app.crimson.vpn

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

enum class PreferredMode(val key: String, val label: String) {
    AUTO("auto", "Авто"),
    AWG("awg", "Wi-Fi"),
    TURN("turn", "БС");

    companion object {
        fun fromKey(k: String?): PreferredMode = entries.firstOrNull { it.key == k } ?: AUTO
    }
}

data class CrimsonLocation(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val countryCode: String = "FI",
    val host: String = "",
    val awgProfileId: String? = null,
    val mrttProfileId: String? = null,
    val preferredMode: PreferredMode = PreferredMode.AUTO,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("countryCode", countryCode)
        put("host", host)
        if (awgProfileId != null) put("awgProfileId", awgProfileId)
        if (mrttProfileId != null) put("mrttProfileId", mrttProfileId)
        put("preferredMode", preferredMode.key)
    }

    companion object {
        fun fromJson(o: JSONObject): CrimsonLocation? = runCatching {
            CrimsonLocation(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = o.optString("name").ifBlank { "Финляндия" },
                countryCode = o.optString("countryCode", "FI").uppercase(),
                host = o.optString("host", ""),
                awgProfileId = o.optString("awgProfileId").takeIf { it.isNotBlank() },
                mrttProfileId = o.optString("mrttProfileId").takeIf { it.isNotBlank() },
                preferredMode = PreferredMode.fromKey(o.optString("preferredMode")),
            )
        }.getOrNull()
    }
}

data class ParsedCrimsonBundle(
    val name: String,
    val countryCode: String,
    val awg: AwgProfile?,
    val mrtt: ConnectionProfile?,
)

object CrimsonLinkParser {
    fun parse(raw: String): ParsedCrimsonBundle? {
        val t = raw.trim()
        if (!t.startsWith("crimson://", ignoreCase = true) && !t.startsWith("helios://", ignoreCase = true)) return null
        return runCatching {
            val payload = t.substringAfter("://").trim()
            val jsonBytes = runCatching {
                Base64.decode(payload, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
            }.getOrElse {
                Base64.decode(payload, Base64.DEFAULT)
            }
            val obj = JSONObject(String(jsonBytes, Charsets.UTF_8))
            val name = obj.optString("name").ifBlank { "Финляндия" }
            val cc = obj.optString("cc", "FI").uppercase()
            val awgRaw = obj.optString("awg", "")
            val mrttRaw = obj.optString("mrtt", "")
            val awg = if (awgRaw.isNotBlank()) AwgParser.parse(awgRaw, name) else null
            val mrtt = if (mrttRaw.isNotBlank()) LegacyMrttLink.importProfile(mrttRaw) else null
            require(awg != null || mrtt != null)
            ParsedCrimsonBundle(name = name, countryCode = cc, awg = awg, mrtt = mrtt)
        }.getOrNull()
    }
}

object LocationStore {
    private const val PREFS = "crimson_locations_v1"
    private const val KEY_LIST = "locations_json"
    private const val KEY_ACTIVE = "active_location_id"

    @Volatile
    private var loaded = false

    private val _locations = MutableStateFlow<List<CrimsonLocation>>(emptyList())
    val locations: StateFlow<List<CrimsonLocation>> = _locations.asStateFlow()

    private val _activeId = MutableStateFlow<String?>(null)
    val activeId: StateFlow<String?> = _activeId.asStateFlow()

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_LIST, "[]") ?: "[]"
            val parsed = runCatching {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { CrimsonLocation.fromJson(arr.getJSONObject(it)) }
            }.getOrDefault(emptyList())
            _locations.value = parsed
            val savedActive = prefs.getString(KEY_ACTIVE, null)
            _activeId.value = parsed.firstOrNull { it.id == savedActive }?.id ?: parsed.firstOrNull()?.id
            loaded = true
        }
    }

    /**
     * Синхронизирует локации с существующими ключами AwgStore и ProfilesStore
     * (миграция с v2.40 без потери ключей + автогруппировка по хосту).
     */
    fun syncFromProfiles(
        context: Context,
        awgProfiles: List<AwgProfile>,
        mrttProfiles: List<ConnectionProfile>,
    ) {
        ensureLoaded(context)
        val current = _locations.value.toMutableList()
        var changed = false

        // 1. Привязать AWG-профили
        for (awg in awgProfiles) {
            if (current.any { it.awgProfileId == awg.id }) continue
            val host = awg.endpoint.substringBefore(':').trim()
            val existingIdx = current.indexOfFirst { loc ->
                loc.awgProfileId == null && (loc.host.equals(host, ignoreCase = true) || loc.host.isBlank())
            }
            if (existingIdx >= 0) {
                current[existingIdx] = current[existingIdx].copy(
                    awgProfileId = awg.id,
                    host = current[existingIdx].host.ifBlank { host },
                )
            } else {
                current.add(
                    CrimsonLocation(
                        name = cleanLocationName(awg.name),
                        countryCode = guessCountryCode(awg.name),
                        host = host,
                        awgProfileId = awg.id,
                    )
                )
            }
            changed = true
        }

        // 2. Привязать MRTT (БС) профили
        for (mrtt in mrttProfiles) {
            if (current.any { it.mrttProfileId == mrtt.id }) continue
            val host = mrtt.peer.substringBefore(':').trim()
            val existingIdx = current.indexOfFirst { loc ->
                loc.mrttProfileId == null && (loc.host.equals(host, ignoreCase = true) || loc.host.isBlank())
            }
            if (existingIdx >= 0) {
                current[existingIdx] = current[existingIdx].copy(
                    mrttProfileId = mrtt.id,
                    host = current[existingIdx].host.ifBlank { host },
                )
            } else {
                current.add(
                    CrimsonLocation(
                        name = cleanLocationName(mrtt.name),
                        countryCode = guessCountryCode(mrtt.name),
                        host = host,
                        mrttProfileId = mrtt.id,
                    )
                )
            }
            changed = true
        }

        // 3. Очистить ссылки на удалённые профили
        val awgIds = awgProfiles.map { it.id }.toSet()
        val mrttIds = mrttProfiles.map { it.id }.toSet()
        for (i in current.indices) {
            val loc = current[i]
            val fixedAwg = loc.awgProfileId?.takeIf { it in awgIds }
            val fixedMrtt = loc.mrttProfileId?.takeIf { it in mrttIds }
            if (fixedAwg != loc.awgProfileId || fixedMrtt != loc.mrttProfileId) {
                current[i] = loc.copy(awgProfileId = fixedAwg, mrttProfileId = fixedMrtt)
                changed = true
            }
        }

        // 4. Если локаций вообще нет — создаём базовую заготовку «Финляндия»
        if (current.isEmpty()) {
            current.add(CrimsonLocation(id = "default-fi", name = "Финляндия", countryCode = "FI"))
            changed = true
        }

        if (changed) {
            val nextActive = _activeId.value?.takeIf { id -> current.any { it.id == id } } ?: current.first().id
            persist(context, current, nextActive)
        }
    }

    fun activeLocation(context: Context): CrimsonLocation {
        ensureLoaded(context)
        val id = _activeId.value
        return _locations.value.firstOrNull { it.id == id }
            ?: _locations.value.firstOrNull()
            ?: CrimsonLocation(id = "default-fi", name = "Финляндия", countryCode = "FI")
    }

    fun selectLocation(context: Context, id: String) {
        ensureLoaded(context)
        if (_locations.value.any { it.id == id }) {
            _activeId.value = id
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_ACTIVE, id).apply()
        }
    }

    fun setLocationMode(context: Context, id: String, mode: PreferredMode) {
        ensureLoaded(context)
        val updated = _locations.value.map { if (it.id == id) it.copy(preferredMode = mode) else it }
        persist(context, updated, _activeId.value)
        val engineMode = when (mode) {
            PreferredMode.TURN -> CrimsonEngineMode.MRTT
            else -> CrimsonEngineMode.AWG
        }
        AwgStore.setEngineMode(context, engineMode)
    }

    fun renameLocation(context: Context, id: String, newName: String, newCountryCode: String) {
        ensureLoaded(context)
        val clean = newName.trim().ifBlank { return }
        val cc = newCountryCode.trim().uppercase().take(2).ifBlank { "FI" }
        val updated = _locations.value.map {
            if (it.id == id) it.copy(name = clean, countryCode = cc) else it
        }
        persist(context, updated, _activeId.value)
    }

    fun upsertLocation(context: Context, location: CrimsonLocation) {
        ensureLoaded(context)
        val updated = _locations.value.filterNot { it.id == location.id } + location
        persist(context, updated, location.id)
    }

    fun deleteLocation(context: Context, id: String) {
        ensureLoaded(context)
        val updated = _locations.value.filterNot { it.id == id }
        val next = if (_activeId.value == id) updated.firstOrNull()?.id else _activeId.value
        persist(context, updated, next)
    }

    private fun persist(context: Context, list: List<CrimsonLocation>, activeId: String?) {
        _locations.value = list
        _activeId.value = activeId
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LIST, arr.toString())
            .putString(KEY_ACTIVE, activeId)
            .apply()
    }

    private fun cleanLocationName(raw: String): String {
        return raw.replace("🇫🇮", "")
            .replace("🇺🇸", "")
            .replace("(БС)", "")
            .replace("· БС", "")
            .replace("БС", "")
            .trim()
            .ifBlank { "Финляндия" }
    }

    private fun guessCountryCode(name: String): String {
        val low = name.lowercase()
        return when {
            "🇺🇸" in low || "сша" in low || "usa" in low || Regex("""\bus\b""").containsMatchIn(low) || "америк" in low || "rcn" in low -> "US"
            "фин" in low || "fi" in low || "hel" in low -> "FI"
            "герм" in low || "de" in low || "frank" in low -> "DE"
            "нидер" in low || "гол" in low || "nl" in low -> "NL"
            "швец" in low || "se" in low -> "SE"
            "сша" in low || "usa" in low || "us" in low -> "US"
            "британ" in low || "uk" in low || "gb" in low -> "GB"
            "турц" in low || "tr" in low -> "TR"
            "эстон" in low || "ee" in low -> "EE"
            "польш" in low || "pl" in low -> "PL"
            "япон" in low || "jp" in low -> "JP"
            else -> "FI"
        }
    }
}

data class TrafficSummary(
    val todayBytes: Long = 0L,
    val monthBytes: Long = 0L,
)

object TrafficStatsStore {
    private const val PREFS = "crimson_traffic_v1"
    private val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val monthFmt = SimpleDateFormat("yyyy-MM", Locale.US)

    @Volatile
    private var loaded = false

    private val _summary = MutableStateFlow(TrafficSummary())
    val summary: StateFlow<TrafficSummary> = _summary.asStateFlow()

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val now = Date()
            val today = dayFmt.format(now)
            val month = monthFmt.format(now)
            val tBytes = if (prefs.getString("day_key", "") == today) prefs.getLong("day_bytes", 0L) else 0L
            val mBytes = if (prefs.getString("month_key", "") == month) prefs.getLong("month_bytes", 0L) else 0L
            _summary.value = TrafficSummary(tBytes, mBytes)
            loaded = true
        }
    }

    fun addBytes(context: Context, deltaBytes: Long) {
        if (deltaBytes <= 0L) return
        ensureLoaded(context)
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = Date()
        val today = dayFmt.format(now)
        val month = monthFmt.format(now)
        val prevDay = if (prefs.getString("day_key", "") == today) prefs.getLong("day_bytes", 0L) else 0L
        val prevMonth = if (prefs.getString("month_key", "") == month) prefs.getLong("month_bytes", 0L) else 0L
        val nextDay = prevDay + deltaBytes
        val nextMonth = prevMonth + deltaBytes
        prefs.edit()
            .putString("day_key", today)
            .putLong("day_bytes", nextDay)
            .putString("month_key", month)
            .putLong("month_bytes", nextMonth)
            .apply()
        _summary.value = TrafficSummary(nextDay, nextMonth)
    }

    fun reset(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        _summary.value = TrafficSummary(0L, 0L)
    }
}

object CrimsonPrefs {
    private const val PREFS = "crimson_ui_prefs_v1"

    @Volatile
    private var loaded = false

    private val _themeId = MutableStateFlow("helios")
    val themeId: StateFlow<String> = _themeId.asStateFlow()

    private val _compactHome = MutableStateFlow(false)
    val compactHome: StateFlow<Boolean> = _compactHome.asStateFlow()

    private val _reducedMotion = MutableStateFlow(false)
    val reducedMotion: StateFlow<Boolean> = _reducedMotion.asStateFlow()

    private val _hapticsEnabled = MutableStateFlow(true)
    val hapticsEnabled: StateFlow<Boolean> = _hapticsEnabled.asStateFlow()

    private val _hideIpOnHome = MutableStateFlow(false)
    val hideIpOnHome: StateFlow<Boolean> = _hideIpOnHome.asStateFlow()

    private val _killSwitchInternal = MutableStateFlow(true)
    val killSwitchInternal: StateFlow<Boolean> = _killSwitchInternal.asStateFlow()

    private val _autoConnectOnBoot = MutableStateFlow(false)
    val autoConnectOnBoot: StateFlow<Boolean> = _autoConnectOnBoot.asStateFlow()

    private val _autoConnectOnLaunch = MutableStateFlow(false)
    val autoConnectOnLaunch: StateFlow<Boolean> = _autoConnectOnLaunch.asStateFlow()

    private val _autoReconnectOnDrop = MutableStateFlow(true)
    val autoReconnectOnDrop: StateFlow<Boolean> = _autoReconnectOnDrop.asStateFlow()

    private val _showSpeedInNotif = MutableStateFlow(false)
    val showSpeedInNotif: StateFlow<Boolean> = _showSpeedInNotif.asStateFlow()

    private val _glassStyle = MutableStateFlow("liquid")
    val glassStyle: StateFlow<String> = _glassStyle.asStateFlow()

    private val _glowLevel = MutableStateFlow(1)
    val glowLevel: StateFlow<Int> = _glowLevel.asStateFlow()

    private val _orbStyle = MutableStateFlow("lens")
    val orbStyle: StateFlow<String> = _orbStyle.asStateFlow()

    private val _ambientParticles = MutableStateFlow(true)
    val ambientParticles: StateFlow<Boolean> = _ambientParticles.asStateFlow()

    private val _amoledBlack = MutableStateFlow(false)
    val amoledBlack: StateFlow<Boolean> = _amoledBlack.asStateFlow()

    private val _bgStyle = MutableStateFlow("halo")
    val bgStyle: StateFlow<String> = _bgStyle.asStateFlow()

    private val _particleMode = MutableStateFlow("moving")
    val particleMode: StateFlow<String> = _particleMode.asStateFlow()

    private val _particleType = MutableStateFlow("sparks")
    val particleType: StateFlow<String> = _particleType.asStateFlow()

    private val _particleDensity = MutableStateFlow(1)
    val particleDensity: StateFlow<Int> = _particleDensity.asStateFlow()

    private val _particleSpeed = MutableStateFlow(1)
    val particleSpeed: StateFlow<Int> = _particleSpeed.asStateFlow()

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val migratedHelios = p.getBoolean("helios_rebrand_theme_v140", false)
            if (!migratedHelios) {
                p.edit().putString("theme_id", "helios").putBoolean("helios_rebrand_theme_v140", true).apply()
                _themeId.value = "helios"
            } else {
                val rawTheme = p.getString("theme_id", "helios") ?: "helios"
                _themeId.value = if (rawTheme == "ash") "helios" else rawTheme
            }
            _compactHome.value = p.getBoolean("compact_home", false)
            _reducedMotion.value = p.getBoolean("reduced_motion", false)
            _hapticsEnabled.value = p.getBoolean("haptics", true)
            _hideIpOnHome.value = p.getBoolean("hide_ip", false)
            _killSwitchInternal.value = p.getBoolean("kill_switch_internal", true)
            _autoConnectOnBoot.value = p.getBoolean("auto_boot", false)
            _autoConnectOnLaunch.value = p.getBoolean("auto_launch", false)
            _autoReconnectOnDrop.value = p.getBoolean("auto_reconnect", true)
            _showSpeedInNotif.value = p.getBoolean("notif_speed", false)
            _glassStyle.value = p.getString("glass_style", "liquid") ?: "liquid"
            _glowLevel.value = p.getInt("glow_level", 1).coerceIn(0, 3)
            _orbStyle.value = p.getString("orb_style", "lens") ?: "lens"
            _ambientParticles.value = p.getBoolean("ambient_particles", true)
            _amoledBlack.value = p.getBoolean("amoled_black", false)
            _bgStyle.value = p.getString("bg_style", "halo") ?: "halo"
            _particleMode.value = p.getString("particle_mode", "moving") ?: "moving"
            _particleType.value = p.getString("particle_type", "sparks") ?: "sparks"
            _particleDensity.value = p.getInt("particle_density", 1).coerceIn(0, 2)
            _particleSpeed.value = p.getInt("particle_speed", 1).coerceIn(0, 2)
            loaded = true
        }
    }

    private fun edit(context: Context, block: android.content.SharedPreferences.Editor.() -> Unit) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply(block).apply()
    }

    fun setThemeId(context: Context, id: String) {
        _themeId.value = id; edit(context) { putString("theme_id", id) }
    }
    fun setCompactHome(context: Context, v: Boolean) {
        _compactHome.value = v; edit(context) { putBoolean("compact_home", v) }
    }
    fun setReducedMotion(context: Context, v: Boolean) {
        _reducedMotion.value = v; edit(context) { putBoolean("reduced_motion", v) }
    }
    fun setHapticsEnabled(context: Context, v: Boolean) {
        _hapticsEnabled.value = v; edit(context) { putBoolean("haptics", v) }
    }
    fun setHideIpOnHome(context: Context, v: Boolean) {
        _hideIpOnHome.value = v; edit(context) { putBoolean("hide_ip", v) }
    }
    fun setKillSwitchInternal(context: Context, v: Boolean) {
        _killSwitchInternal.value = v; edit(context) { putBoolean("kill_switch_internal", v) }
    }
    fun setAutoConnectOnBoot(context: Context, v: Boolean) {
        _autoConnectOnBoot.value = v; edit(context) { putBoolean("auto_boot", v) }
    }
    fun setAutoConnectOnLaunch(context: Context, v: Boolean) {
        _autoConnectOnLaunch.value = v; edit(context) { putBoolean("auto_launch", v) }
    }
    fun setAutoReconnectOnDrop(context: Context, v: Boolean) {
        _autoReconnectOnDrop.value = v; edit(context) { putBoolean("auto_reconnect", v) }
    }
    fun setShowSpeedInNotif(context: Context, v: Boolean) {
        _showSpeedInNotif.value = v; edit(context) { putBoolean("notif_speed", v) }
    }
    fun setGlassStyle(context: Context, v: String) {
        _glassStyle.value = v; edit(context) { putString("glass_style", v) }
    }
    fun setGlowLevel(context: Context, v: Int) {
        val c = v.coerceIn(0, 3); _glowLevel.value = c; edit(context) { putInt("glow_level", c) }
    }
    fun setOrbStyle(context: Context, v: String) {
        _orbStyle.value = v; edit(context) { putString("orb_style", v) }
    }
    fun setAmbientParticles(context: Context, v: Boolean) {
        _ambientParticles.value = v; edit(context) { putBoolean("ambient_particles", v) }
    }
    fun setAmoledBlack(context: Context, v: Boolean) {
        _amoledBlack.value = v; edit(context) { putBoolean("amoled_black", v) }
    }
    fun setBgStyle(context: Context, v: String) {
        _bgStyle.value = v; edit(context) { putString("bg_style", v) }
    }
    fun setParticleMode(context: Context, v: String) {
        _particleMode.value = v; edit(context) { putString("particle_mode", v) }
    }
    fun setParticleType(context: Context, v: String) {
        _particleType.value = v
        if (v == "snow" && _particleMode.value == "off") {
            _particleMode.value = "moving"
            edit(context) { putString("particle_type", v); putString("particle_mode", "moving") }
        } else {
            edit(context) { putString("particle_type", v) }
        }
    }
    fun setParticleDensity(context: Context, v: Int) {
        val c = v.coerceIn(0, 2); _particleDensity.value = c; edit(context) { putInt("particle_density", c) }
    }
    fun setParticleSpeed(context: Context, v: Int) {
        val c = v.coerceIn(0, 2); _particleSpeed.value = c; edit(context) { putInt("particle_speed", c) }
    }

    fun lastSeenChangelogVersion(context: Context): Int =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt("last_changelog_vc", 0)

    fun markChangelogSeen(context: Context, versionCode: Int) {
        edit(context) { putInt("last_changelog_vc", versionCode) }
    }
}

object CrimsonBackup {
    private const val PREFIX_V1 = "CRIMSON-BACKUP-V1:"
    private const val PREFIX_V2 = "CRIMSON-BACKUP-V2:"

    private fun deriveKeyV1(password: String): SecretKeySpec {
        val hash = MessageDigest.getInstance("SHA-256").digest("crimson-bkp:$password".toByteArray(Charsets.UTF_8))
        return SecretKeySpec(hash, "AES")
    }

    private fun deriveKeyV2(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, 100_000, 256)
        val keyBytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return SecretKeySpec(keyBytes, "AES")
    }

    fun exportEncrypted(context: Context, password: String): String {
        AwgStore.ensureLoaded(context)
        LocationStore.ensureLoaded(context)
        val root = JSONObject().apply {
            put("v", 2)
            val awgArr = JSONArray()
            AwgStore.profiles.value.forEach { awgArr.put(it.toJson()) }
            put("awg", awgArr)
            val locArr = JSONArray()
            LocationStore.locations.value.forEach { locArr.put(it.toJson()) }
            put("locations", locArr)
        }
        val plain = root.toString().toByteArray(Charsets.UTF_8)
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        val nonce = ByteArray(12).also(SecureRandom()::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveKeyV2(password, salt), GCMParameterSpec(128, nonce))
        val enc = cipher.doFinal(plain)
        return PREFIX_V2 + Base64.encodeToString(salt + nonce + enc, Base64.NO_WRAP)
    }

    fun importEncrypted(context: Context, raw: String, password: String): Int {
        val text = raw.trim()
        val plain = when {
            text.startsWith(PREFIX_V2) -> {
                val bytes = Base64.decode(text.removePrefix(PREFIX_V2), Base64.DEFAULT)
                require(bytes.size >= 44) { "Повреждённая резервная копия" }
                val salt = bytes.copyOfRange(0, 16)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, deriveKeyV2(password, salt), GCMParameterSpec(128, bytes, 16, 12))
                cipher.doFinal(bytes, 28, bytes.size - 28).toString(Charsets.UTF_8)
            }
            text.startsWith(PREFIX_V1) -> {
                val bytes = Base64.decode(text.removePrefix(PREFIX_V1), Base64.DEFAULT)
                require(bytes.size >= 28) { "Повреждённая резервная копия" }
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, deriveKeyV1(password), GCMParameterSpec(128, bytes, 0, 12))
                cipher.doFinal(bytes, 12, bytes.size - 12).toString(Charsets.UTF_8)
            }
            else -> error("Неверный формат резервной копии CRIMSON")
        }
        val obj = JSONObject(plain)
        var count = 0
        val awgArr = obj.optJSONArray("awg")
        if (awgArr != null) {
            for (i in 0 until awgArr.length()) {
                val p = AwgProfile.fromJson(awgArr.getJSONObject(i)) ?: continue
                AwgStore.upsertAndSelect(context, p)
                count++
            }
        }
        val locArr = obj.optJSONArray("locations")
        if (locArr != null) {
            for (i in 0 until locArr.length()) {
                val l = CrimsonLocation.fromJson(locArr.getJSONObject(i)) ?: continue
                LocationStore.upsertLocation(context, l)
            }
        }
        return count
    }
}

object AppPresets {
    val banksAndGov = listOf(
        "ru.sberbankmobile",
        "com.idamob.tinkoff.android",
        "ru.alfabank.mobile.android",
        "ru.vtb24.mobilebanking.android",
        "ru.rostel",
        "ru.raiffeisennews",
        "ru.gazprombank.android.mobilebank.app",
        "ru.mw",
    )
    val marketplaces = listOf(
        "ru.ozon.app.android",
        "com.wildberries.ru",
        "ru.beru.android",
        "com.avito.android",
        "ru.magnit.magnit",
        "ru.pyaterochka.app.browser",
    )
    val taxiAndMaps = listOf(
        "ru.yandex.taxi",
        "ru.yandex.yandexmaps",
        "ru.dublgis.dgismobile",
        "ru.yandex.yandexnavi",
    )
}

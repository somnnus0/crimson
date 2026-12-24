package app.crimson.vpn

import android.content.Context
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetAddress
import java.net.URLDecoder
import java.util.UUID

data class AwgProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Финляндия",
    val privateKey: String,
    val address: String = "10.88.0.2/32",
    val dns: String = "1.1.1.1",
    val mtu: Int = 1280,
    val publicKey: String,
    val presharedKey: String = "",
    val endpoint: String,
    val allowedIps: String = "0.0.0.0/0",
    val keepalive: Int = 25,
    val jc: Int? = null,
    val jmin: Int? = null,
    val jmax: Int? = null,
    val s1: Int? = null,
    val s2: Int? = null,
    val s3: Int? = null,
    val s4: Int? = null,
    val h1: Long? = null,
    val h2: Long? = null,
    val h3: Long? = null,
    val h4: Long? = null,
) {
    fun ipv4AddressOnly(): String =
        address.split(',')
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() && !it.contains(':') }
            ?.substringBefore('/')
            ?.trim()
            .orEmpty()
            .ifBlank { "10.88.0.2" }

    fun toUapiConfig(resolvedEndpoint: String, ecoKeepalive: Boolean = false): String {
        val sb = StringBuilder()
        sb.append("private_key=").append(base64ToHex(privateKey)).append('\n')
        jc?.let { sb.append("jc=").append(it).append('\n') }
        jmin?.let { sb.append("jmin=").append(it).append('\n') }
        jmax?.let { sb.append("jmax=").append(it).append('\n') }
        s1?.let { sb.append("s1=").append(it).append('\n') }
        s2?.let { sb.append("s2=").append(it).append('\n') }
        s3?.let { sb.append("s3=").append(it).append('\n') }
        s4?.let { sb.append("s4=").append(it).append('\n') }
        h1?.let { sb.append("h1=").append(it).append('\n') }
        h2?.let { sb.append("h2=").append(it).append('\n') }
        h3?.let { sb.append("h3=").append(it).append('\n') }
        h4?.let { sb.append("h4=").append(it).append('\n') }
        sb.append("replace_peers=true\n")
        sb.append("public_key=").append(base64ToHex(publicKey)).append('\n')
        if (presharedKey.isNotBlank()) {
            sb.append("preshared_key=").append(base64ToHex(presharedKey)).append('\n')
        }
        sb.append("endpoint=").append(resolvedEndpoint).append('\n')
        val effectiveKeepalive = if (ecoKeepalive && keepalive in 1..29) 45 else keepalive
        if (effectiveKeepalive > 0) {
            sb.append("persistent_keepalive_interval=").append(effectiveKeepalive).append('\n')
        }
        sb.append("replace_allowed_ips=true\n")
        val cidrs = allowedIps.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        if (cidrs.isEmpty()) {
            sb.append("allowed_ip=0.0.0.0/0\n")
        } else {
            for (cidr in cidrs) {
                sb.append("allowed_ip=").append(cidr).append('\n')
            }
        }
        return sb.toString()
    }

    fun resolveEndpoint(): String {
        val trimmed = endpoint.trim()
        val lastColon = trimmed.lastIndexOf(':')
        if (lastColon <= 0) return trimmed
        val rawHost = trimmed.substring(0, lastColon).removeSurrounding("[", "]")
        val port = trimmed.substring(lastColon + 1)
        val ip = runCatching { InetAddress.getByName(rawHost).hostAddress }.getOrNull() ?: rawHost
        return if (ip.contains(':')) "[$ip]:$port" else "$ip:$port"
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("privateKey", privateKey)
        put("address", address)
        put("dns", dns)
        put("mtu", mtu)
        put("publicKey", publicKey)
        put("presharedKey", presharedKey)
        put("endpoint", endpoint)
        put("allowedIps", allowedIps)
        put("keepalive", keepalive)
        jc?.let { put("jc", it) }
        jmin?.let { put("jmin", it) }
        jmax?.let { put("jmax", it) }
        s1?.let { put("s1", it) }
        s2?.let { put("s2", it) }
        s3?.let { put("s3", it) }
        s4?.let { put("s4", it) }
        h1?.let { put("h1", it) }
        h2?.let { put("h2", it) }
        h3?.let { put("h3", it) }
        h4?.let { put("h4", it) }
    }

    companion object {
        fun base64ToHex(key: String): String {
            val trimmed = key.trim()
            if (trimmed.length == 64 && trimmed.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
                return trimmed.lowercase()
            }
            val bytes = Base64.decode(trimmed, Base64.DEFAULT)
            require(bytes.size == 32) { "Неверная длина ключа AmneziaWG (${bytes.size} байт)" }
            return bytes.joinToString("") { "%02x".format(it) }
        }

        fun fromJson(o: JSONObject): AwgProfile? = runCatching {
            AwgProfile(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = o.optString("name").ifBlank { "Финляндия" },
                privateKey = o.getString("privateKey"),
                address = o.optString("address", "10.88.0.2/32"),
                dns = o.optString("dns", "1.1.1.1"),
                mtu = o.optInt("mtu", 1280),
                publicKey = o.getString("publicKey"),
                presharedKey = o.optString("presharedKey", ""),
                endpoint = o.getString("endpoint"),
                allowedIps = o.optString("allowedIps", "0.0.0.0/0"),
                keepalive = o.optInt("keepalive", 25),
                jc = if (o.has("jc")) o.optInt("jc") else null,
                jmin = if (o.has("jmin")) o.optInt("jmin") else null,
                jmax = if (o.has("jmax")) o.optInt("jmax") else null,
                s1 = if (o.has("s1")) o.optInt("s1") else null,
                s2 = if (o.has("s2")) o.optInt("s2") else null,
                s3 = if (o.has("s3")) o.optInt("s3") else null,
                s4 = if (o.has("s4")) o.optInt("s4") else null,
                h1 = if (o.has("h1")) o.optLong("h1") else null,
                h2 = if (o.has("h2")) o.optLong("h2") else null,
                h3 = if (o.has("h3")) o.optLong("h3") else null,
                h4 = if (o.has("h4")) o.optLong("h4") else null,
            )
        }.getOrNull()
    }
}

object AwgParser {
    fun isAwgInput(raw: String): Boolean {
        val t = raw.trim()
        return t.startsWith("awg://", ignoreCase = true) ||
            t.startsWith("wireguard://", ignoreCase = true) ||
            (t.contains("[Interface]", ignoreCase = true) && t.contains("[Peer]", ignoreCase = true))
    }

    fun parse(raw: String, fallbackName: String = "Финляндия"): AwgProfile? {
        val text = raw.trim()
        if (text.startsWith("awg://", ignoreCase = true) || text.startsWith("wireguard://", ignoreCase = true)) {
            return parseUri(text, fallbackName)
        }
        if (text.contains("[Interface]", ignoreCase = true) && text.contains("PrivateKey", ignoreCase = true)) {
            return parseIni(text, fallbackName)
        }
        return null
    }

    private fun parseUri(raw: String, fallbackName: String): AwgProfile? = runCatching {
        val uri = Uri.parse(raw)
        val rawAuthority = raw.substringAfter("://").substringBefore("?").substringBefore("#")
        val rawPriv = rawAuthority.substringBefore("@")
        val endpoint = rawAuthority.substringAfter("@")
        require(rawPriv.isNotBlank() && endpoint.contains(':'))
        val privateKey = URLDecoder.decode(rawPriv, "UTF-8").trim()

        val params = mutableMapOf<String, String>()
        val rawQuery = raw.substringAfter("?", "").substringBefore("#")
        if (rawQuery.isNotBlank()) {
            for (part in rawQuery.split('&')) {
                val eq = part.indexOf('=')
                if (eq > 0) {
                    val k = URLDecoder.decode(part.substring(0, eq), "UTF-8").trim().lowercase()
                    val v = URLDecoder.decode(part.substring(eq + 1), "UTF-8").trim()
                    params[k] = v
                }
            }
        }
        val fragRaw = raw.substringAfter("#", "")
        val name = if (fragRaw.isNotBlank()) {
            URLDecoder.decode(fragRaw, "UTF-8").trim().ifBlank { fallbackName }
        } else {
            uri.fragment?.trim()?.ifBlank { fallbackName } ?: fallbackName
        }

        val publicKey = params["publickey"] ?: params["public_key"] ?: error("missing publickey")
        AwgProfile.base64ToHex(privateKey)
        AwgProfile.base64ToHex(publicKey)
        val psk = params["presharedkey"] ?: params["preshared_key"] ?: ""
        if (psk.isNotBlank()) AwgProfile.base64ToHex(psk)

        AwgProfile(
            name = name,
            privateKey = privateKey,
            address = params["address"] ?: "10.88.0.2/32",
            dns = params["dns"] ?: "1.1.1.1",
            mtu = params["mtu"]?.toIntOrNull()?.coerceIn(1200, 1500) ?: 1280,
            publicKey = publicKey,
            presharedKey = psk,
            endpoint = endpoint.trim(),
            allowedIps = params["allowedips"] ?: params["allowed_ips"] ?: "0.0.0.0/0",
            keepalive = (params["keepalive"] ?: params["persistentkeepalive"])?.toIntOrNull() ?: 25,
            jc = params["jc"]?.toIntOrNull(),
            jmin = params["jmin"]?.toIntOrNull(),
            jmax = params["jmax"]?.toIntOrNull(),
            s1 = params["s1"]?.toIntOrNull(),
            s2 = params["s2"]?.toIntOrNull(),
            s3 = params["s3"]?.toIntOrNull(),
            s4 = params["s4"]?.toIntOrNull(),
            h1 = params["h1"]?.toLongOrNull(),
            h2 = params["h2"]?.toLongOrNull(),
            h3 = params["h3"]?.toLongOrNull(),
            h4 = params["h4"]?.toLongOrNull(),
        )
    }.getOrNull()

    private fun parseIni(text: String, fallbackName: String): AwgProfile? = runCatching {
        val kv = mutableMapOf<String, String>()
        var commentName: String? = null
        for (line in text.lines()) {
            val s = line.trim()
            if (s.isEmpty() || s.startsWith("[")) continue
            if (s.startsWith("#")) {
                val c = s.removePrefix("#").trim()
                if (commentName == null && c.isNotBlank() && !c.startsWith("Generated", ignoreCase = true)) {
                    commentName = c.take(64)
                }
                continue
            }
            val eq = s.indexOf('=')
            if (eq > 0) {
                val k = s.substring(0, eq).trim().lowercase()
                val v = s.substring(eq + 1).trim()
                kv[k] = v
            }
        }
        val priv = kv["privatekey"] ?: error("missing PrivateKey")
        val pub = kv["publickey"] ?: error("missing PublicKey")
        val endpoint = kv["endpoint"] ?: error("missing Endpoint")
        AwgProfile.base64ToHex(priv)
        AwgProfile.base64ToHex(pub)
        val psk = kv["presharedkey"].orEmpty()
        if (psk.isNotBlank()) AwgProfile.base64ToHex(psk)

        AwgProfile(
            name = commentName ?: fallbackName,
            privateKey = priv,
            address = kv["address"] ?: "10.88.0.2/32",
            dns = kv["dns"] ?: "1.1.1.1",
            mtu = kv["mtu"]?.toIntOrNull()?.coerceIn(1200, 1500) ?: 1280,
            publicKey = pub,
            presharedKey = psk,
            endpoint = endpoint,
            allowedIps = kv["allowedips"] ?: "0.0.0.0/0",
            keepalive = kv["persistentkeepalive"]?.toIntOrNull() ?: 25,
            jc = kv["jc"]?.toIntOrNull(),
            jmin = kv["jmin"]?.toIntOrNull(),
            jmax = kv["jmax"]?.toIntOrNull(),
            s1 = kv["s1"]?.toIntOrNull(),
            s2 = kv["s2"]?.toIntOrNull(),
            s3 = kv["s3"]?.toIntOrNull(),
            s4 = kv["s4"]?.toIntOrNull(),
            h1 = kv["h1"]?.toLongOrNull(),
            h2 = kv["h2"]?.toLongOrNull(),
            h3 = kv["h3"]?.toLongOrNull(),
            h4 = kv["h4"]?.toLongOrNull(),
        )
    }.getOrNull()
}

object CrimsonEngineMode {
    const val AWG = "awg"
    const val MRTT = "mrtt"
}

object CrimsonDnsPreset {
    const val ADGUARD_VPS = "adguard"   // 10.88.0.1 (AdGuard Home on VPS)
    const val CLOUDFLARE = "cloudflare" // 1.1.1.1
    const val QUAD9 = "quad9"           // 9.9.9.9
    const val CUSTOM = "custom"

    fun resolveIp(preset: String, custom: String, profileDns: String): String = when (preset) {
        ADGUARD_VPS -> "10.88.0.1"
        CLOUDFLARE -> "1.1.1.1"
        QUAD9 -> "9.9.9.9"
        CUSTOM -> custom.trim().ifBlank { profileDns.ifBlank { "1.1.1.1" } }
        else -> profileDns.ifBlank { "1.1.1.1" }
    }
}

object RussianServicesPreset {
    val packages = listOf(
        "ru.sberbankmobile",
        "com.idamob.tinkoff.android",
        "ru.alfabank.mobile.android",
        "ru.vtb24.mobilebanking.android",
        "ru.rostel",
        "ru.ozon.app.android",
        "com.wildberries.ru",
        "ru.yandex.taxi",
        "ru.yandex.yandexmaps",
        "com.avito.android",
        "ru.raiffeisennews",
        "ru.gazprombank.android.mobilebank.app",
        "ru.mw",
        "ru.beru.android",
        "ru.magnit.magnit",
        "ru.pyaterochka.app.browser",
        "ru.kinopoisk",
        "com.vkontakte.android",
        "ru.mail.mailapp",
    )
}

object AwgStore {
    private const val PREFS_NAME = "crimson_awg_store"
    private const val KEY_PROFILES = "profiles_json"
    private const val KEY_ACTIVE_ID = "active_id"
    private const val KEY_ENGINE_MODE = "engine_mode"
    private const val KEY_ECO_MODE = "eco_mode"
    private const val KEY_AUTO_NET = "auto_network_switch"
    private const val KEY_DNS_PRESET = "dns_preset"
    private const val KEY_CUSTOM_DNS = "custom_dns"
    private const val KEY_CUSTOM_MTU = "custom_mtu"

    @Volatile
    private var initialized = false

    private val _profiles = MutableStateFlow<List<AwgProfile>>(emptyList())
    val profiles: StateFlow<List<AwgProfile>> = _profiles.asStateFlow()

    private val _activeId = MutableStateFlow<String?>(null)
    val activeId: StateFlow<String?> = _activeId.asStateFlow()

    private val _engineMode = MutableStateFlow(CrimsonEngineMode.AWG)
    val engineMode: StateFlow<String> = _engineMode.asStateFlow()

    private val _ecoMode = MutableStateFlow(true)
    val ecoMode: StateFlow<Boolean> = _ecoMode.asStateFlow()

    private val _autoNetworkSwitch = MutableStateFlow(false)
    val autoNetworkSwitch: StateFlow<Boolean> = _autoNetworkSwitch.asStateFlow()

    private val _dnsPreset = MutableStateFlow(CrimsonDnsPreset.ADGUARD_VPS)
    val dnsPreset: StateFlow<String> = _dnsPreset.asStateFlow()

    private val _customDns = MutableStateFlow("")
    val customDns: StateFlow<String> = _customDns.asStateFlow()

    private val _customMtu = MutableStateFlow(1360)
    val customMtu: StateFlow<Int> = _customMtu.asStateFlow()

    fun ensureLoaded(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_PROFILES, "[]") ?: "[]"
            val loaded = runCatching {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { AwgProfile.fromJson(arr.getJSONObject(it)) }
            }.getOrDefault(emptyList())
            _profiles.value = loaded
            val savedActive = prefs.getString(KEY_ACTIVE_ID, null)
            _activeId.value = loaded.firstOrNull { it.id == savedActive }?.id ?: loaded.firstOrNull()?.id
            _engineMode.value = prefs.getString(KEY_ENGINE_MODE, CrimsonEngineMode.AWG) ?: CrimsonEngineMode.AWG
            _ecoMode.value = prefs.getBoolean(KEY_ECO_MODE, true)
            _autoNetworkSwitch.value = prefs.getBoolean(KEY_AUTO_NET, false)
            _dnsPreset.value = prefs.getString(KEY_DNS_PRESET, CrimsonDnsPreset.ADGUARD_VPS) ?: CrimsonDnsPreset.ADGUARD_VPS
            _customDns.value = prefs.getString(KEY_CUSTOM_DNS, "") ?: ""
            _customMtu.value = prefs.getInt(KEY_CUSTOM_MTU, 1360).coerceIn(1200, 1420)
            initialized = true
        }
    }

    fun activeProfile(context: Context): AwgProfile? {
        ensureLoaded(context)
        val id = _activeId.value
        return _profiles.value.firstOrNull { it.id == id } ?: _profiles.value.firstOrNull()
    }

    fun setEngineMode(context: Context, mode: String) {
        ensureLoaded(context)
        val normalized = if (mode == CrimsonEngineMode.MRTT) CrimsonEngineMode.MRTT else CrimsonEngineMode.AWG
        _engineMode.value = normalized
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_ENGINE_MODE, normalized).apply()
    }

    fun setEcoMode(context: Context, enabled: Boolean) {
        ensureLoaded(context)
        _ecoMode.value = enabled
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ECO_MODE, enabled).apply()
    }

    fun setAutoNetworkSwitch(context: Context, enabled: Boolean) {
        ensureLoaded(context)
        _autoNetworkSwitch.value = enabled
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_AUTO_NET, enabled).apply()
    }

    fun setDnsPreset(context: Context, preset: String, custom: String? = null) {
        ensureLoaded(context)
        _dnsPreset.value = preset
        val editor = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_DNS_PRESET, preset)
        if (custom != null) {
            _customDns.value = custom.trim()
            editor.putString(KEY_CUSTOM_DNS, custom.trim())
        }
        editor.apply()
    }

    fun setCustomMtu(context: Context, mtu: Int) {
        ensureLoaded(context)
        val clamped = mtu.coerceIn(1200, 1420)
        _customMtu.value = clamped
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putInt(KEY_CUSTOM_MTU, clamped).apply()
    }

    fun upsertAndSelect(context: Context, profile: AwgProfile): AwgProfile {
        ensureLoaded(context)
        val existing = _profiles.value.firstOrNull {
            it.endpoint == profile.endpoint && it.publicKey == profile.publicKey && it.privateKey == profile.privateKey
        }
        val toSave = if (existing != null) profile.copy(id = existing.id) else profile
        val updated = _profiles.value.filterNot { it.id == toSave.id } + toSave
        persist(context, updated, toSave.id)
        return toSave
    }

    fun selectProfile(context: Context, id: String) {
        ensureLoaded(context)
        if (_profiles.value.any { it.id == id }) {
            _activeId.value = id
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY_ACTIVE_ID, id).apply()
        }
    }

    fun deleteProfile(context: Context, id: String) {
        ensureLoaded(context)
        val updated = _profiles.value.filterNot { it.id == id }
        val nextActive = if (_activeId.value == id) updated.firstOrNull()?.id else _activeId.value
        persist(context, updated, nextActive)
    }

    private fun persist(context: Context, list: List<AwgProfile>, activeId: String?) {
        _profiles.value = list
        _activeId.value = activeId
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PROFILES, arr.toString())
            .putString(KEY_ACTIVE_ID, activeId)
            .apply()
    }
}

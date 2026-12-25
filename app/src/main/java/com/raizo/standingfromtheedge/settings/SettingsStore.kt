package com.raizo.standingfromtheedge.settings

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore

/**
 * Persistent configuration for every screen and overlay component.
 * All values are stored as one JSON document in SharedPreferences, plus an
 * Keystore-encrypted AI key in a separate preferences file.
 */
class SettingsStore private constructor(context: Context) {
    enum class Side { LEFT, RIGHT }
    enum class ContextKey { DEFAULT, LANDSCAPE, KEYBOARD, APPS }

    data class HandleConfig(
        var style: String = "pill",
        var lengthDp: Int = 110,
        var thicknessDp: Int = 12,
        var verticalPosPct: Int = 50,
        var visibilityPct: Int = 100,
        var stayAboveKeyboard: Boolean = true,
        var edgeInsetDp: Int = 24,
        var colorMode: String = "theme",
        var customColor: Int = 0xFF5D4033.toInt()
    )

    data class PieConfig(
        var innerColor: Int = DEFAULT_INNER_COLOR,
        var slices: MutableList<String> = mutableListOf()
    )

    data class CursorConfig(
        var color: Int = 0xFF5D4033.toInt(),
        var trail: Boolean = true,
        var speed: Float = 1.0f,
        var invertX: Boolean = false,
        var invertY: Boolean = false,
        var autoHideSeconds: Int = 4,
        var trackpadEnabled: Boolean = true,
        var realMouseInjection: Boolean = true
    )

    data class AppSettings(
        var masterEnabled: Boolean = true,
        var themePreset: String = "navbarplus",
        var pieSizeDp: Int = 150,
        var menuTimeoutSeconds: Int = 5,
        var haptics: Boolean = true,
        var syncHandleSizes: Boolean = false,
        var launcherMode: String = "normal",
        var keyboardLanguage: String = "English",
        var aiBaseUrl: String = "",
        var aiModel: String = "",
        var appContextPackages: MutableList<String> = mutableListOf(),
        var handles: MutableMap<String, HandleConfig> = mutableMapOf(),
        var pies: MutableMap<String, PieConfig> = mutableMapOf(),
        var cursor: CursorConfig = CursorConfig()
    )

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("raizo_settings_v1", Context.MODE_PRIVATE)
    private val securePrefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("raizo_secure_v1", Context.MODE_PRIVATE)
    private val listeners = mutableListOf<() -> Unit>()

    var settings: AppSettings = load()
        private set

    /** Registers a change listener so the overlay can refresh without a full restart. */
    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    fun save() {
        prefs.edit().putString(KEY_JSON, serialize(settings)).apply()
        listeners.forEach { runCatching { it() } }
    }

    fun resetAll() {
        settings = AppSettings()
        fillDefaults(settings)
        clearApiKey()
        save()
    }

    fun pieKey(side: Side, contextKey: ContextKey): String = "${side.name.lowercase()}:${contextKey.name.lowercase()}"

    fun pieConfig(side: Side, contextKey: ContextKey): PieConfig {
        val key = pieKey(side, contextKey)
        return settings.pies.getOrPut(key) {
            PieConfig(slices = Actions.defaultSlices(side))
        }
    }

    fun handleConfig(side: Side): HandleConfig =
        settings.handles.getOrPut(side.name.lowercase()) { HandleConfig() }

    fun setHandleConfig(side: Side, config: HandleConfig) {
        settings.handles[side.name.lowercase()] = config
        if (settings.syncHandleSizes) {
            val other = if (side == Side.LEFT) Side.RIGHT else Side.LEFT
            val copy = handleConfig(other).copy(
                style = config.style,
                lengthDp = config.lengthDp,
                thicknessDp = config.thicknessDp,
                verticalPosPct = config.verticalPosPct,
                visibilityPct = config.visibilityPct,
                edgeInsetDp = config.edgeInsetDp,
                colorMode = config.colorMode,
                customColor = config.customColor
            )
            settings.handles[other.name.lowercase()] = copy
        }
        save()
    }

    fun getApiKey(): String = KeyVault.decrypt(securePrefs.getString(KEY_ENCRYPTED_API_KEY, "")) ?: ""

    fun setApiKey(plain: String): Boolean {
        if (plain.isBlank()) {
            clearApiKey()
            return true
        }
        val encrypted = KeyVault.encrypt(plain) ?: return false
        securePrefs.edit().putString(KEY_ENCRYPTED_API_KEY, encrypted).apply()
        return true
    }

    fun clearApiKey() {
        securePrefs.edit().remove(KEY_ENCRYPTED_API_KEY).apply()
    }

    /** Exports settings as JSON, including only the encrypted form of the API key. */
    fun exportBackup(): String {
        val root = JSONObject(serialize(settings))
        root.put("encryptedApiKey", securePrefs.getString(KEY_ENCRYPTED_API_KEY, ""))
        root.put("formatVersion", 1)
        return root.toString(2)
    }

    /** Imports a JSON backup. Returns null on success or a short error message. */
    fun importBackup(json: String): String? {
        return try {
            val root = JSONObject(json)
            require(root.getInt("formatVersion") == 1) { "Unsupported backup version" }
            val parsed = deserialize(root)
            val encryptedKey = root.optString("encryptedApiKey", "")
            settings = parsed
            securePrefs.edit().putString(KEY_ENCRYPTED_API_KEY, encryptedKey).apply()
            save()
            if (encryptedKey.isNotEmpty() && getApiKey().isEmpty()) {
                "Settings restored. The API key could not be decrypted on this device; re-enter it."
            } else null
        } catch (e: Exception) {
            "Backup could not be read: ${e.message}"
        }
    }

    private fun load(): AppSettings {
        val raw = prefs.getString(KEY_JSON, null) ?: return AppSettings().also { fillDefaults(it) }
        return try {
            deserialize(JSONObject(raw))
        } catch (_: Exception) {
            AppSettings().also { fillDefaults(it) }
        }
    }

    private fun fillDefaults(target: AppSettings) {
        for (side in Side.entries) {
            target.handles.putIfAbsent(side.name.lowercase(), HandleConfig())
            for (ctx in ContextKey.entries) {
                target.pies.putIfAbsent(
                    pieKey(side, ctx),
                    PieConfig(slices = Actions.defaultSlices(side))
                )
            }
        }
    }

    private fun serialize(s: AppSettings): String {
        val root = JSONObject().apply {
            put("masterEnabled", s.masterEnabled)
            put("themePreset", s.themePreset)
            put("pieSizeDp", s.pieSizeDp)
            put("menuTimeoutSeconds", s.menuTimeoutSeconds)
            put("haptics", s.haptics)
            put("syncHandleSizes", s.syncHandleSizes)
            put("launcherMode", s.launcherMode)
            put("keyboardLanguage", s.keyboardLanguage)
            put("aiBaseUrl", s.aiBaseUrl)
            put("aiModel", s.aiModel)
            put("appContextPackages", JSONArray(s.appContextPackages))

            val handles = JSONObject()
            for ((k, h) in s.handles) {
                handles.put(k, JSONObject().apply {
                    put("style", h.style)
                    put("lengthDp", h.lengthDp)
                    put("thicknessDp", h.thicknessDp)
                    put("verticalPosPct", h.verticalPosPct)
                    put("visibilityPct", h.visibilityPct)
                    put("stayAboveKeyboard", h.stayAboveKeyboard)
                    put("edgeInsetDp", h.edgeInsetDp)
                    put("colorMode", h.colorMode)
                    put("customColor", h.customColor)
                })
            }
            put("handles", handles)

            val pies = JSONObject()
            for ((k, p) in s.pies) {
                pies.put(k, JSONObject().apply {
                    put("innerColor", p.innerColor)
                    put("slices", JSONArray(p.slices))
                })
            }
            put("pies", pies)

            val c = s.cursor
            put("cursor", JSONObject().apply {
                put("color", c.color)
                put("trail", c.trail)
                put("speed", c.speed.toDouble())
                put("invertX", c.invertX)
                put("invertY", c.invertY)
                put("autoHideSeconds", c.autoHideSeconds)
                put("trackpadEnabled", c.trackpadEnabled)
                put("realMouseInjection", c.realMouseInjection)
            })
        }
        return root.toString()
    }

    private fun deserialize(root: JSONObject): AppSettings {
        val s = AppSettings()
        s.masterEnabled = root.optBoolean("masterEnabled", true)
        s.themePreset = root.optString("themePreset", "navbarplus")
        s.pieSizeDp = root.optInt("pieSizeDp", 150).coerceIn(95, 230)
        s.menuTimeoutSeconds = root.optInt("menuTimeoutSeconds", 5).coerceIn(2, 20)
        s.haptics = root.optBoolean("haptics", true)
        s.syncHandleSizes = root.optBoolean("syncHandleSizes", false)
        s.launcherMode = root.optString("launcherMode", "normal")
        s.keyboardLanguage = root.optString("keyboardLanguage", "English")
        s.aiBaseUrl = root.optString("aiBaseUrl", "")
        s.aiModel = root.optString("aiModel", "")
        val pkgs = root.optJSONArray("appContextPackages")
        if (pkgs != null) {
            for (i in 0 until pkgs.length()) s.appContextPackages.add(pkgs.getString(i))
        }

        val handles = root.optJSONObject("handles")
        if (handles != null) {
            for (side in Side.entries) {
                val key = side.name.lowercase()
                val h = handles.optJSONObject(key) ?: continue
                s.handles[key] = HandleConfig(
                    style = h.optString("style", "pill"),
                    lengthDp = h.optInt("lengthDp", 110).coerceIn(35, 220),
                    thicknessDp = h.optInt("thicknessDp", 12).coerceIn(5, 28),
                    verticalPosPct = h.optInt("verticalPosPct", 50).coerceIn(8, 92),
                    visibilityPct = h.optInt("visibilityPct", 100).coerceIn(15, 100),
                    stayAboveKeyboard = h.optBoolean("stayAboveKeyboard", true),
                    edgeInsetDp = h.optInt("edgeInsetDp", 24).coerceIn(12, 120),
                    colorMode = h.optString("colorMode", "theme"),
                    customColor = h.optInt("customColor", 0xFF5D4033.toInt())
                )
            }
        }

        val pies = root.optJSONObject("pies")
        if (pies != null) {
            val keys = pies.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val p = pies.optJSONObject(key) ?: continue
                val arr = p.optJSONArray("slices")
                val list = mutableListOf<String>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val id = arr.getString(i)
                        if (Actions.isValid(id)) list.add(id)
                    }
                }
                s.pies[key] = PieConfig(p.optInt("innerColor", DEFAULT_INNER_COLOR), list)
            }
        }

        root.optJSONObject("cursor")?.let { c ->
            s.cursor = CursorConfig(
                color = c.optInt("color", 0xFF5D4033.toInt()),
                trail = c.optBoolean("trail", true),
                speed = c.optDouble("speed", 1.0).toFloat().coerceIn(0.3f, 3.0f),
                invertX = c.optBoolean("invertX", false),
                invertY = c.optBoolean("invertY", false),
                autoHideSeconds = c.optInt("autoHideSeconds", 4).coerceIn(1, 30),
                trackpadEnabled = c.optBoolean("trackpadEnabled", true),
                realMouseInjection = c.optBoolean("realMouseInjection", true)
            )
        }
        fillDefaults(s)
        return s
    }

    companion object {
        private const val KEY_JSON = "settings_json"
        private const val KEY_ENCRYPTED_API_KEY = "ai_api_key_encrypted"
        const val DEFAULT_INNER_COLOR = 0xFF5D4033.toInt()

        @Volatile
        private var instance: SettingsStore? = null

        fun init(context: Context): SettingsStore {
            return instance ?: synchronized(this) {
                instance ?: SettingsStore(context).also { instance = it }
            }
        }

        fun get(): SettingsStore = instance ?: throw IllegalStateException("SettingsStore not initialized")
    }
}

/** AES-GCM encryption of the AI key using a non-biometric Android Keystore key. */
object KeyVault {
    private const val ALIAS = "raizo_ai_api_key_v1"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    fun encrypt(plain: String): String? = runCatching {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        // Let the provider generate a fresh random IV, then store it before the ciphertext.
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        val out = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + out.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(out, 0, combined, iv.size, out.size)
        Base64.encodeToString(combined, Base64.NO_WRAP)
    }.getOrNull()

    fun decrypt(encoded: String?): String? {
        if (encoded.isNullOrBlank()) return ""
        return runCatching {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size <= IV_BYTES) return ""
            val iv = combined.copyOfRange(0, IV_BYTES)
            val body = combined.copyOfRange(IV_BYTES, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(body), Charsets.UTF_8)
        }.getOrNull()
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val spec = KeyGenParameterSpec.Builder(
            ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .setUserAuthenticationRequired(false)
            .setInvalidatedByBiometricEnrollment(false)
            .build()
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(spec)
        return generator.generateKey()
    }
}

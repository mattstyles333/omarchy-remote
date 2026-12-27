package dev.mattstyles333.omarchyremote

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/** Stored credentials for one paired PC (tokens are never logged or passed to Blood). */
@Serializable
data class PairedPc(
    val id: String,
    val url: String,
    val deviceId: String,
    val deviceToken: String,
    val hostName: String,
)

/** Local persistent settings and multi-PC pairing credentials (never logged). */
class Prefs(context: Context) {
    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("omarchy_remote", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    init {
        migrateLegacyIfNeeded()
    }

    fun pairedPcs(): List<PairedPc> {
        val raw = sp.getString(KEY_PAIRED_PCS, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<PairedPc>>(raw) }
            .getOrDefault(emptyList())
            .filter { it.url.isNotBlank() && it.deviceToken.isNotBlank() }
    }

    val activePc: PairedPc?
        get() {
            val list = pairedPcs()
            if (list.isEmpty()) return null
            val chosen = sp.getString(KEY_ACTIVE_PC_ID, null).orEmpty()
            return list.firstOrNull { it.id == chosen } ?: list.first()
        }

    val activePcId: String
        get() = activePc?.id.orEmpty()

    val url: String
        get() = activePc?.url.orEmpty()

    val deviceToken: String
        get() = activePc?.deviceToken.orEmpty()

    val deviceId: String
        get() = activePc?.deviceId.orEmpty()

    var hostName: String
        get() = activePc?.hostName.orEmpty()
        set(value) {
            val clean = value.trim()
            val list = pairedPcs().toMutableList()
            val curId = activePcId
            val idx = list.indexOfFirst { it.id == curId }
            if (idx < 0 || list[idx].hostName == clean) return
            list[idx] = list[idx].copy(hostName = clean)
            persistPcs(list, curId)
        }

    var theme: String
        get() = normalizeTheme(sp.getString(KEY_THEME, "signal") ?: "signal")
        set(value) = sp.edit().putString(KEY_THEME, normalizeTheme(value)).apply()

    var sensitivity: Float
        get() = sp.getFloat(KEY_SENSITIVITY, 1.4f).coerceIn(0.4f, 4.0f)
        set(value) = sp.edit().putFloat(KEY_SENSITIVITY, value.coerceIn(0.4f, 4.0f)).apply()

    var naturalScroll: Boolean
        get() = sp.getBoolean(KEY_NATURAL_SCROLL, true)
        set(value) = sp.edit().putBoolean(KEY_NATURAL_SCROLL, value).apply()

    var haptics: Boolean
        get() = sp.getBoolean(KEY_HAPTICS, true)
        set(value) = sp.edit().putBoolean(KEY_HAPTICS, value).apply()

    val isPaired: Boolean
        get() = activePc != null

    fun savePairing(baseUrl: String, id: String, token: String, host: String): PairedPc {
        val cleanUrl = baseUrl.trim().trimEnd('/')
        val cleanHost = host.trim()
        val list = pairedPcs().toMutableList()
        val existingIdx = list.indexOfFirst { it.url.equals(cleanUrl, ignoreCase = true) }
        val saved = if (existingIdx >= 0) {
            val prev = list[existingIdx]
            val updated = prev.copy(
                url = cleanUrl,
                deviceId = id,
                deviceToken = token,
                hostName = cleanHost.ifBlank { prev.hostName },
            )
            list[existingIdx] = updated
            updated
        } else {
            val usedIds = list.map { it.id }.toSet()
            val entryId = when {
                id.isNotBlank() && id !in usedIds -> id
                else -> UUID.randomUUID().toString()
            }
            val added = PairedPc(
                id = entryId,
                url = cleanUrl,
                deviceId = id,
                deviceToken = token,
                hostName = cleanHost,
            )
            list.add(added)
            added
        }
        persistPcs(list, saved.id)
        return saved
    }

    fun selectPc(pcId: String): Boolean {
        val list = pairedPcs()
        val target = list.firstOrNull { it.id == pcId } ?: return false
        persistPcs(list, target.id)
        return true
    }

    fun removePc(pcId: String): Boolean {
        val list = pairedPcs().toMutableList()
        val removed = list.removeAll { it.id == pcId }
        if (!removed) return false
        val cur = sp.getString(KEY_ACTIVE_PC_ID, null).orEmpty()
        val nextActive = when {
            list.isEmpty() -> ""
            list.any { it.id == cur } -> cur
            else -> list.first().id
        }
        persistPcs(list, nextActive)
        return true
    }

    fun clearPairing() {
        val cur = activePcId
        if (cur.isNotBlank()) {
            removePc(cur)
        } else {
            persistPcs(emptyList(), "")
        }
    }

    private fun migrateLegacyIfNeeded() {
        if (pairedPcs().isNotEmpty()) {
            val list = pairedPcs()
            val cur = sp.getString(KEY_ACTIVE_PC_ID, null).orEmpty()
            if (cur.isBlank() || list.none { it.id == cur }) {
                persistPcs(list, list.first().id)
            }
            return
        }
        val legacyUrl = sp.getString(KEY_URL, "").orEmpty().trim().trimEnd('/')
        val legacyToken = sp.getString(KEY_DEVICE_TOKEN, "").orEmpty()
        if (legacyUrl.isBlank() || legacyToken.isBlank()) return
        val legacyId = sp.getString(KEY_DEVICE_ID, "").orEmpty()
        val legacyHost = sp.getString(KEY_HOST_NAME, "").orEmpty().trim()
        val entry = PairedPc(
            id = legacyId.ifBlank { UUID.randomUUID().toString() },
            url = legacyUrl,
            deviceId = legacyId,
            deviceToken = legacyToken,
            hostName = legacyHost,
        )
        persistPcs(listOf(entry), entry.id)
    }

    private fun persistPcs(list: List<PairedPc>, activeId: String) {
        val editor = sp.edit()
        if (list.isEmpty()) {
            editor.remove(KEY_PAIRED_PCS)
            editor.remove(KEY_ACTIVE_PC_ID)
            editor.remove(KEY_URL)
            editor.remove(KEY_DEVICE_ID)
            editor.remove(KEY_DEVICE_TOKEN)
            editor.remove(KEY_HOST_NAME)
        } else {
            val active = list.firstOrNull { it.id == activeId } ?: list.first()
            editor.putString(KEY_PAIRED_PCS, json.encodeToString(list))
            editor.putString(KEY_ACTIVE_PC_ID, active.id)
            editor.putString(KEY_URL, active.url)
            editor.putString(KEY_DEVICE_ID, active.deviceId)
            editor.putString(KEY_DEVICE_TOKEN, active.deviceToken)
            editor.putString(KEY_HOST_NAME, active.hostName)
        }
        editor.apply()
    }

    companion object {
        private const val KEY_PAIRED_PCS = "paired_pcs"
        private const val KEY_ACTIVE_PC_ID = "active_pc_id"
        private const val KEY_URL = "url"
        private const val KEY_DEVICE_TOKEN = "device_token"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_HOST_NAME = "host_name"
        private const val KEY_THEME = "theme"
        private const val KEY_SENSITIVITY = "sensitivity"
        private const val KEY_NATURAL_SCROLL = "natural_scroll"
        private const val KEY_HAPTICS = "haptics"

        private fun normalizeTheme(value: String): String = when (value) {
            "signal", "land", "glass" -> value
            else -> "signal"
        }
    }
}

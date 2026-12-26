package dev.mattstyles333.omarchyremote

import android.content.Context
import android.content.SharedPreferences

/** Local persistent settings and pairing credentials (never logged). */
class Prefs(context: Context) {
    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("omarchy_remote", Context.MODE_PRIVATE)

    var url: String
        get() = sp.getString(KEY_URL, "") ?: ""
        set(value) = sp.edit().putString(KEY_URL, value.trim().trimEnd('/')).apply()

    var deviceToken: String
        get() = sp.getString(KEY_DEVICE_TOKEN, "") ?: ""
        set(value) = sp.edit().putString(KEY_DEVICE_TOKEN, value).apply()

    var deviceId: String
        get() = sp.getString(KEY_DEVICE_ID, "") ?: ""
        set(value) = sp.edit().putString(KEY_DEVICE_ID, value).apply()

    var hostName: String
        get() = sp.getString(KEY_HOST_NAME, "") ?: ""
        set(value) = sp.edit().putString(KEY_HOST_NAME, value).apply()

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
        get() = url.isNotBlank() && deviceToken.isNotBlank()

    fun savePairing(baseUrl: String, id: String, token: String, host: String) {
        sp.edit()
            .putString(KEY_URL, baseUrl.trim().trimEnd('/'))
            .putString(KEY_DEVICE_ID, id)
            .putString(KEY_DEVICE_TOKEN, token)
            .putString(KEY_HOST_NAME, host)
            .apply()
    }

    fun clearPairing() {
        sp.edit()
            .remove(KEY_URL)
            .remove(KEY_DEVICE_ID)
            .remove(KEY_DEVICE_TOKEN)
            .remove(KEY_HOST_NAME)
            .apply()
    }

    companion object {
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

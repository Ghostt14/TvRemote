package com.openremote.app.data

import android.content.Context
import com.openremote.app.model.*
import org.json.JSONObject

/** Remembers only the last-used TV (for silent reconnect), settings and input names. Pairing tokens will live here too. */
class TvStore(ctx: Context) {
    private val p = ctx.getSharedPreferences("openremote", Context.MODE_PRIVATE)

    fun loadLast(): Tv? {
        val raw = p.getString("lastTv", null) ?: return null
        return try {
            val o = JSONObject(raw)
            Tv(
                o.getString("id"), o.getString("name"), o.getString("ip"),
                runCatching { Brand.valueOf(o.getString("brand")) }.getOrDefault(Brand.UNKNOWN),
                o.optString("model"), o.optString("mac")
            )
        } catch (e: Exception) { null }
    }

    fun saveLast(tv: Tv) {
        val o = JSONObject().put("id", tv.id).put("name", tv.name).put("ip", tv.ip)
            .put("brand", tv.brand.name).put("model", tv.model).put("mac", tv.mac)
        p.edit().putString("lastTv", o.toString()).apply()
    }

    fun loadSettings() = Settings(
        volumeSlider = p.getBoolean("volumeSlider", false),
        haptics = p.getBoolean("haptics", true),
        autoConnect = p.getBoolean("autoConnect", true),
        hardwareVolume = p.getBoolean("hardwareVolume", true),
        gyroSens = p.getFloat("gyroSens", 1f),
        trackpadSens = p.getFloat("trackpadSens", 1f)
    )

    fun saveSettings(s: Settings) = p.edit()
        .putBoolean("volumeSlider", s.volumeSlider).putBoolean("haptics", s.haptics)
        .putBoolean("autoConnect", s.autoConnect).putBoolean("hardwareVolume", s.hardwareVolume)
        .putFloat("gyroSens", s.gyroSens).putFloat("trackpadSens", s.trackpadSens).apply()

    fun loadInputs(): Map<Int, InputConfig> = (1..6).associateWith {
        val d = defaultInput(it)
        InputConfig(p.getString("in_name_$it", d.name) ?: d.name, p.getString("in_icon_$it", d.iconId) ?: d.iconId)
    }

    fun saveInput(i: Int, c: InputConfig) =
        p.edit().putString("in_name_$i", c.name).putString("in_icon_$i", c.iconId).apply()

    /** Pairing tokens / client keys, one per TV. Reused silently so there is no pairing after the first time. */
    fun token(id: String): String? = p.getString("token_$id", null)
    fun saveToken(id: String, token: String) = p.edit().putString("token_$id", token).apply()

    fun loadPinnedApps(tvId: String): List<String> =
        (p.getString("pin_apps_$tvId", "") ?: "").split("\n").filter { it.isNotBlank() }

    fun savePinnedApps(tvId: String, list: List<String>) =
        p.edit().putString("pin_apps_$tvId", list.joinToString("\n")).apply()

    fun loadPinnedInputs(): List<Int> =
        p.getString("pin_inputs", null)?.split(",")?.mapNotNull { it.toIntOrNull() } ?: listOf(1, 2, 3, 4)

    fun savePinnedInputs(list: List<Int>) = p.edit().putString("pin_inputs", list.joinToString(",")).apply()

    fun clearToken(id: String) = p.edit().remove("token_$id").apply()

    /** Small private blobs (the phone's own certificate for Android TV). */
    fun blob(key: String): String? = p.getString("blob_$key", null)
    fun saveBlob(key: String, value: String) = p.edit().putString("blob_$key", value).apply()
}

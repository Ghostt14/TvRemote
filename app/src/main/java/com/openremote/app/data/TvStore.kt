package com.openremote.app.data

import android.content.Context
import com.openremote.app.model.*
import org.json.JSONArray
import org.json.JSONObject

/** Remembers TVs, the last used TV and settings. Pairing credentials (tokens/certs) will live here too. */
class TvStore(ctx: Context) {
    private val p = ctx.getSharedPreferences("openremote", Context.MODE_PRIVATE)

    fun loadTvs(): List<Tv> = try {
        val a = JSONArray(p.getString("tvs", "[]"))
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Tv(
                o.getString("id"), o.getString("name"), o.getString("ip"),
                runCatching { Brand.valueOf(o.getString("brand")) }.getOrDefault(Brand.UNKNOWN),
                o.optString("model"), o.optString("mac")
            )
        }
    } catch (e: Exception) { emptyList() }

    fun saveTvs(list: List<Tv>) {
        val a = JSONArray()
        list.forEach {
            a.put(JSONObject().put("id", it.id).put("name", it.name).put("ip", it.ip)
                .put("brand", it.brand.name).put("model", it.model).put("mac", it.mac))
        }
        p.edit().putString("tvs", a.toString()).apply()
    }

    fun lastId(): String? = p.getString("last", null)
    fun saveLast(id: String) = p.edit().putString("last", id).apply()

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

    fun loadHdmi(): Map<Int, HdmiDevice> = (1..6).associateWith {
        runCatching { HdmiDevice.valueOf(p.getString("hdmi_$it", "GENERIC")!!) }.getOrDefault(HdmiDevice.GENERIC)
    }

    fun saveHdmi(index: Int, d: HdmiDevice) = p.edit().putString("hdmi_$index", d.name).apply()
}

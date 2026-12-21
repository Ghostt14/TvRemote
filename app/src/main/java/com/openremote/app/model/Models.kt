package com.openremote.app.model

import com.openremote.app.R

enum class Brand(val label: String) {
    ROKU("Roku"),
    ANDROID_TV("Android / Google TV"),
    FIRE_TV("Fire TV"),
    SAMSUNG("Samsung"),
    LG("LG webOS"),
    VIZIO("Vizio"),
    DEMO("Demo"),
    UNKNOWN("Unknown")
}

data class Tv(
    val id: String,
    val name: String,
    val ip: String,
    val brand: Brand,
    val model: String = "",
    val mac: String = ""
)

enum class Key {
    UP, DOWN, LEFT, RIGHT, OK, BACK, HOME, MUTE,
    VOL_UP, VOL_DOWN, CH_UP, CH_DOWN, POWER, MIC, MENU, PREV, PLAY_PAUSE, NEXT
}

enum class ControlMode { DPAD, TRACKPAD, GYRO }

data class Settings(
    val volumeSlider: Boolean = false,
    val haptics: Boolean = true,
    val autoConnect: Boolean = true,
    val hardwareVolume: Boolean = true,
    val gyroSens: Float = 1f,
    val trackpadSens: Float = 1f
)

/** What the user calls an input and which icon it shows. Inputs: 1..4 HDMI, 5 tuner, 6 AV. */
data class InputConfig(val name: String, val iconId: String)

fun defaultInput(i: Int) = when (i) {
    5 -> InputConfig("Tuner", "antenna")
    6 -> InputConfig("AV", "av")
    else -> InputConfig("HDMI $i", "hdmi")
}

sealed interface ConnState {
    object Idle : ConnState
    object Connecting : ConnState
    /** The TV is showing a pairing code; ask the user for it. hex = letters A-F allowed. */
    data class NeedsPin(val digits: Int, val hex: Boolean) : ConnState
    data class Connected(val note: String) : ConnState
    data class Failed(val reason: String) : ConnState
}

/** Per-platform ids. These come from public lists and should be verified on real TVs. */
data class AppEntry(
    val name: String,
    val color: Long,
    val rokuId: String? = null,
    val androidPkg: String? = null,
    val icon: Int? = null,
    val samsungId: String? = null,
    val lgId: String? = null,
    val fireTvPkg: String? = null,
    val appLink: String? = null
)

/** An app that is really installed on the connected TV. */
data class TvApp(
    val id: String,
    val name: String,
    val iconUrl: String? = null,
    val extra: String = ""
)

object Catalog {
    val netflix = AppEntry("Netflix", 0xFFE50914, "12", "com.netflix.ninja", R.drawable.si_netflix,
        samsungId = "11101200001", lgId = "netflix", appLink = "https://www.netflix.com/title")
    val youtube = AppEntry("YouTube", 0xFFFF0000, "837", "com.google.android.youtube.tv", R.drawable.si_youtube,
        samsungId = "111299001912", lgId = "youtube.leanback.v4", fireTvPkg = "com.amazon.firetv.youtube", appLink = "https://www.youtube.com")
    val prime = AppEntry("Prime Video", 0xFF00A8E1, "13", "com.amazon.amazonvideo.livingroom", R.drawable.si_primevideo,
        samsungId = "3201910019365", lgId = "amazon", fireTvPkg = "com.amazon.firebat", appLink = "https://app.primevideo.com")
    val disney = AppEntry("Disney+", 0xFF113CCF, "291097", "com.disney.disneyplus",
        samsungId = "3201901017640", lgId = "com.disney.disneyplus-prod", appLink = "https://www.disneyplus.com")
    val spotify = AppEntry("Spotify", 0xFF1DB954, "22297", "com.spotify.tv.android", R.drawable.si_spotify,
        samsungId = "3201606009684", lgId = "spotify-beehive", appLink = "https://open.spotify.com")

    val featured = listOf(netflix, youtube, prime, disney, spotify)

    val all = featured + listOf(
        AppEntry("Hulu", 0xFF1CE783, "2285", "com.hulu.plus", R.drawable.si_hulu, samsungId = "3201601007625", lgId = "hulu", appLink = "https://www.hulu.com"),
        AppEntry("Max", 0xFF5822B4, "61322", "com.wbd.stream", R.drawable.si_max),
        AppEntry("Plex", 0xFFE5A00D, "13535", "com.plexapp.android", R.drawable.si_plex, samsungId = "3201512006963"),
        AppEntry("Apple TV", 0xFF555555, "551012", null, R.drawable.si_appletv, samsungId = "3201807016597", lgId = "com.apple.appletv"),
        AppEntry("Paramount+", 0xFF0064FF, "31440", null, R.drawable.si_paramountplus),
        AppEntry("Peacock", 0xFF222222, "593099"),
        AppEntry("Tubi", 0xFFFA4616, "41468", null, R.drawable.si_tubi),
        AppEntry("Pluto TV", 0xFF3A3A8C, "74519"),
        AppEntry("Crunchyroll", 0xFFF47521, "2595", null, R.drawable.si_crunchyroll),
        AppEntry("Twitch", 0xFF9146FF, "50539", null, R.drawable.si_twitch)
    )

    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** Finds our logo/colour for an app name reported by a TV. */
    fun match(name: String): AppEntry? {
        val n = norm(name)
        if (n.isEmpty()) return null
        return all.firstOrNull { norm(it.name) == n }
            ?: all.firstOrNull { val c = norm(it.name); n.length >= 5 && (n.startsWith(c) || c.startsWith(n)) }
    }

    fun byPackage(pkg: String): AppEntry? = all.firstOrNull { it.androidPkg == pkg || it.fireTvPkg == pkg }

    /** Popular apps first. */
    fun rank(name: String): Int {
        val m = match(name) ?: return 1000
        val i = featured.indexOf(m)
        return if (i >= 0) i else 100 + all.indexOf(m)
    }
}

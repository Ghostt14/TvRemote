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
    VOL_UP, VOL_DOWN, CH_UP, CH_DOWN, POWER, MIC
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
    data class Connected(val note: String) : ConnState
    data class Failed(val reason: String) : ConnState
}

/** Per-platform ids. Roku ids / Android package names should be verified on real devices. */
data class AppEntry(
    val name: String,
    val color: Long,
    val rokuId: String? = null,
    val androidPkg: String? = null,
    val icon: Int? = null
)

object Catalog {
    val netflix = AppEntry("Netflix", 0xFFE50914, "12", "com.netflix.ninja", R.drawable.si_netflix)
    val youtube = AppEntry("YouTube", 0xFFFF0000, "837", "com.google.android.youtube.tv", R.drawable.si_youtube)
    val prime = AppEntry("Prime Video", 0xFF00A8E1, "13", "com.amazon.amazonvideo.livingroom", R.drawable.si_primevideo)
    val disney = AppEntry("Disney+", 0xFF113CCF, "291097", "com.disney.disneyplus")
    val spotify = AppEntry("Spotify", 0xFF1DB954, "22297", "com.spotify.tv.android", R.drawable.si_spotify)

    val featured = listOf(netflix, youtube, prime, disney, spotify)

    val all = featured + listOf(
        AppEntry("Hulu", 0xFF1CE783, "2285", "com.hulu.livingroomplus", R.drawable.si_hulu),
        AppEntry("Max", 0xFF5822B4, "61322", "com.wbd.stream", R.drawable.si_max),
        AppEntry("Plex", 0xFFE5A00D, "13535", "com.plexapp.android", R.drawable.si_plex),
        AppEntry("Apple TV", 0xFF555555, "551012", null, R.drawable.si_appletv),
        AppEntry("Paramount+", 0xFF0064FF, "31440", null, R.drawable.si_paramountplus),
        AppEntry("Peacock", 0xFF222222, "593099"),
        AppEntry("Tubi", 0xFFFA4616, "41468", null, R.drawable.si_tubi),
        AppEntry("Pluto TV", 0xFF3A3A8C, "74519"),
        AppEntry("Crunchyroll", 0xFFF47521, "2595", null, R.drawable.si_crunchyroll),
        AppEntry("Twitch", 0xFF9146FF, "50539", null, R.drawable.si_twitch)
    )
}

package com.openremote.app.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.openremote.app.R

/** Icon presets for inputs: brand logos (Simple Icons, CC0) plus a few generic Material ones. */
class InputIcon(val id: String, val label: String, val res: Int? = null, val vec: ImageVector? = null)

object InputIcons {
    val all = listOf(
        InputIcon("hdmi", "HDMI", vec = Icons.Default.SettingsInputHdmi),
        InputIcon("playstation", "PlayStation", R.drawable.si_playstation),
        InputIcon("xbox", "Xbox", R.drawable.si_xbox),
        InputIcon("switch", "Switch", R.drawable.si_nintendoswitch),
        InputIcon("steam", "Steam", R.drawable.si_steam),
        InputIcon("sega", "Sega", R.drawable.si_sega),
        InputIcon("retro", "RetroArch", R.drawable.si_retroarch),
        InputIcon("appletv", "Apple TV", R.drawable.si_appletv),
        InputIcon("firetv", "Fire TV", R.drawable.si_amazonfiretv),
        InputIcon("googletv", "Google TV", R.drawable.si_googletv),
        InputIcon("chromecast", "Chromecast", R.drawable.si_chromecast),
        InputIcon("roku", "Roku", R.drawable.si_roku),
        InputIcon("kodi", "Kodi", R.drawable.si_kodi),
        InputIcon("plex", "Plex", R.drawable.si_plex),
        InputIcon("nvidia", "Nvidia", R.drawable.si_nvidia),
        InputIcon("pi", "Raspberry Pi", R.drawable.si_raspberrypi),
        InputIcon("windows", "Windows PC", R.drawable.si_windows11),
        InputIcon("pc", "Computer", vec = Icons.Default.Computer),
        InputIcon("game", "Console", vec = Icons.Default.SportsEsports),
        InputIcon("cable", "Cable box", vec = Icons.Default.LiveTv),
        InputIcon("stream", "Streamer", vec = Icons.Default.Cast),
        InputIcon("tv", "TV", vec = Icons.Default.Tv),
        InputIcon("antenna", "Antenna", vec = Icons.Default.SettingsInputAntenna),
        InputIcon("av", "AV", vec = Icons.Default.Cable),
        InputIcon("speaker", "Sound", vec = Icons.Default.Speaker)
    )

    fun get(id: String): InputIcon = all.firstOrNull { it.id == id } ?: all.first()
}

@Composable
fun InputIconView(icon: InputIcon, size: Dp = 20.dp, tint: Color = Color.White) {
    val m = Modifier.size(size)
    if (icon.res != null) Icon(painterResource(icon.res), icon.label, modifier = m, tint = tint)
    else Icon(icon.vec!!, icon.label, modifier = m, tint = tint)
}

package com.openremote.app.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Bg = Color(0xFF12151A)
val Panel = Color(0xFF1E232B)
val Panel2 = Color(0xFF2B323D)
val Accent = Color(0xFF8FA8FF)
val Dim = Color(0xFF8A93A3)
val Danger = Color(0xFFFF6B6B)
val Good = Color(0xFF5FD38D)
val Warn = Color(0xFFFFC857)
val PinBlue = Color(0xFF7CC8FF)

@Composable
fun OpenRemoteTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            onPrimary = Color(0xFF0B1020),
            background = Bg,
            surface = Panel,
            onSurface = Color.White,
            surfaceVariant = Panel2,
            onSurfaceVariant = Dim
        ),
        content = {
            Surface(Modifier.fillMaxSize(), color = Bg, contentColor = Color.White, content = content)
        }
    )
}

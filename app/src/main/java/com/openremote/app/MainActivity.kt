package com.openremote.app

import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.openremote.app.model.Key
import com.openremote.app.ui.OpenRemoteTheme
import com.openremote.app.ui.RemoteApp

class MainActivity : ComponentActivity() {
    private val vm: RemoteViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(0xFF12151A.toInt())
        )
        setContent { OpenRemoteTheme { RemoteApp(vm) } }
    }

    // Phone volume buttons control the TV volume (can be turned off in settings).
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (vm.settings.value.hardwareVolume) {
            when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP -> { vm.key(Key.VOL_UP); return true }
                KeyEvent.KEYCODE_VOLUME_DOWN -> { vm.key(Key.VOL_DOWN); return true }
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}

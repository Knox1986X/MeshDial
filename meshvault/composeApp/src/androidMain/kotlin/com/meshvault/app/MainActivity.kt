package com.meshvault.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.meshvault.app.core.AppEnv
import com.meshvault.app.core.Bridge

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val bridge = AndroidBridge(this).also { it.register() }
        Bridge.install(bridge)
        AppEnv.init(filesDir, bridge.name)

        // Сейф не должен попадать в скриншоты и в превью системного свитчера задач.
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE,
        )

        setContent { App() }
    }
}

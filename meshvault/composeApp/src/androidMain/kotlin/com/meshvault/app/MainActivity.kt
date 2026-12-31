package com.meshvault.app

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.meshvault.app.core.AppEnv

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppEnv.init(filesDir, "Android ${Build.VERSION.RELEASE} · ${Build.MANUFACTURER} ${Build.MODEL}")

        // Сейф не должен попадать в скриншоты и в превью системного свитчера задач.
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE,
        )

        setContent { App() }
    }
}

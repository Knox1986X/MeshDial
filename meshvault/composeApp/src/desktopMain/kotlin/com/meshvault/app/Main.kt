package com.meshvault.app

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.meshvault.app.core.AppEnv
import java.io.File

fun main() {
    val os = System.getProperty("os.name") ?: "Desktop"
    val home = System.getProperty("user.home") ?: "."
    AppEnv.init(File(home, ".meshvault"), "Desktop · $os")

    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "MeshVault",
            state = rememberWindowState(size = DpSize(430.dp, 880.dp)),
        ) {
            App()
        }
    }
}

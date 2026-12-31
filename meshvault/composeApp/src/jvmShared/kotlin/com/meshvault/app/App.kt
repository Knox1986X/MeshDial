package com.meshvault.app

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.meshvault.app.core.VaultSession
import com.meshvault.app.core.VaultStore
import com.meshvault.app.ui.LockScreen
import com.meshvault.app.ui.MainShell
import com.meshvault.app.ui.Mesh
import com.meshvault.app.ui.MeshVaultTheme

@Composable
fun App() {
    MeshVaultTheme {
        val store = remember { VaultStore() }
        var session by remember { mutableStateOf<VaultSession?>(null) }
        val current = session

        Surface(color = Mesh.Ink, modifier = Modifier.fillMaxSize()) {
            if (current == null) {
                LockScreen(store = store, onUnlocked = { session = it })
            } else {
                MainShell(session = current, onLock = {
                    current.close()
                    session = null
                })
            }
        }
    }
}

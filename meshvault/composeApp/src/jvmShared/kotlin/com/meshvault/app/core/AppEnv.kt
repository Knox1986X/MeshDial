package com.meshvault.app.core

import java.io.File

/**
 * Минимальный мостик между общим UI и платформой: где лежат данные и как называется платформа.
 * Android и Desktop — оба JVM, поэтому вся логика одна; различаются только эти два значения.
 */
object AppEnv {
    @Volatile
    var platformName: String = "Desktop"
        private set

    @Volatile
    var dataDir: File = File(System.getProperty("user.home") ?: ".", ".meshvault")
        private set

    fun init(dir: File, name: String) {
        dataDir = dir
        platformName = name
        if (!dir.exists()) dir.mkdirs()
    }
}

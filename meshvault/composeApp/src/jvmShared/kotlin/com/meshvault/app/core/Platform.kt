package com.meshvault.app.core

import androidx.compose.ui.graphics.ImageBitmap

/** Файл, выбранный пользователем в системном диалоге. */
data class PickedFile(val name: String, val bytes: ByteArray)

/**
 * Платформенный мост: то немногое, что нельзя написать один раз на все три платформы.
 * Реализации — AndroidBridge (SAF + BitmapFactory) и DesktopBridge (AWT FileDialog + ImageIO).
 * Устанавливается в точке входа до запуска UI.
 */
interface PlatformBridge {
    val name: String

    /** Умеет ли платформа работать с облаком «как папка» (нужен файловый пикер каталога). */
    val supportsFolderCloud: Boolean

    /** Выбрать каталог облака; null, если пользователь отменил или платформа не умеет. */
    fun pickCloudFolder(): String?

    /** Открыть системный выбор файлов; результат придёт в [Bridge.deliverImport]. */
    fun launchImport()

    /** Сжать картинку до превью (JPEG/WebP) — это и уйдёт в облако как мини-блоб. */
    fun makeThumbnail(bytes: ByteArray, maxSize: Int): ByteArray?

    /** Декодировать байты в картинку для показа (с даунскейлом до maxSize). */
    fun decodeImage(bytes: ByteArray, maxSize: Int): ImageBitmap?
}

object Bridge {
    private var impl: PlatformBridge? = null

    var importListener: ((List<PickedFile>) -> Unit)? = null

    val current: PlatformBridge
        get() = impl ?: error("PlatformBridge не установлен: см. MainActivity / Main.kt")

    fun install(bridge: PlatformBridge) {
        impl = bridge
    }

    fun deliverImport(files: List<PickedFile>) {
        importListener?.invoke(files)
    }
}

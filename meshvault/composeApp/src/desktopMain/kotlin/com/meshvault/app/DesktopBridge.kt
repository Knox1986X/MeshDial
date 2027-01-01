package com.meshvault.app

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.meshvault.app.core.Bridge
import com.meshvault.app.core.PickedFile
import com.meshvault.app.core.PlatformBridge
import java.awt.FileDialog
import java.awt.Frame
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import javax.swing.JFileChooser

/** Desktop-реализация моста (Linux/Windows): AWT-диалог и ImageIO. */
class DesktopBridge(override val name: String) : PlatformBridge {

    override val supportsFolderCloud: Boolean = true

    override fun pickCloudFolder(): String? {
        val chooser = JFileChooser().apply {
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            dialogTitle = "Папка облака (Google Drive / MEGA / Яндекс.Диск)"
        }
        return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
            chooser.selectedFile?.absolutePath
        } else {
            null
        }
    }

    override fun launchImport() {
        val dialog = FileDialog(null as Frame?, "Выберите файлы для сейфа", FileDialog.LOAD)
        dialog.isMultipleMode = true
        dialog.isVisible = true
        val picked = dialog.files
            ?.mapNotNull { file -> runCatching { PickedFile(file.name, file.readBytes()) }.getOrNull() }
            ?: emptyList()
        if (picked.isNotEmpty()) Bridge.deliverImport(picked)
    }

    override fun makeThumbnail(bytes: ByteArray, maxSize: Int): ByteArray? = runCatching {
        val source = ImageIO.read(ByteArrayInputStream(bytes)) ?: return null
        val scaled = scale(source, maxSize)
        val out = ByteArrayOutputStream()
        if (!ImageIO.write(scaled, "jpg", out)) return null
        out.toByteArray()
    }.getOrNull()

    override fun decodeImage(bytes: ByteArray, maxSize: Int): ImageBitmap? = runCatching {
        val source = ImageIO.read(ByteArrayInputStream(bytes)) ?: return null
        scale(source, maxSize).toComposeImageBitmap()
    }.getOrNull()

    private fun scale(source: BufferedImage, maxSize: Int): BufferedImage {
        val factor = minOf(
            maxSize.toFloat() / source.width,
            maxSize.toFloat() / source.height,
            1f,
        )
        val width = (source.width * factor).toInt().coerceAtLeast(1)
        val height = (source.height * factor).toInt().coerceAtLeast(1)
        val out = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val g = out.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        g.drawImage(source, 0, 0, width, height, null)
        g.dispose()
        return out
    }
}

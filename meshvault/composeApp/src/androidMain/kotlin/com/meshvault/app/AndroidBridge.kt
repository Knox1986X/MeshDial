package com.meshvault.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.meshvault.app.core.Bridge
import com.meshvault.app.core.PickedFile
import com.meshvault.app.core.PlatformBridge
import java.io.ByteArrayOutputStream

/**
 * Android-реализация моста: SAF-пикер (без разрешений на хранилище) и BitmapFactory.
 * Регистрация launcher'а — в Activity, до STARTED (требование Activity Result API).
 */
class AndroidBridge(private val activity: ComponentActivity) : PlatformBridge {

    override val name: String =
        "Android ${Build.VERSION.RELEASE} · ${Build.MANUFACTURER} ${Build.MODEL}"

    private var launcher: ActivityResultLauncher<Array<String>>? = null

    // SAF-дерево для папки облака — следующий шаг; пока на Android облако только через Drive REST.
    override val supportsFolderCloud: Boolean = false

    override fun pickCloudFolder(): String? = null

    fun register() {
        launcher = activity.registerForActivityResult(
            ActivityResultContracts.OpenMultipleDocuments(),
        ) { uris ->
            val files = uris.mapNotNull { readUri(it) }
            if (files.isNotEmpty()) Bridge.deliverImport(files)
        }
    }

    private fun readUri(uri: Uri): PickedFile? = runCatching {
        val resolver = activity.contentResolver
        val name = resolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        } ?: "file"
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
        PickedFile(name, bytes)
    }.getOrNull()

    override fun launchImport() {
        launcher?.launch(arrayOf("*/*"))
    }

    override fun makeThumbnail(bytes: ByteArray, maxSize: Int): ByteArray? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxSize && bounds.outHeight / (sample * 2) >= maxSize) {
            sample *= 2
        }
        val decoded = BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return null

        val scale = minOf(
            maxSize.toFloat() / decoded.width,
            maxSize.toFloat() / decoded.height,
            1f,
        )
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).toInt().coerceAtLeast(1),
                (decoded.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            decoded
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 80, out)
        out.toByteArray()
    }.getOrNull()

    override fun decodeImage(bytes: ByteArray, maxSize: Int): ImageBitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxSize && bounds.outHeight / (sample * 2) >= maxSize) {
            sample *= 2
        }
        BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample },
        )?.asImageBitmap()
    }.getOrNull()
}

package com.meshvault.app.core

enum class VaultKind(val label: String, val glyph: String) {
    PHOTO("Фото", "🖼"),
    VIDEO("Видео", "🎬"),
    DOC("Документ", "📄"),
    NOTE("Заметка", "🗒"),
    KEY("Секрет", "🔑"),
}

/**
 * Запись сейфа. Если [chunks] не пуст — это файл, содержимое лежит в блобах по адресам.
 * Если пуст — это просто запись (заметка/секрет), текст хранится в [note].
 */
data class FileMeta(
    val id: String,
    val title: String,
    val kind: VaultKind,
    val size: Long,
    val addedAt: Long,
    /** Время последнего изменения записи — по нему разрешаются конфликты при синхронизации. */
    val updatedAt: Long = addedAt,
    val chunks: List<String>,
    val thumb: String?,
    val mime: String,
    val note: String = "",
) {
    val isFile: Boolean get() = chunks.isNotEmpty()

    fun subtitle(): String = when {
        isFile -> listOf(kind.label, humanSize(size), "${chunks.size} чанк(ов)").joinToString(" · ")
        else -> listOf(kind.label, note.ifEmpty { "запись" }).joinToString(" · ")
    }
}

fun humanSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes Б"
    val units = listOf("КБ", "МБ", "ГБ", "ТБ")
    var value = bytes.toDouble() / 1024
    var unitIndex = 0
    while (value >= 1024 && unitIndex < units.lastIndex) {
        value /= 1024
        unitIndex++
    }
    val rounded = (value * 10).toInt() / 10.0
    return "$rounded ${units[unitIndex]}"
}

fun guessKind(fileName: String): VaultKind {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "jpg", "jpeg", "png", "webp", "heic", "heif", "gif", "bmp", "avif" -> VaultKind.PHOTO
        "mp4", "mkv", "mov", "webm", "avi", "3gp", "m4v" -> VaultKind.VIDEO
        "txt", "md", "pdf", "doc", "docx", "xls", "xlsx", "zip", "7z", "rar" -> VaultKind.DOC
        else -> VaultKind.DOC
    }
}

fun guessMime(fileName: String): String {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "heic", "heif" -> "image/heic"
        "gif" -> "image/gif"
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "mov" -> "video/quicktime"
        "pdf" -> "application/pdf"
        "txt", "md" -> "text/plain"
        else -> "application/octet-stream"
    }
}

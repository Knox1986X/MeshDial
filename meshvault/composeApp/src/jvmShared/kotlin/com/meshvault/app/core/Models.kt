package com.meshvault.app.core

enum class VaultKind(val label: String, val glyph: String) {
    PHOTO("Фото", "🖼"),
    VIDEO("Видео", "🎬"),
    DOC("Документ", "📄"),
    NOTE("Заметка", "🗒"),
    KEY("Секрет", "🔑"),
}

data class VaultItem(
    val id: String,
    val title: String,
    val kind: VaultKind,
    val sizeText: String,
    val addedAt: Long,
)

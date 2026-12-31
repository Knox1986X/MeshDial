package com.meshvault.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meshvault.app.core.AppEnv
import com.meshvault.app.core.Crypto
import com.meshvault.app.core.VaultItem
import com.meshvault.app.core.VaultKind
import com.meshvault.app.core.VaultSession
import com.meshvault.app.core.VaultStore

// ─────────────────────────────── разблокировка ───────────────────────────────

@Composable
fun LockScreen(store: VaultStore, onUnlocked: (VaultSession) -> Unit) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val firstRun = remember { !store.exists() }

    fun submit() {
        if (pin.length < VaultStore.MIN_PIN) {
            error = "Минимум ${VaultStore.MIN_PIN} цифры"
            return
        }
        val attempt = runCatching { if (firstRun) store.create(pin) else store.unlock(pin) }
        val opened = attempt.getOrNull()
        if (opened == null) {
            error = attempt.exceptionOrNull()?.message ?: "Неверный PIN"
            pin = ""
        } else {
            error = null
            onUnlocked(opened)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(18.dp))
        Box(
            Modifier.size(72.dp).clip(RoundedCornerShape(24.dp)).background(Mesh.Grad),
            contentAlignment = Alignment.Center,
        ) { Text("🔒", fontSize = 30.sp) }
        Spacer(Modifier.height(12.dp))
        Text("MeshVault", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Mesh.Text)
        Spacer(Modifier.height(3.dp))
        Text(
            if (firstRun) "Новый сейф · задайте PIN" else "Личный сейф",
            fontSize = 12.sp,
            color = Mesh.Dim,
        )
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            repeat(6) { index ->
                val filled = index < pin.length
                Box(
                    Modifier
                        .size(11.dp)
                        .clip(CircleShape)
                        .background(if (filled) Mesh.Mint else Color.Transparent)
                        .border(1.5.dp, if (filled) Mesh.Mint else Mesh.Dim2, CircleShape),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            error ?: if (firstRun) "PIN создаст сейф при первом входе" else "Введите PIN",
            fontSize = 12.sp,
            color = if (error != null) Mesh.Danger else Mesh.Dim2,
        )
        Spacer(Modifier.weight(1f))
        Keypad(
            onDigit = { digit ->
                if (pin.length < 12) {
                    pin += digit
                    error = null
                }
            },
            onBack = { pin = pin.dropLast(1) },
            onOk = { submit() },
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "key derivation: ${Crypto.KDF_NAME} · шифр: AES-256-GCM · данные не покидают устройство",
            fontSize = 9.sp,
            color = Mesh.Dim2,
        )
    }
}

@Composable
private fun Keypad(onDigit: (String) -> Unit, onBack: () -> Unit, onOk: () -> Unit) {
    val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"))
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { label ->
                    PadKey(label, Modifier.weight(1f)) { onDigit(label) }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PadKey("⌫", Modifier.weight(1f)) { onBack() }
            PadKey("0", Modifier.weight(1f)) { onDigit("0") }
            PadKey("✓", Modifier.weight(1f), accent = true) { onOk() }
        }
    }
}

@Composable
private fun PadKey(
    label: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(54.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (accent) Mesh.Grad else Brush.linearGradient(listOf(Mesh.Surface2, Mesh.Surface2)))
            .border(1.dp, Mesh.Line, RoundedCornerShape(16.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = 19.sp,
            fontWeight = FontWeight.Medium,
            color = if (accent) Mesh.Ink else Mesh.Text,
        )
    }
}

// ─────────────────────────────── оболочка ───────────────────────────────

@Composable
fun MainShell(session: VaultSession, onLock: () -> Unit) {
    var tab by remember { mutableStateOf(0) }
    var items by remember { mutableStateOf(runCatching { session.items() }.getOrDefault(emptyList())) }
    var error by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        items = runCatching { session.items() }.getOrElse { emptyList() }
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                0 -> VaultTab(
                    items = items,
                    error = error,
                    onAdd = { title, kind ->
                        runCatching { session.add(title, kind) }
                            .onSuccess { error = null; refresh() }
                            .onFailure { error = it.message ?: "не удалось записать" }
                    },
                    onRemove = { id -> runCatching { session.remove(id) }.onSuccess { refresh() } },
                    onSeed = { seedDemo(session); refresh() },
                )
                1 -> GalleryTab(items = items, onSeed = { seedDemo(session); refresh() })
                else -> SettingsTab(count = items.size, onLock = onLock)
            }
        }
        BottomBar(tab) { tab = it }
    }
}

private fun seedDemo(session: VaultSession) {
    val demo = listOf(
        Triple("IMG_2041.heic", VaultKind.PHOTO, "4,2 МБ"),
        Triple("Отпуск_Тбилиси.mp4", VaultKind.VIDEO, "842 МБ"),
        Triple("Договор_2026.pdf", VaultKind.DOC, "1,1 МБ"),
        Triple("Заметка: пароли от роутера", VaultKind.NOTE, "1 КБ"),
        Triple("Ключ_резерв.txt", VaultKind.KEY, "1,2 КБ"),
        Triple("IMG_2042.heic", VaultKind.PHOTO, "3,8 МБ"),
        Triple("Скрин_банк.png", VaultKind.PHOTO, "780 КБ"),
        Triple("Видео_с_дачи.mp4", VaultKind.VIDEO, "212 МБ"),
        Triple("Резюме.docx", VaultKind.DOC, "84 КБ"),
    )
    demo.forEach { (title, kind, size) -> session.add(title, kind, size) }
}

@Composable
private fun BottomBar(tab: Int, onSelect: (Int) -> Unit) {
    val labels = listOf("Сейф" to "▣", "Галерея" to "▤", "Ещё" to "⚙")
    Row(
        Modifier
            .fillMaxWidth()
            .background(Mesh.Ink)
            .border(1.dp, Mesh.Line, RoundedCornerShape(0.dp))
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        labels.forEachIndexed { index, (label, glyph) ->
            val active = index == tab
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelect(index) }
                    .padding(horizontal = 18.dp, vertical = 6.dp),
            ) {
                Text(glyph, fontSize = 16.sp, color = if (active) Mesh.Mint else Mesh.Dim2)
                Text(
                    label,
                    fontSize = 10.sp,
                    color = if (active) Mesh.Text else Mesh.Dim2,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

// ─────────────────────────────── вкладки ───────────────────────────────

@Composable
private fun VaultTab(
    items: List<VaultItem>,
    error: String?,
    onAdd: (String, VaultKind) -> Unit,
    onRemove: (String) -> Unit,
    onSeed: () -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(VaultKind.PHOTO) }

    Column(Modifier.fillMaxSize().padding(18.dp)) {
        Text("Хранилище", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = Mesh.Text)
        Text(
            "${items.size} записей · зашифровано на диске",
            fontSize = 11.sp,
            color = Mesh.Dim,
        )
        Spacer(Modifier.height(12.dp))

        Panel {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Название записи") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                VaultKind.values().forEach { option ->
                    val selected = option == kind
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) Mesh.Surface2 else Color.Transparent)
                            .border(1.dp, if (selected) Mesh.Mint else Mesh.Line, RoundedCornerShape(10.dp))
                            .clickable { kind = option }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    ) {
                        Text(
                            option.glyph,
                            fontSize = 12.sp,
                            color = if (selected) Mesh.Text else Mesh.Dim,
                        )
                    }
                }
            }
            Spacer(Modifier.height(9.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        if (title.isNotBlank()) {
                            onAdd(title, kind)
                            title = ""
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("Добавить") }
                if (items.isEmpty()) {
                    Button(
                        onClick = onSeed,
                        colors = ButtonDefaults.buttonColors(containerColor = Mesh.Surface2),
                    ) { Text("Демо", color = Mesh.Text) }
                }
            }
        }

        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Text(error, fontSize = 11.sp, color = Mesh.Danger)
        }

        Spacer(Modifier.height(12.dp))
        if (items.isEmpty()) {
            EmptyHint("Сейф пуст. Добавьте запись или нажмите «Демо».")
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items.forEach { entry ->
                    item(key = entry.id) {
                        ItemRow(entry) { onRemove(entry.id) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ItemRow(item: VaultItem, onRemove: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Mesh.Surface)
            .border(1.dp, Mesh.Line, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(Mesh.Surface2),
            contentAlignment = Alignment.Center,
        ) { Text(item.kind.glyph, fontSize = 14.sp) }
        Spacer(Modifier.size(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.title,
                fontSize = 12.5.sp,
                color = Mesh.Text,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text("${item.kind.label} · ${item.sizeText}", fontSize = 10.sp, color = Mesh.Dim2)
        }
        Text(
            "✕",
            fontSize = 13.sp,
            color = Mesh.Dim2,
            modifier = Modifier.clickable { onRemove() }.padding(6.dp),
        )
    }
}

private val tilePalette = listOf(
    Brush.linearGradient(listOf(Color(0xFF2B1B52), Mesh.Violet, Mesh.Mint)),
    Brush.linearGradient(listOf(Color(0xFF0D2B3A), Color(0xFF2A7D8C), Color(0xFFB7E6C4))),
    Brush.linearGradient(listOf(Color(0xFF4A1D2B), Color(0xFFC2603F), Color(0xFFF2C879))),
    Brush.linearGradient(listOf(Color(0xFF101A2E), Color(0xFF3D5A9E), Color(0xFFA9C7FF))),
    Brush.linearGradient(listOf(Color(0xFF1B2A1B), Color(0xFF4B7A3A), Color(0xFFD6E8A1))),
    Brush.linearGradient(listOf(Color(0xFF2A1A2E), Color(0xFF8A3F7A), Color(0xFFFFC2E0))),
)

@Composable
private fun GalleryTab(items: List<VaultItem>, onSeed: () -> Unit) {
    val media = items.filter { it.kind == VaultKind.PHOTO || it.kind == VaultKind.VIDEO }
    Column(Modifier.fillMaxSize().padding(18.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Галерея", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = Mesh.Text)
            Chip("🔒 E2E")
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "${media.count { it.kind == VaultKind.PHOTO }} фото · ${media.count { it.kind == VaultKind.VIDEO }} видео · превью-заглушки",
            fontSize = 11.sp,
            color = Mesh.Dim,
        )
        Spacer(Modifier.height(12.dp))
        if (media.isEmpty()) {
            EmptyHint("Медиа пока нет.")
            Spacer(Modifier.height(10.dp))
            Button(onClick = onSeed, modifier = Modifier.fillMaxWidth()) { Text("Заполнить демо-данными") }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                items(count = media.size) { index ->
                    val entry = media[index]
                    Box(
                        Modifier
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(tilePalette[index % tilePalette.size]),
                    ) {
                        Text(
                            entry.kind.glyph,
                            fontSize = 10.sp,
                            modifier = Modifier.align(Alignment.TopStart).padding(4.dp),
                        )
                        Text(
                            entry.title,
                            fontSize = 8.sp,
                            color = Color.White.copy(alpha = 0.9f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.align(Alignment.BottomStart).padding(4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsTab(count: Int, onLock: () -> Unit) {
    var biometrics by remember { mutableStateOf(false) }
    var screenshots by remember { mutableStateOf(true) }
    var wifiOnly by remember { mutableStateOf(true) }

    Column(Modifier.fillMaxSize().padding(18.dp)) {
        Text("Ещё", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = Mesh.Text)
        Text("сборка 0.1.0 · скелет движка", fontSize = 11.sp, color = Mesh.Dim)
        Spacer(Modifier.height(12.dp))

        Panel {
            InfoRow("Платформа", AppEnv.platformName)
            InfoRow("Папка сейфа", AppEnv.dataDir.absolutePath)
            InfoRow("KDF / шифр", "${Crypto.KDF_NAME} → AES-256-GCM")
            InfoRow("Записей в сейфе", count.toString())
        }

        Spacer(Modifier.height(10.dp))
        Panel {
            ToggleRow("Биометрия", "Android Keystore + BiometricPrompt", biometrics) { biometrics = it }
            ToggleRow("Блокировать скриншоты", "FLAG_SECURE", screenshots) { screenshots = it }
            ToggleRow("Медиа только по Wi-Fi", "фоновая синхронизация", wifiOnly) { wifiOnly = it }
        }

        Spacer(Modifier.height(10.dp))
        Panel {
            Text(
                "Дальше по плану: Argon2id вместо PBKDF2, шифрование файлов чанками, " +
                    "Drive/Mega/WebDAV-адаптеры и журнал операций для синхронизации " +
                    "(docs/meshvault/sync.md). Тумблеры выше пока только сохраняют состояние в UI.",
                fontSize = 10.sp,
                color = Mesh.Dim2,
                lineHeight = 14.sp,
            )
        }

        Spacer(Modifier.weight(1f))
        Button(onClick = onLock, modifier = Modifier.fillMaxWidth()) { Text("Заблокировать сейф") }
    }
}

// ─────────────────────────────── мелочи ───────────────────────────────

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Mesh.Surface)
            .border(1.dp, Mesh.Line, RoundedCornerShape(18.dp))
            .padding(12.dp),
        content = content,
    )
}

@Composable
private fun Chip(label: String) {
    Box(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Mesh.Surface2)
            .border(1.dp, Mesh.Line, RoundedCornerShape(999.dp))
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) { Text(label, fontSize = 10.sp, color = Mesh.Mint, fontWeight = FontWeight.SemiBold) }
}

@Composable
private fun EmptyHint(text: String) {
    Text(text, fontSize = 11.sp, color = Mesh.Dim2)
}

@Composable
private fun InfoRow(label: String, value: String) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(label.uppercase(), fontSize = 8.5.sp, color = Mesh.Dim2)
        Text(value, fontSize = 11.5.sp, color = Mesh.Text, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ToggleRow(label: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 12.sp, color = Mesh.Text)
            Text(hint, fontSize = 9.5.sp, color = Mesh.Dim2)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

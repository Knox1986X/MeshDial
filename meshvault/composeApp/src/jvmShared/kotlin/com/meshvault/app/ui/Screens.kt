package com.meshvault.app.ui

import androidx.compose.foundation.Image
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meshvault.app.core.AppEnv
import com.meshvault.app.core.Bridge
import com.meshvault.app.core.CloudConfig
import com.meshvault.app.core.Crypto
import com.meshvault.app.core.FileMeta
import com.meshvault.app.core.PickedFile
import com.meshvault.app.core.SyncEngine
import com.meshvault.app.core.SyncReport
import com.meshvault.app.core.VaultKind
import com.meshvault.app.core.VaultSession
import com.meshvault.app.core.VaultStore
import com.meshvault.app.core.guessKind
import com.meshvault.app.core.humanSize

private const val MAX_IMPORT_BYTES = 48L * 1024 * 1024

// ─────────────────────────────── разблокировка ───────────────────────────────

@Composable
fun LockScreen(store: VaultStore, onUnlocked: (VaultSession) -> Unit) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val firstRun = remember { !store.exists() }

    fun submit() {
        if (pin.length < VaultStore.MIN_PIN || busy) {
            if (pin.length < VaultStore.MIN_PIN) error = "Минимум ${VaultStore.MIN_PIN} цифры"
            return
        }
        busy = true
        val attempt = runCatching { if (firstRun) store.create(pin) else store.unlock(pin) }
        val opened = attempt.getOrNull()
        busy = false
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
            when {
                busy -> "Выводим ключ из PIN (Argon2id)…"
                error != null -> error!!
                firstRun -> "PIN создаст сейф при первом входе"
                else -> "Введите PIN"
            },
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
            "Argon2id → HKDF → AES-256-GCM · файлы режутся на чанки по 1 МиБ · данные не покидают устройство",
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
                row.forEach { label -> PadKey(label, Modifier.weight(1f)) { onDigit(label) } }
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
    var notice by remember { mutableStateOf<String?>(null) }
    var opened by remember { mutableStateOf<FileMeta?>(null) }

    fun refresh() {
        items = runCatching { session.items() }.getOrDefault(emptyList())
    }

    fun importFiles(files: List<PickedFile>) {
        var added = 0
        var tooBig = 0
        files.forEach { file ->
            if (file.bytes.size > MAX_IMPORT_BYTES) {
                tooBig++
                return@forEach
            }
            val kind = guessKind(file.name)
            val thumb = if (kind == VaultKind.PHOTO) {
                runCatching { Bridge.current.makeThumbnail(file.bytes, 320) }.getOrNull()
            } else {
                null
            }
            runCatching { session.putFile(file.name, kind, file.bytes, thumb) }
                .onSuccess { added++ }
                .onFailure { error = it.message ?: "не удалось сохранить ${file.name}" }
        }
        if (tooBig > 0) {
            error = "Пропущено $tooBig файл(ов) больше ${MAX_IMPORT_BYTES / (1024 * 1024)} МБ"
        }
        if (added > 0) {
            notice = "Зашифровано и добавлено: $added"
            error = null
        }
        refresh()
    }

    DisposableEffect(Unit) {
        Bridge.importListener = { files -> importFiles(files) }
        onDispose { Bridge.importListener = null }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    0 -> VaultTab(
                        items = items,
                        error = error,
                        notice = notice,
                        onImport = {
                            runCatching { Bridge.current.launchImport() }
                                .onFailure { error = it.message }
                        },
                        onAddRecord = { title, kind ->
                            runCatching { session.putRecord(title, kind, "заметка") }
                                .onSuccess { error = null; refresh() }
                                .onFailure { error = it.message }
                        },
                        onRemove = { id ->
                            runCatching { session.remove(id) }.onSuccess { refresh() }
                        },
                        onOpen = { opened = it },
                    )
                    1 -> GalleryTab(
                        session = session,
                        items = items,
                        onOpen = { opened = it },
                        onImport = {
                            runCatching { Bridge.current.launchImport() }
                                .onFailure { error = it.message }
                        },
                    )
                    2 -> CloudTab(session = session)
                    else -> SettingsTab(session = session, items = items.size, onLock = onLock)
                }
            }
            BottomBar(tab) { tab = it }
        }

        val current = opened
        if (current != null) {
            ReaderOverlay(session = session, entry = current) { opened = null }
        }
    }
}

@Composable
private fun BottomBar(tab: Int, onSelect: (Int) -> Unit) {
    val labels = listOf("Сейф" to "▣", "Галерея" to "▤", "Облако" to "☁", "Ещё" to "⚙")
    Row(
        Modifier
            .fillMaxWidth()
            .background(Mesh.Ink)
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
    items: List<FileMeta>,
    error: String?,
    notice: String?,
    onImport: () -> Unit,
    onAddRecord: (String, VaultKind) -> Unit,
    onRemove: (String) -> Unit,
    onOpen: (FileMeta) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(VaultKind.NOTE) }

    Column(Modifier.fillMaxSize().padding(18.dp)) {
        Text("Хранилище", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = Mesh.Text)
        Text(
            "${items.size} записей · ${items.count { it.isFile }} файлов · зашифровано на диске",
            fontSize = 11.sp,
            color = Mesh.Dim,
        )
        Spacer(Modifier.height(12.dp))

        Button(onClick = onImport, modifier = Modifier.fillMaxWidth()) {
            Text("Импорт файлов в сейф")
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Файл шифруется чанками по 1 МиБ и попадает в блобы как набор случайных объектов. " +
                "Ограничение текущей сборки: до ${MAX_IMPORT_BYTES / (1024 * 1024)} МБ на файл.",
            fontSize = 9.5.sp,
            color = Mesh.Dim2,
            lineHeight = 13.sp,
        )

        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Text(error, fontSize = 11.sp, color = Mesh.Danger)
        } else if (notice != null) {
            Spacer(Modifier.height(8.dp))
            Text(notice, fontSize = 11.sp, color = Mesh.Mint)
        }

        Spacer(Modifier.height(12.dp))
        Panel {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Заметка или секрет") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(VaultKind.NOTE, VaultKind.KEY, VaultKind.DOC).forEach { option ->
                    val selected = option == kind
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) Mesh.Surface2 else Color.Transparent)
                            .border(1.dp, if (selected) Mesh.Mint else Mesh.Line, RoundedCornerShape(10.dp))
                            .clickable { kind = option }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            option.glyph,
                            fontSize = 12.sp,
                            color = if (selected) Mesh.Text else Mesh.Dim,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = {
                        if (title.isNotBlank()) {
                            onAddRecord(title, kind)
                            title = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Mesh.Surface2),
                ) { Text("Добавить", color = Mesh.Text) }
            }
        }

        Spacer(Modifier.height(12.dp))
        if (items.isEmpty()) {
            EmptyHint("Сейф пуст. Нажмите «Импорт файлов» или добавьте заметку.")
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items.forEach { entry ->
                    item(key = entry.id) {
                        ItemRow(entry, onClick = { onOpen(entry) }, onRemove = { onRemove(entry.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun ItemRow(item: FileMeta, onClick: () -> Unit, onRemove: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Mesh.Surface)
            .border(1.dp, Mesh.Line, RoundedCornerShape(14.dp))
            .clickable { onClick() }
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
            Text(item.subtitle(), fontSize = 10.sp, color = Mesh.Dim2)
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
private fun GalleryTab(
    session: VaultSession,
    items: List<FileMeta>,
    onOpen: (FileMeta) -> Unit,
    onImport: () -> Unit,
) {
    val media = items.filter { it.kind == VaultKind.PHOTO || it.kind == VaultKind.VIDEO }
    Column(Modifier.fillMaxSize().padding(18.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Галерея", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = Mesh.Text)
            Chip("🔒 E2E")
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "${media.count { it.kind == VaultKind.PHOTO }} фото · ${media.count { it.kind == VaultKind.VIDEO }} видео · " +
                "превью расшифровываются на лету",
            fontSize = 11.sp,
            color = Mesh.Dim,
        )
        Spacer(Modifier.height(12.dp))
        if (media.isEmpty()) {
            EmptyHint("Медиа пока нет — импортируйте фото из галереи телефона или с диска.")
            Spacer(Modifier.height(10.dp))
            Button(onClick = onImport, modifier = Modifier.fillMaxWidth()) { Text("Импорт файлов") }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                items(count = media.size) { index ->
                    val entry = media[index]
                    val bitmap = remember(entry.id, entry.thumb) {
                        runCatching {
                            session.readThumb(entry)?.let { Bridge.current.decodeImage(it, 320) }
                        }.getOrNull()
                    }
                    Tile(entry = entry, bitmap = bitmap, fallbackIndex = index) { onOpen(entry) }
                }
            }
        }
    }
}

@Composable
private fun Tile(entry: FileMeta, bitmap: ImageBitmap?, fallbackIndex: Int, onClick: () -> Unit) {
    Box(
        Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(8.dp))
            .background(tilePalette[fallbackIndex % tilePalette.size])
            .clickable { onClick() },
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = entry.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Text(
                entry.kind.glyph,
                fontSize = 18.sp,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        Text(
            entry.title,
            fontSize = 8.sp,
            color = Color.White.copy(alpha = 0.92f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .background(Color(0x88000000))
                .padding(horizontal = 3.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun ReaderOverlay(session: VaultSession, entry: FileMeta, onClose: () -> Unit) {
    val bitmap = remember(entry.id) {
        runCatching {
            if (entry.isFile && entry.mime.startsWith("image/")) {
                Bridge.current.decodeImage(session.readFile(entry), 1400)
            } else {
                null
            }
        }.getOrNull()
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xF507080B))
            .clickable { onClose() },
    ) {
        Column(
            Modifier.align(Alignment.Center).padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = entry.title,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)),
                    contentScale = ContentScale.Fit,
                )
            } else {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(1f)
                        .clip(RoundedCornerShape(16.dp)).background(Mesh.Grad),
                    contentAlignment = Alignment.Center,
                ) { Text(entry.kind.glyph, fontSize = 44.sp) }
            }
            Spacer(Modifier.height(12.dp))
            Text(entry.title, color = Mesh.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(3.dp))
            Text(entry.subtitle(), color = Mesh.Dim, fontSize = 11.sp)
            Spacer(Modifier.height(10.dp))
            Text("тап, чтобы закрыть", color = Mesh.Dim2, fontSize = 10.sp)
        }
    }
}


@Composable
private fun CloudTab(session: VaultSession) {
    var config by remember { mutableStateOf(CloudConfig.decode(session.loadCloudConfig()).withDeviceId()) }
    var clientId by remember { mutableStateOf(config.clientId) }
    var refreshToken by remember { mutableStateOf(config.refreshToken) }
    var report by remember { mutableStateOf<SyncReport?>(null) }
    var quota by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun persist(next: CloudConfig) {
        val withId = next.withDeviceId()
        config = withId
        session.saveCloudConfig(withId.encode())
    }

    fun runSync() {
        if (busy) return
        val saved = config.withDeviceId()
        persist(saved)
        val backend = saved.backend()
        if (backend == null) {
            error = "Облако не настроено: выберите папку или заполните Drive"
            return
        }
        busy = true
        error = null
        report = null
        val result = runCatching {
            SyncEngine(VaultStore(), session, backend, saved.deviceId).sync()
        }
        busy = false
        result.onSuccess { outcome ->
            report = outcome
            quota = runCatching { backend.quota() }.getOrNull()
                ?.let { (used, total) -> "${humanSize(used)} из ${humanSize(total)}" }
        }.onFailure { error = it.message ?: it.toString() }
    }

    Column(Modifier.fillMaxSize().padding(18.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Облако", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = Mesh.Text)
            Chip(if (config.type.isEmpty()) "не настроено" else config.type)
        }
        Text(
            "устройство ${config.deviceId.take(8)}… · двусторонний синк",
            fontSize = 11.sp,
            color = Mesh.Dim,
        )
        Spacer(Modifier.height(12.dp))

        Panel {
            Text("Через папку", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Mesh.Text)
            Text(
                if (Bridge.current.supportsFolderCloud) {
                    "Укажите папку, в которую уже синхронизируется Google Drive / MEGA / Яндекс.Диск. OAuth не нужен: облачный клиент делает свою работу, шифрование — наше."
                } else {
                    "На Android папку выбрать нельзя — используйте Google Drive ниже (REST)."
                },
                fontSize = 10.sp,
                color = Mesh.Dim2,
                lineHeight = 13.sp,
            )
            Spacer(Modifier.height(8.dp))
            if (config.folder.isNotBlank()) {
                Text(
                    config.folder,
                    fontSize = 10.sp,
                    color = Mesh.Mint,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
            }
            Button(
                onClick = {
                    runCatching { Bridge.current.pickCloudFolder() }.getOrNull()?.let { path ->
                        persist(config.copy(type = "folder", folder = path))
                        error = null
                        report = null
                    }
                },
                enabled = Bridge.current.supportsFolderCloud,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Mesh.Surface2),
            ) {
                Text(
                    if (config.folder.isBlank()) "Выбрать папку облака" else "Сменить папку",
                    color = Mesh.Text,
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        Panel {
            Text("Google Drive (REST)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Mesh.Text)
            Text(
                "client_id и refresh_token вашего OAuth-клиента со скоупом drive.file",
                fontSize = 10.sp,
                color = Mesh.Dim2,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = clientId,
                onValueChange = { clientId = it },
                label = { Text("client_id") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = refreshToken,
                onValueChange = { refreshToken = it },
                label = { Text("refresh_token") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    persist(config.copy(type = "drive", clientId = clientId.trim(), refreshToken = refreshToken.trim()))
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Mesh.Surface2),
            ) { Text("Сохранить Drive", color = Mesh.Text) }
        }

        Spacer(Modifier.height(12.dp))
        Button(onClick = { runSync() }, modifier = Modifier.fillMaxWidth(), enabled = !busy) {
            Text(if (busy) "Синхронизация…" else "Синхронизировать сейчас")
        }

        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Text(error!!, fontSize = 11.sp, color = Mesh.Danger)
        }
        if (report != null) {
            Spacer(Modifier.height(8.dp))
            Text(report!!.summary(), fontSize = 11.sp, color = Mesh.Mint)
        }
        if (quota != null) {
            Spacer(Modifier.height(4.dp))
            Text("квота: $quota", fontSize = 10.sp, color = Mesh.Dim2)
        }

        Spacer(Modifier.height(12.dp))
        Panel {
            Text(
                "В облаке: header.json, manifests/<устройство>.man, blobs/, thumbs/. Имена и содержимое зашифрованы, " +
                    "облако видит только случайные адреса чанков. Конфликты решаются по времени последнего изменения записи; " +
                    "удаления хранятся как tombstones, поэтому не «воскресают».",
                fontSize = 10.sp,
                color = Mesh.Dim2,
                lineHeight = 14.sp,
            )
        }
    }
}

@Composable
private fun SettingsTab(session: VaultSession, items: Int, onLock: () -> Unit) {
    var biometrics by remember { mutableStateOf(false) }
    var screenshots by remember { mutableStateOf(true) }
    var wifiOnly by remember { mutableStateOf(true) }
    val stats = remember(items) { runCatching { session.stats() }.getOrNull() }

    Column(Modifier.fillMaxSize().padding(18.dp)) {
        Text("Ещё", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = Mesh.Text)
        Text("сборка 0.3.0 · движок v1 + синк", fontSize = 11.sp, color = Mesh.Dim)
        Spacer(Modifier.height(12.dp))

        Panel {
            InfoRow("Платформа", AppEnv.platformName)
            InfoRow("Папка сейфа", AppEnv.dataDir.absolutePath)
            InfoRow("KDF", "Argon2id (16 МиБ, 3 итерации, p=1)")
            InfoRow("Шифр", "AES-256-GCM, чанки 1 МиБ, HKDF-подключи")
            InfoRow(
                "Записей / блобов",
                "${stats?.files ?: items} / ${stats?.blobs ?: 0} · ${humanSize(stats?.bytes ?: 0)}",
            )
        }

        Spacer(Modifier.height(10.dp))
        Panel {
            ToggleRow("Биометрия", "Keystore + BiometricPrompt", biometrics) { biometrics = it }
            ToggleRow("Блокировать скриншоты", "FLAG_SECURE", screenshots) { screenshots = it }
            ToggleRow("Медиа только по Wi-Fi", "фоновая синхронизация", wifiOnly) { wifiOnly = it }
        }

        Spacer(Modifier.height(10.dp))
        Panel {
            Text(
                "Следующий шаг: адаптер Google Drive и журнал операций — тогда блобы поедут в облако, " +
                    "а сейф станет общим для телефона, Zorin и Windows. Тумблеры выше пока хранят только " +
                    "состояние UI.",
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
    Text(text, fontSize = 11.sp, color = Mesh.Dim2, lineHeight = 15.sp)
}

@Composable
private fun InfoRow(label: String, value: String) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(label.uppercase(), fontSize = 9.sp, color = Mesh.Dim2)
        Text(
            value,
            fontSize = 11.5.sp,
            color = Mesh.Text,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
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
            Text(hint, fontSize = 10.sp, color = Mesh.Dim2)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

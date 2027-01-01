# MeshVault — скелет приложения (Android + Zorin/Linux + Windows)

Реализация по документам [`../docs/meshvault/`](../docs/meshvault/README.md).
Один Kotlin/Compose-код на все три платформы, потому что Android и Desktop — оба JVM:
крипто, хранилище и UI физически одни и те же файлы (`src/jvmShared`). Различаются только
точки входа и путь к данным. iOS отложен, но формат сейфа от него не зависит.

## Что уже работает (движок v1, сборка 0.2.0)

- Экран разблокировки: PIN-пад, создание сейфа при первом входе, проверка PIN.
- **Argon2id** (16 МиБ / 3 итерации / p=1, параметры лежат в заголовке сейфа) → HKDF-подключи
  `K_content / K_meta / K_addr / K_thumb`. Сейфы первой сборки (PBKDF2) по-прежнему открываются.
- **Шифрование реальных файлов чанками по 1 МиБ:** `AES-256-GCM`, конвергентное шифрование
  по адресу `addr = HMAC(K_addr, plaintext)` → одинаковые куски не дублируются, облако видит
  только случайные блобы `blobs/<2>/<addr>.bin`.
- **Импорт файлов** из системного диалога: Android — SAF (`OpenMultipleDocuments`, без разрешений
  на хранилище), десктоп — AWT FileDialog.
- **Превью фото:** уменьшенная копия шифруется отдельно (`thumbs/`), галерея расшифровывает её
  на лету в память, полноэкранный просмотр — по тапу (тоже из шифрованного блоба).
- Удаление записи + автоматический GC осиротевших блобов.
- Проверка целостности: подмена байта в чанке обнаруживается (AEAD-тег + сверка адреса).
- Заметки/секреты без файла (запись с текстом).
- Android: `FLAG_SECURE`, `allowBackup=false`, исключение из Google-бэкапа.

## Синхронизация (сборка 0.3.0)

Вкладка **«Облако»** в приложении. Два способа:

| Способ | Платформы | Что нужно |
|---|---|---|
| **Через папку** | Zorin, Windows | указать папку, в которую уже синхронизируется официальный клиент Google Drive / MEGA / Яндекс.Диска. OAuth не нужен вообще |
| **Google Drive (REST)** | все три | `client_id` + `refresh_token` своего OAuth-клиента со скоупом `drive.file` |

Схема в облаке: `header.json` (чтобы второе устройство вошло с тем же PIN), `manifests/<устройство>.man`
(состояние каждого устройства), `blobs/<addr>.bin`, `thumbs/<addr>.bin`. Никаких блокировок: устройства
пишут каждое в свой манифест, состояние собирается слиянием.

Правила слияния: запись побеждает по `updatedAt`; удаление — tombstone с временем, запись скрывается,
если удалена позже последнего изменения (поэтому «воскресений» нет). Одинаковые чанки не дублируются.
Скачиваются только те блобы, которых нет локально; на устройство попадает ровно то, на что ссылается
манифест, — движок не тянет всё облако целиком.

Проверено тестами в CI: два «устройства» через общую папку (A добавил фото с превью → B прочитал файл
целиком; A удалил → B увидел удаление; одинаковые файлы выгружаются один раз), плюс протокольные тесты
клиента Drive против мок-сервера (refresh-token → access-token, создание папок, multipart-загрузка,
обновление объекта, листинг, скачивание, удаление, квота).

## Чего пока нет (дальше по плану)

- OAuth-вход в Drive без ручного копирования токена (сейчас — токен из своего OAuth-клиента).
- Mega и WebDAV-адаптеры; SAF-папка на Android (сейчас папка облака только на десктопе).
- Потоковый импорт (сейчас файл читается в память, ограничение 48 МБ на файл).
- Видео-плеер, версии файлов, корзина, биометрия, ложный и паник-PIN.
- Native-ускорение Argon2 (libsodium) — сейчас чистый Java из BouncyCastle.

## Готовые сборки (без установки тулчейна)

GitHub Actions собирает всё автоматически: **Actions → MeshVault Build → последний запуск →
Artifacts**.

| Артефакт | Что это |
|---|---|
| `meshvault-android-debug` | `composeApp-debug.apk` для Tecno Spark Go 2024 (arm64, ~12 МБ) |
| `meshvault-linux-portable` | каталог с `bin/MeshVault` + встроенная JRE (Zorin/Ubuntu) |
| `meshvault-linux-deb` | `.deb`-пакет (может не собраться — тогда берите portable) |
| `meshvault-windows-portable` | каталог с `MeshVault.exe` + встроенная JRE |

### Android (Tecno Spark Go 2024, Android 13)

1. Скачать `meshvault-android-debug.zip`, распаковать, взять `.apk`.
2. На телефоне: Настройки → Приложения → Специальный доступ → Установка неизвестных приложений →
   разрешить для файлового менеджера/браузера.
3. Установить APK. Первый запуск: ввести любой PIN от 4 цифр — сейф создастся.
4. HiOS может ругаться на «неизвестный источник» — это нормально для debug-сборки.

### Zorin OS (и любой Ubuntu-подобный Linux)

```bash
# portable-вариант: ничего ставить не нужно, JRE внутри
unzip meshvault-linux-portable.zip
chmod +x MeshVault/bin/MeshVault
./MeshVault/bin/MeshVault

# или .deb
sudo apt install ./MeshVault_1.0.0_amd64.deb
```
Сейф лежит в `~/.meshvault/vault/`. Удалить приложение — данные останутся (так и задумано,
но помните: без PIN они бесполезны).

### Windows

1. Скачать `meshvault-windows-portable.zip`, распаковать в удобную папку.
2. Запустить `MeshVault\MeshVault.exe`. SmartScreen может предупредить (нет подписи) →
   «Подробнее» → «Выполнить в любом случае».

## Сборка локально

Нужны JDK 17 и Android SDK (platform 34, build-tools 34.0.0).

```bash
cd meshvault
./gradlew :composeApp:desktopTest          # тесты крипто/хранилища
./gradlew :composeApp:run                  # запустить десктоп-версию (Linux/Windows)
./gradlew :composeApp:assembleDebug        # APK → composeApp/build/outputs/apk/debug/
./gradlew :composeApp:createDistributable  # портативная сборка для текущей ОС
```

На Zorin для запуска десктоп-версии из исходников нужен `openjdk-17-jdk`:
`sudo apt install openjdk-17-jdk`.

## Структура

```
meshvault/
├── composeApp/src/jvmShared/      ← 95% кода: UI + крипто + хранилище
│   └── kotlin/com/meshvault/app/
│       ├── App.kt                 корневой composable, состояние «заперт/открыт»
│       ├── core/                  Crypto, VaultStore, VaultSession, модели
│       └── ui/                    Theme, LockScreen, вкладки, настройки
├── composeApp/src/androidMain/    MainActivity, манифест, ресурсы
├── composeApp/src/desktopMain/    Main.kt (окно Compose Desktop)
└── composeApp/src/desktopTest/    тесты движка (гоняются в CI)
```

Модуль независим от MeshDial: у него свой `settings.gradle.kts`, свой wrapper и свой workflow.
При необходимости `meshvault/` вынимается в отдельный репозиторий без переделок.

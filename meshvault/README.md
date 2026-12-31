# MeshVault — скелет приложения (Android + Zorin/Linux + Windows)

Реализация по документам [`../docs/meshvault/`](../docs/meshvault/README.md).
Один Kotlin/Compose-код на все три платформы, потому что Android и Desktop — оба JVM:
крипто, хранилище и UI физически одни и те же файлы (`src/jvmShared`). Различаются только
точки входа и путь к данным. iOS отложен, но формат сейфа от него не зависит.

## Что уже работает

- Экран разблокировки: PIN-пад, создание сейфа при первом входе, проверка PIN.
- Реальный шифрованный сейф на диске: `PBKDF2-HMAC-SHA256 (200 000 итераций) → AES-256-GCM`,
  атомарная запись (`tmp` + `rename`), обнаружение подмены файла данных.
- Список записей (фото/видео/документ/заметка/секрет): добавление, удаление, демо-набор.
- Галерея-сетка (пока с градиентными заглушками вместо расшифрованных превью).
- Экран «Ещё»: платформа, папка сейфа, параметры крипто, тумблеры (пока только состояние UI).
- `FLAG_SECURE` на Android, `allowBackup=false`, исключение из Google-бэкапа.

## Чего пока нет (по плану M0–M1 из `docs/meshvault/README.md`)

- Argon2id вместо PBKDF2 (сейчас PBKDF2 — чтобы скелет собирался без внешних зависимостей).
- Шифрование самих файлов чанками, превью из реальных фото, видео-плеер.
- Адаптеры Google Drive / Mega / WebDAV и журнал операций (синхронизация).
- Биометрия через Keystore, ложный и паник-PIN.

## Готовые сборки (без установки тулчейна)

GitHub Actions собирает всё автоматически: **Actions → MeshVault Build → последний запуск →
Artifacts**.

| Артефакт | Что это |
|---|---|
| `meshvault-android-debug` | `composeApp-debug.apk` для Tecno Spark Go 2024 |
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

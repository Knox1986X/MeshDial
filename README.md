# MeshDial

Лёгкая звонилка и адресная книга (`com.meshdial.app`) для бюджетных смартфонов —
в первую очередь Tecno Spark Go 2024 (Android 13 / HiOS, Unisoc T606, 3–4 ГБ ОЗУ).

Главная особенность: **контакты не хранятся локально на устройстве**. MeshDial
читает, создаёт и редактирует контакты строго внутри привязанного почтового
аккаунта (по умолчанию — Google-аккаунт `com.google`): каждая запись создаётся
как `RawContact` с явными `ACCOUNT_NAME`/`ACCOUNT_TYPE`, поэтому системный
синхронизатор Android сам отправляет изменения в почту. Удалили приложение или
сбросили телефон — контакты остались в почте.

## Возможности

- **Default Dialer**: полная интеграция с Telecom API — роль
  `RoleManager.ROLE_DIALER`, `InCallService` с UI, экран звонка поверх экрана
  блокировки (`showWhenLocked`/`turnScreenOn`), heads-up уведомление с
  `fullScreenIntent`.
- **Онбординг под HiOS**: запрос роли звонилки, runtime-разрешений, отключение
  оптимизации батареи (иначе HiOS убивает приложение в фоне) и выбор почтового
  аккаунта из `AccountManager`.
- **Контакты только из почты**: чтение через `ContactsContract` с фильтром по
  аккаунту, реактивное обновление через `ContentObserver` при фоновой
  синхронизации, создание/редактирование через `ContentProviderOperation.applyBatch`.
- **Журнал вызовов** из `CallLog.Calls` (входящие/исходящие/пропущенные),
  удаление записей, обратный звонок по тапу.
- **Dialpad**: быстрый поиск по имени и по цифрам номера (с учётом префиксов
  `+7`/`8`), создание контакта из набранного номера, звонок через
  `TelecomManager.placeCall`.
- **Экран звонка**: имя/номер, таймер, принять/сбросить, микрофон, громкая
  связь (через `CallAudioState`), панель DTMF.
- **Фоновая синхронизация**: ручная кнопка + периодический `WorkManager`
  (каждые 4 часа, только при наличии сети) → `ContentResolver.requestSync`.
  Интерфейс `CloudSyncDataSource` — точка расширения для прямого CardDAV-синка.

## Стек

| Слой | Технологии |
|---|---|
| Язык / SDK | Kotlin 1.9.24, min SDK 29, target/compile SDK 34, JDK 17 |
| UI | Jetpack Compose + Material3, без анимаций и блюра; плоские `LazyColumn` |
| Архитектура | Clean Architecture + MVVM, один `StateFlow` на экран |
| DI | Koin 3.5 |
| Асинхронность | Coroutines + StateFlow, `ContentObserver` |
| Фон | WorkManager (`ContactsSyncWorker`) |

Оптимизации под Unisoc T606: статичные цветовые схемы Material3 (без dynamic
color), аватары-инициалы без декодирования фото, один запрос к таблице `Data`
на все телефоны/email, без навигационной библиотеки (явный state-machine
роутинг), R8 + shrink resources в release.

## Сборка

```bash
./gradlew assembleDebug   # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease # нужен keystore для подписи
```

CI: `.github/workflows/android-build.yml` — JDK 17, Android SDK 34, кэш
Gradle, `assembleDebug`, APK публикуется в Artifacts workflow-запуска.

## Структура

```
app/src/main/java/com/meshdial/app/
├── MeshDialApp.kt            # Application: Koin, канал уведомлений, sync
├── MainActivity.kt           # ACTION_DIAL/VIEW tel: + MAIN/LAUNCHER
├── InCallActivity.kt         # экран звонка поверх локскрина
├── di/AppModule.kt           # граф Koin
├── domain/
│   ├── model/                # Contact, CallLogEntry, SyncAccount
│   └── repository/           # Contacts/CallLog/Accounts/CloudSync интерфейсы
├── data/
│   ├── contacts/             # ContactsContract + ContentObserver
│   ├── calllog/              # CallLog.Calls
│   ├── accounts/             # AccountManager (com.google, Exchange, ...)
│   ├── sync/                 # AndroidCloudSyncDataSource + Worker
│   └── preferences/          # выбранный аккаунт, онбординг, автосинк
├── telecom/                  # CallStateManager, InCallService, уведомления
└── ui/
    ├── MainViewModel.kt / InCallViewModel.kt
    ├── theme/
    ├── components/           # аватары, пустые состояния, строки аккаунтов
    └── screens/              # Onboarding, Recents, Contacts, Dialpad,
                              # Editor, Settings, InCall, MainApp (роутинг)
```

## Подключение CardDAV (на будущее)

`CloudSyncDataSource` (`domain/repository`) уже отделён от UI и репозиториев:
для прямого CardDAV-синка достаточно второй реализации за этим интерфейсом
и её регистрации в `di/AppModule.kt` вместо `AndroidCloudSyncDataSource` —
периодический `ContactsSyncWorker` продолжит работать без изменений.

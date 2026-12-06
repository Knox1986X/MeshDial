# MeshDial release rules.
# Koin resolves a few classes reflectively via module lambdas only, no
# reflection-heavy frameworks are used, so the keep set stays minimal.

# Coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}

# WorkManager workers are instantiated by reflection from their class name.
-keep class com.meshdial.app.data.sync.ContactsSyncWorker { *; }

// Версии подобраны под окружение репозитория (Kotlin 1.9.24, AGP 8.3.2, Gradle 8.7),
// чтобы MeshVault собирался теми же инструментами, что и MeshDial, и не требовал
// второго набора тулчейна на машине разработчика.
plugins {
    id("com.android.application") version "8.3.2" apply false
    id("org.jetbrains.kotlin.multiplatform") version "1.9.24" apply false
    id("org.jetbrains.compose") version "1.6.11" apply false
}

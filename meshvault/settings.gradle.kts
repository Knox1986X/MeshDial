// Отдельная Gradle-сборка внутри репозитория: MeshDial (звонилка) собирается
// собственным settings.gradle.kts и этот проект никак не затрагивает.
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "MeshVault"
include(":composeApp")

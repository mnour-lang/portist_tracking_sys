pluginManagement {
    repositories {
        google { content { includeGroupByRegex("androidx\\..*|com\\.android.*|com\\.google\\..*") } }
        mavenCentral(); gradlePluginPortal()
    }
    plugins {
        val kt = "2.1.21"
        kotlin("jvm") version kt; kotlin("android") version kt; kotlin("plugin.compose") version kt; kotlin("plugin.serialization") version kt
        id("com.android.application") version "8.13.0"
        id("io.github.takahirom.roborazzi") version "1.46.1"
    }
}
dependencyResolutionManagement {
    repositories {
        google { content { includeGroupByRegex("androidx\\..*|com\\.android.*|com\\.google\\..*") } }
        mavenCentral()
    }
}
rootProject.name = "PortistNative"
include(":core")
// -PcoreOnly: يبني ويختبر النواة وحدها دون Android SDK
if (providers.gradleProperty("coreOnly").isPresent) rootProject.buildFileName = "core-only.gradle.kts" else include(":app")

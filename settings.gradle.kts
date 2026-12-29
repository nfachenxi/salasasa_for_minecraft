pluginManagement {
    repositories {
        maven("https://maven.fabricmc.net/")
        maven("https://maven.neoforged.net/releases")
        maven("https://maven.kikugie.dev/releases")
        gradlePluginPortal()
        mavenCentral()
    }
}

plugins {
    id("dev.kikugie.stonecutter") version "0.10.1"
}

rootProject.name = "salasasa-for-minecraft"

stonecutter {
    create(rootProject) {
        versions(
            "1.21.1-fabric" to "1.21.1",
            "1.21.11-fabric" to "1.21.11"
        ).buildscript("build.fabric-remap.gradle.kts")
        versions(
            "26.3-fabric" to "26.3"
        ).buildscript("build.fabric.gradle.kts")
        versions(
            "1.21.1-neoforge" to "1.21.1",
            "1.21.11-neoforge" to "1.21.11",
            "26.3-neoforge" to "26.3"
        ).buildscript("build.neoforge.gradle.kts")
        vcsVersion = "1.21.1-fabric"
    }
}

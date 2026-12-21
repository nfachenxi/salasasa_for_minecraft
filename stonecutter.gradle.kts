plugins {
    id("dev.kikugie.stonecutter")
    id("net.fabricmc.fabric-loom-remap") version "1.20.2" apply false
    id("net.neoforged.moddev") version "2.0.150" apply false
}

stonecutter active "1.21.1-fabric"

stonecutter parameters {
    val loader = current.project.substringAfterLast('-')
    constants.match(loader, "fabric", "neoforge")
}

tasks.register<Sync>("collectJars") {
    group = "build"
    description = "Build all Stonecutter targets and collect release JARs into build/release."
    val modVersion = providers.gradleProperty("mod_version").get()
    into(layout.buildDirectory.dir("release"))
    subprojects.forEach { sub ->
        dependsOn("${sub.path}:build")
        from(sub.layout.buildDirectory.dir("libs")) {
            include("salasasa_for_minecraft-${modVersion}+mc*.jar")
            exclude("*-sources.jar", "*-dev.jar")
        }
    }
}

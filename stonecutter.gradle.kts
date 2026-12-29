plugins {
    id("dev.kikugie.stonecutter")
    id("net.fabricmc.fabric-loom-remap") version "1.20.2" apply false
    id("net.neoforged.moddev") version "2.0.150" apply false
}

stonecutter active "1.21.1-fabric"

stonecutter parameters {
    val loader = current.project.substringAfterLast('-')
    constants.match(loader, "fabric", "neoforge")

    replacements.string(eval(current.version, ">=1.21.11")) {
        replace("net.minecraft.resources.ResourceLocation", "net.minecraft.resources.Identifier")
        replace("ResourceLocation", "Identifier")
        replace("net.minecraft.Util", "net.minecraft.util.Util")
    }
}

tasks.register<Sync>("collectJars") {
    group = "build"
    description = "Collect release JARs from all Stonecutter targets into build/release."
    val modVersion = providers.gradleProperty("mod_version").get()
    into(layout.buildDirectory.dir("release"))
    subprojects.forEach { sub ->
        val jarTask = sub.provider {
            val name = if (sub.tasks.findByName("remapJar") != null) "remapJar" else "jar"
            "${sub.path}:$name"
        }
        dependsOn(jarTask)
        from(sub.layout.buildDirectory.dir("libs")) {
            include("salasasa_for_minecraft-${modVersion}+mc*.jar")
            exclude("*-sources.jar", "*-dev.jar")
        }
    }
}

val testAllTargets = tasks.register("testAllTargets") {
    group = "verification"
    description = "Run tests for every Stonecutter target."
    dependsOn(subprojects.map { "${it.path}:test" })
}

tasks.register("verifyAll") {
    group = "verification"
    description = "Collect release JARs and run tests for every Stonecutter target."
    dependsOn("collectJars", testAllTargets)
}

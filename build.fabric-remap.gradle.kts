plugins {
    id("net.fabricmc.fabric-loom-remap")
}

val mcVersion = property("minecraft_version") as String
val loaderVersion = property("loader_version") as String
val fabricApiVersion = property("fabric_api_version") as String
val modVersion = property("mod_version") as String
val javaVer = 21

version = "$modVersion+mc$mcVersion-fabric"
group = property("maven_group") as String

base {
    archivesName.set("salasasa_for_minecraft")
}

extra["tileAssetsRoot"] = rootProject.projectDir.absolutePath
apply(from = rootProject.file("gradle/tile-assets.gradle"))
apply(from = rootProject.file("gradle/language-assets.gradle"))

repositories {
    mavenCentral()
    maven("https://maven.fabricmc.net/")
}

loom {
    splitEnvironmentSourceSets()
    mods {
        create("salasasa_for_minecraft") {
            sourceSet(sourceSets.main.get())
            sourceSet(sourceSets.named("client").get())
        }
    }
}

sourceSets {
    main {
        resources.srcDir(rootProject.file("src/fabric/resources"))
    }
}

dependencies {
    minecraft("com.mojang:minecraft:$mcVersion")
    mappings(loom.officialMojangMappings())
    modImplementation("net.fabricmc:fabric-loader:$loaderVersion")
    modImplementation("net.fabricmc.fabric-api:fabric-api:$fabricApiVersion")

    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.processResources {
    inputs.property("version", modVersion)
    inputs.property("minecraft_version", mcVersion)
    inputs.property("loader_version", loaderVersion)
    inputs.property("fabric_api_version", fabricApiVersion)
    inputs.property("java_version", javaVer)
    filesMatching("fabric.mod.json") {
        expand(
            "version" to modVersion,
            "minecraft_version" to mcVersion,
            "loader_version" to loaderVersion,
            "fabric_api_version" to fabricApiVersion,
            "java_version" to javaVer
        )
    }
    doLast {
        if (mcVersion != "1.21.1") {
            val recipeRoot = fileTree(destinationDir) { include("data/*/recipe/*.json") }
            val itemRe = Regex("""\{\s*"item"\s*:\s*"([^"]+)"\s*\}""")
            val tagRe = Regex("""\{\s*"tag"\s*:\s*"([^"]+)"\s*\}""")
            recipeRoot.forEach { f ->
                val orig = f.readText(Charsets.UTF_8)
                val next = tagRe.replace(itemRe.replace(orig, "\"$1\""), "\"#$1\"")
                if (next != orig) f.writeText(next, Charsets.UTF_8)
            }
        }
    }
}

tasks.named<ProcessResources>("processTestResources") {
    from(rootProject.file("src/gametest/resources")) {
        include("*.json")
        exclude("fabric.mod.json")
    }
}

tasks.named<org.gradle.jvm.tasks.Jar>("remapJar") {
    archiveFileName.set("salasasa_for_minecraft-${modVersion}+mc${mcVersion}-fabric.jar")
}

java {
    sourceCompatibility = JavaVersion.toVersion(javaVer)
    targetCompatibility = JavaVersion.toVersion(javaVer)
    withSourcesJar()
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(javaVer)
    options.encoding = "UTF-8"
}

val testTmpDir = layout.buildDirectory.dir("tmp/test").get().asFile
val benchmarkTestTarget = providers.gradleProperty("benchmarkTestTarget").getOrElse("1.21.1-fabric")
val fullAllTargetsTest = providers.gradleProperty("fullAllTargetsTest").getOrElse("false").toBoolean()
val runFullTests = fullAllTargetsTest || project.name == benchmarkTestTarget
tasks.test {
    useJUnitPlatform {
        if (!runFullTests) includeTags("loader")
    }
    maxParallelForks = 2
    systemProperty("java.io.tmpdir", testTmpDir.absolutePath)
    doFirst {
        testTmpDir.mkdirs()
    }
}

tasks.withType<AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

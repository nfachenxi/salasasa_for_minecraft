plugins {
    id("java-library")
    id("net.neoforged.moddev")
}

val mcVersion = property("minecraft_version") as String
val neoForgeVersion = property("neoforge_version") as String
val modVersion = property("mod_version") as String
val javaVer = if (mcVersion.startsWith("26.")) 25 else 21
val neoForgeMin = neoForgeVersion.split(".").take(2).joinToString(".")

version = "$modVersion+mc$mcVersion-neoforge"
group = property("maven_group") as String

base {
    archivesName.set("salasasa_for_minecraft")
}

extra["tileAssetsRoot"] = rootProject.projectDir.absolutePath
apply(from = rootProject.file("gradle/tile-assets.gradle"))
apply(from = rootProject.file("gradle/language-assets.gradle"))

repositories {
    mavenCentral()
    maven("https://maven.neoforged.net/releases")
}

val clientSourceSet = sourceSets.create("client") {
    compileClasspath += sourceSets.main.get().output + sourceSets.main.get().compileClasspath
    runtimeClasspath += sourceSets.main.get().output + sourceSets.main.get().runtimeClasspath
}

sourceSets {
    main {
        resources.srcDir(rootProject.file("src/neoforge/resources"))
    }
}

neoForge {
    version = neoForgeVersion

    runs {
        create("client") {
            client()
        }
        create("server") {
            server()
        }
    }

    mods {
        create("salasasa_for_minecraft") {
            sourceSet(sourceSets.main.get())
            sourceSet(clientSourceSet)
        }
    }

    unitTest {
        enable()
        testedMod = mods["salasasa_for_minecraft"]
    }
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.processResources {
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    inputs.property("version", modVersion)
    inputs.property("minecraft_version", mcVersion)
    inputs.property("neoforge_version", neoForgeVersion)
    inputs.property("neoforge_min", neoForgeMin)
    filesMatching("META-INF/neoforge.mods.toml") {
        expand(
            "version" to modVersion,
            "minecraft_version" to mcVersion,
            "neoforge_version" to neoForgeVersion,
            "neoforge_min" to neoForgeMin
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

tasks.named<Jar>("jar") {
    from(clientSourceSet.output)
    archiveFileName.set("salasasa_for_minecraft-${modVersion}+mc${mcVersion}-neoforge.jar")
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

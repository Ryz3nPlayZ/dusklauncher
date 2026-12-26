// Dusk Client for 1.8.9 on Ornithe (Fabric Loader on Ornithe's gen2
// intermediary, Feather names). The sources started as client-mod-189's Forge
// port, remapped from MCP to Feather names with tools/McpToFeather.java; the
// Forge event bus is replaced by mixins and OSL events (see DuskClient).
import net.ornithemc.ploceus.api.PloceusGradleExtensionApi

plugins {
    java
    id("net.fabricmc.fabric-loom-remap") version "1.19-SNAPSHOT"
    id("ploceus") version "1.17.4"
}

val modid = "duskclient"
group = "dev.dusk.client"
version = "${property("mod_version")}+1.8.9-ornithe"
base.archivesName = modid

val ploceus = extensions.getByType<PloceusGradleExtensionApi>().apply {
    setIntermediaryGeneration(2)
}

// Pylon stands in for LWJGL 2 at run time (see the launcher's ornithe.rs), so
// LWJGL 2 is only compiled against: the 2.9.2 build has the same API as the
// 2.9.4 one vanilla lists.
val lwjgl2: Configuration by configurations.creating
val lwjglVersion = "2.9.2-nightly-20140822"
configurations.configureEach {
    if (name != "lwjgl2") exclude(group = "org.lwjgl.lwjgl")
}

repositories {
    mavenCentral()
    maven("https://maven.fabricmc.net/")
    maven("https://maven.ornithemc.net/releases")
    maven("https://libraries.minecraft.net/")
}

dependencies {
    minecraft("com.mojang:minecraft:1.8.9")
    mappings(ploceus.layeredMappings {
        mappings("net.ornithemc:feather-gen2:1.8.9+build.${property("feather_build")}:v2") {
            containsUnpick()
        }
    })
    modImplementation("net.fabricmc:fabric-loader:${property("fabric_loader")}")
    modImplementation("net.ornithemc.osl-gen2:core:${property("osl_core")}") { isTransitive = false }
    modImplementation("net.ornithemc.osl-gen2:keybinds:${property("osl_keybinds")}") { isTransitive = false }
    modImplementation("net.ornithemc.osl-gen2:lifecycle-events:${property("osl_lifecycle")}") { isTransitive = false }

    // Gradle's cache can hold these jars without their metadata (another
    // build fetched them as Minecraft libraries), which an offline build can't
    // resolve by name: the cached jars are used as they are when present.
    val cachedLwjgl = fileTree(gradle.gradleUserHomeDir.resolve("caches/modules-2/files-2.1/org.lwjgl.lwjgl")) {
        include("lwjgl/$lwjglVersion/*/lwjgl-$lwjglVersion.jar", "lwjgl_util/$lwjglVersion/*/lwjgl_util-$lwjglVersion.jar")
    }
    if (cachedLwjgl.files.size == 2) {
        compileOnly(cachedLwjgl)
    } else {
        lwjgl2("org.lwjgl.lwjgl:lwjgl:$lwjglVersion") { isTransitive = false }
        lwjgl2("org.lwjgl.lwjgl:lwjgl_util:$lwjglVersion") { isTransitive = false }
        compileOnly(files(lwjgl2))
    }
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(21)
}

// The sky-fog colour maths is plain Java, shared with the modern client.
tasks.compileJava {
    source(file("../client-mod/src/main/java/dev/dusk/client/render/sky/SkyFog.java"))
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 21
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xmaxerrs", "2000"))
}

loom {
    mixin {
        defaultRefmapName.set("mixins.$modid.refmap.json")
    }
    runs.named("client") {
        if (System.getProperty("os.name").startsWith("Mac")) vmArg("-XstartOnFirstThread")
    }
}

tasks.processResources {
    inputs.property("version", project.version)
    filesMatching("fabric.mod.json") { expand("version" to project.version) }
}

// Copy the finished jar into the launcher's Tauri resources, where the
// launcher picks it up for 1.8.9 Ornithe launches (src-tauri/src/ornithe_instance.rs).
val installToLauncher = tasks.register<Copy>("installToLauncher") {
    // remapJar isn't a Jar task in this Loom, so take its outputs
    from(tasks.named("remapJar")) { include("*.jar") }
    into(rootProject.file("../launcher/src-tauri/resources"))
    rename { "duskclient-1.8.9-ornithe.jar" }
}
tasks.named("build") { finalizedBy(installToLauncher) }

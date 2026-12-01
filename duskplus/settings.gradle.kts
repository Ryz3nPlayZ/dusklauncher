pluginManagement {
    repositories {
        // KikuGie's own Maven comes first, for KikuGie's plugins only.
        // loom-back-compat isn't on the plugin portal, and the portal hands
        // such lookups on to Maven Central. One Dusk+ line couldn't get it on
        // v0.7.38, v0.7.49 and v0.7.52, on all four tries, while KikuGie
        // answered that runner fine: most likely Central throttling the
        // runner, an error that (unlike a "not found") ends Gradle's search
        // before KikuGie is asked. Asked first, KikuGie settles it.
        maven("https://maven.kikugie.dev/releases") {
            name = "KikuGie Releases"
            content { includeGroupByRegex("""dev\.kikugie(\..*)?""") }
        }
        maven("https://maven.kikugie.dev/snapshots") {
            name = "KikuGie Snapshots"
            content { includeGroupByRegex("""dev\.kikugie(\..*)?""") }
        }
        gradlePluginPortal()
        maven("https://maven.fabricmc.net/")
        maven("https://maven.ornithemc.net/releases")
        maven("https://repo.polyfrost.org/releases")
        mavenCentral()
    }

    plugins {
        kotlin("jvm") version "2.4.20"
        kotlin("plugin.serialization") version "2.4.20"
        kotlin("plugin.compose") version "2.4.20"
        id("com.gradleup.shadow") version "9.6.1"
        id("me.modmuss50.mod-publish-plugin") version "2.2.0"
    }
}

plugins {
    id("dev.kikugie.stonecutter") version "0.9.7"
    // Applies the loom variant matching each version and puts it on the buildscript
    // classpath, using `loomx.loom_version` from stonecutter.properties.toml
    id("dev.kikugie.loom-back-compat") version "0.4.2"
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositories {
        mavenLocal()
        mavenCentral()
        maven("https://maven.fabricmc.net/")
        maven("https://repo.polyfrost.org/releases")
        maven("https://repo.polyfrost.org/snapshots")
        maven("https://jitpack.io")
        maven("https://redirector.kotlinlang.org/maven/compose-dev")
        google()
    }
}

stonecutter.create(rootProject) {
    // Per-version dependencies live in stonecutter.properties.toml
    val mcVersions = listOf("1.21.1", "1.21.4", "1.21.5", "1.21.8", "1.21.10", "1.21.11", "26.1", "26.2", "26.3")
    versions(mcVersions.associateBy { "$it-fabric" })
    version("1.8.9-ornithe", "1.8.9")
    vcsVersion = "26.3-fabric"
}

rootProject.name = "PolyPlus"

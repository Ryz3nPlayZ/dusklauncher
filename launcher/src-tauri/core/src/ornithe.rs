//! Ornithe for Minecraft 1.8.9: Fabric Loader on Ornithe's gen2 intermediary.
//!
//! Ornithe's meta serves a drop-in profile like Fabric's:
//! https://meta.ornithemc.net/v3/versions/gen2/fabric-loader/1.8.9/<loader>/profile/json
//! Three things differ from a modern Fabric install:
//! - 1.8.9's JSON spells its game args as one `minecraftArguments` string and
//!   has no `arguments` block, while the profile brings an `arguments` block
//!   with two JVM flags. Merged as is, the launcher would take the version for
//!   a modern one and drop the classpath and every game arg, so the merge
//!   turns the whole thing into modern arrays.
//! - The instance always carries Pylon, a full LWJGL 2 replacement built on
//!   LWJGL 3 and SDL 3 with its own natives (Apple silicon included). Vanilla's
//!   LWJGL 2 comes off the classpath so the two never shadow each other.
//! - Dusk+ and the Polyfrost libraries it needs (OneConfig, polycompose) ask
//!   for Java 25, so the instance runs on Mojang's Java 25 runtime instead of
//!   1.8.9's Java 8.
//! - Ornithe's installer also swaps some of 1.8.9's libraries for newer ones
//!   (log4j 2.0-beta9 becomes 2.19 plus Ornithe's log4j-patch, and newer gson,
//!   jopt-simple, slf4j and so on), listed at
//!   https://meta.ornithemc.net/v3/versions/libraries/1.8.9. Ornithe mods are
//!   built against those: Async Logger calls log4j API that beta9 lacks and
//!   kills the game before the window opens without them.

use crate::meta::{Arguments, JavaVersion, Library, VersionJson};
use crate::{Error, Result};
use serde_json::Value;
use std::path::Path;

pub const GAME_VERSION: &str = "1.8.9";
/// The loader new instances pin, the newest stable one Ornithe lists.
pub const LOADER_VERSION: &str = "0.20.1";
const META: &str = "https://meta.ornithemc.net/v3/versions/gen2/fabric-loader";
const LIBRARIES: &str = "https://meta.ornithemc.net/v3/versions/libraries";
/// Vanilla's log4j, which the library upgrades replace: a saved profile that
/// still lists it predates them and is rebuilt.
const OLD_LOG4J: &str = "org.apache.logging.log4j:log4j-api:2.0-beta9";
/// Mojang's Java 25 runtime, the one 26.x runs on.
const JAVA_COMPONENT: &str = "java-runtime-epsilon";
const JAVA_MAJOR: u32 = 25;

fn profile_url(loader: &str) -> String {
    format!("{META}/{GAME_VERSION}/{loader}/profile/json")
}

fn saved_name(loader: &str) -> String {
    format!("fabric-loader-{loader}-{GAME_VERSION}-ornithe-gen2.json")
}

/// The Ornithe version for an instance, from the profile an earlier launch
/// saved when there is one (a pinned loader's profile never changes), else
/// from Ornithe's meta.
pub async fn install_ornithe(
    client: &reqwest::Client,
    loader_version: Option<&str>,
    versions_dir: &Path,
    vanilla: &VersionJson,
) -> Result<VersionJson> {
    let loader = loader_version.filter(|v| !v.is_empty() && *v != "latest").unwrap_or(LOADER_VERSION);
    let path = versions_dir.join(saved_name(loader));
    if let Some(saved) = std::fs::read(&path).ok().and_then(|b| serde_json::from_slice::<VersionJson>(&b).ok()) {
        if !saved.libraries.iter().any(|l| l.name == OLD_LOG4J) {
            return Ok(saved);
        }
    }
    let text = client.get(profile_url(loader)).send().await?.error_for_status()?.text().await?;
    let upgrades: Vec<Library> = client
        .get(format!("{LIBRARIES}/{GAME_VERSION}"))
        .send()
        .await?
        .error_for_status()?
        .json()
        .await?;
    let merged = ornithe_version(serde_json::from_str(&text)?, &upgrades, vanilla, cfg!(target_os = "macos"))?;
    tokio::fs::create_dir_all(versions_dir).await?;
    tokio::fs::write(&path, serde_json::to_vec_pretty(&merged)?).await?;
    Ok(merged)
}

/// JVM args a pre-1.13 version needs, the same set the launcher supplies for
/// any old JSON (see `launch.rs`).
const LEGACY_JVM_ARGS: &[&str] = &[
    "-Djava.library.path=${natives_directory}",
    "-Djna.tmpdir=${natives_directory}",
    "-Dorg.lwjgl.librarypath=${natives_directory}",
    "-Dorg.lwjgl.util.librarypath=${natives_directory}",
    "-cp",
    "${classpath}",
];

/// Vanilla libraries that stay out: LWJGL 2 (Pylon replaces it), and on a Mac
/// the Intel-only Twitch and controller natives, as for Forge.
fn left_out(library: &Library, mac: bool) -> bool {
    library.name.starts_with("org.lwjgl.lwjgl:")
        || (mac && ["tv.twitch", "net.java.jinput:jinput-platform"].iter().any(|p| library.name.starts_with(p)))
}

/// "group:artifact", the part of a library name two versions share.
fn artifact_key(name: &str) -> String {
    name.split(':').take(2).collect::<Vec<_>>().join(":")
}

/// Vanilla's libraries with Ornithe's upgrades in place of the ones they
/// replace (same group and artifact), and the rest added.
fn upgraded(vanilla: &VersionJson, upgrades: &[Library]) -> VersionJson {
    let mut v = vanilla.clone();
    for lib in upgrades {
        let key = artifact_key(&lib.name);
        match v.libraries.iter().position(|l| artifact_key(&l.name) == key) {
            Some(at) => {
                v.libraries.retain(|l| artifact_key(&l.name) != key);
                v.libraries.insert(at.min(v.libraries.len()), lib.clone());
            }
            None => v.libraries.push(lib.clone()),
        }
    }
    v
}

/// Ornithe's profile merged with vanilla 1.8.9's version (with Ornithe's
/// library upgrades), in modern form.
pub fn ornithe_version(profile: Value, upgrades: &[Library], vanilla: &VersionJson, mac: bool) -> Result<VersionJson> {
    if vanilla.id != GAME_VERSION {
        return Err(Error::Other(format!("Dusk runs Ornithe on {GAME_VERSION} only, not {}", vanilla.id)));
    }
    let Some(game_args) = vanilla.minecraft_arguments.clone() else {
        return Err(Error::Other("vanilla 1.8.9 has no game arguments".into()));
    };
    let mut version = crate::fabric::merge_with_vanilla(profile, &upgraded(vanilla, upgrades))?;
    let loader_jvm = version.arguments.take().map(|a| a.jvm).unwrap_or_default();
    let mut jvm: Vec<Value> = LEGACY_JVM_ARGS.iter().map(|a| Value::from(*a)).collect();
    jvm.extend(loader_jvm);
    version.arguments = Some(Arguments { jvm, game: game_args.split_whitespace().map(Value::from).collect() });
    version.minecraft_arguments = None;
    version.libraries.retain(|l| !left_out(l, mac));
    version.java_version = Some(JavaVersion { component: JAVA_COMPONENT.into(), major_version: JAVA_MAJOR });
    Ok(version)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn vanilla() -> VersionJson {
        serde_json::from_value(serde_json::json!({
            "id": "1.8.9",
            "type": "release",
            "mainClass": "net.minecraft.client.main.Main",
            "minecraftArguments": "--username ${auth_player_name} --version ${version_name} --gameDir ${game_directory}",
            "assets": "1.8",
            "downloads": {"client": {"url": "https://example.test/client.jar", "sha1": "bb", "size": 2}},
            "libraries": [
                {"name": "com.paulscode:librarylwjglopenal:20100824"},
                {"name": "net.java.jinput:jinput:2.0.5"},
                {"name": "net.java.jinput:jinput-platform:2.0.5"},
                {"name": "org.lwjgl.lwjgl:lwjgl:2.9.4-nightly-20150209"},
                {"name": "org.lwjgl.lwjgl:lwjgl-platform:2.9.4-nightly-20150209"},
                {"name": "org.ow2.asm:asm-all:4.1"},
                {"name": "tv.twitch:twitch:6.5"}
            ]
        }))
        .unwrap()
    }

    /// Trimmed from the profile meta served for loader 0.20.1.
    fn profile() -> Value {
        serde_json::json!({
            "id": "fabric-loader-0.20.1-1.8.9-ornithe-gen2",
            "inheritsFrom": "1.8.9-vanilla",
            "type": "release",
            "mainClass": "net.fabricmc.loader.impl.launch.knot.KnotClient",
            "arguments": {"jvm": ["-Dfabric.fixPackageAccess=true", "-Dfabric.gameVersion=1.8.9"], "game": []},
            "libraries": [
                {"name": "org.ow2.asm:asm:9.10.1", "url": "https://maven.fabricmc.net/",
                 "sha1": "ada2141c0cc52ee8f5c48cd5fa4ce0e794f22236", "size": 126151},
                {"name": "net.ornithemc:calamus-intermediary-gen2:1.8.9", "url": "https://maven.ornithemc.net/releases/"},
                {"name": "net.fabricmc:fabric-loader:0.20.1", "url": "https://maven.fabricmc.net/"}
            ]
        })
    }

    #[test]
    fn only_1_8_9_gets_ornithe() {
        let mut other = vanilla();
        other.id = "1.12.2".into();
        assert!(ornithe_version(profile(), &[], &other, false).is_err());
    }

    #[test]
    fn the_merge_keeps_classpath_and_game_args() {
        let v = ornithe_version(profile(), &[], &vanilla(), false).unwrap();
        assert_eq!(v.id, "fabric-loader-0.20.1-1.8.9-ornithe-gen2");
        assert_eq!(v.main_class, "net.fabricmc.loader.impl.launch.knot.KnotClient");
        assert!(v.minecraft_arguments.is_none());
        let args = v.arguments.as_ref().unwrap();
        let jvm: Vec<&str> = args.jvm.iter().filter_map(Value::as_str).collect();
        assert!(jvm.windows(2).any(|w| w == ["-cp", "${classpath}"]));
        assert!(jvm.contains(&"-Dfabric.gameVersion=1.8.9"));
        let game: Vec<&str> = args.game.iter().filter_map(Value::as_str).collect();
        assert_eq!(game[..2], ["--username", "${auth_player_name}"]);
        assert!(v.downloads.client.is_some());
        assert_eq!(v.effective_java().component, "java-runtime-epsilon");
        assert_eq!(v.effective_java().major_version, 25);
    }

    #[test]
    fn pylon_replaces_lwjgl_2_and_the_loader_asm_wins() {
        let v = ornithe_version(profile(), &[], &vanilla(), false).unwrap();
        let names: Vec<&str> = v.libraries.iter().map(|l| l.name.as_str()).collect();
        assert!(!names.iter().any(|n| n.starts_with("org.lwjgl")));
        assert!(names.contains(&"tv.twitch:twitch:6.5"), "kept off a Mac");
        assert!(names.contains(&"net.ornithemc:calamus-intermediary-gen2:1.8.9"));
        let loader = v.libraries.iter().find(|l| l.name == "net.fabricmc:fabric-loader:0.20.1").unwrap();
        assert_eq!(
            loader.resolve_artifact().unwrap().url,
            "https://maven.fabricmc.net/net/fabricmc/fabric-loader/0.20.1/fabric-loader-0.20.1.jar"
        );

        let mac = ornithe_version(profile(), &[], &vanilla(), true).unwrap();
        let names: Vec<&str> = mac.libraries.iter().map(|l| l.name.as_str()).collect();
        assert!(!names.iter().any(|n| n.starts_with("tv.twitch") || n.contains("jinput-platform")));
        assert!(names.contains(&"net.java.jinput:jinput:2.0.5"));
    }

    #[test]
    fn a_saved_profile_starts_without_meta() {
        let dir = std::env::temp_dir().join(format!("dusk-ornithe-saved-{}", std::process::id()));
        std::fs::create_dir_all(&dir).unwrap();
        let v = ornithe_version(profile(), &[], &vanilla(), false).unwrap();
        std::fs::write(dir.join(saved_name(LOADER_VERSION)), serde_json::to_vec(&v).unwrap()).unwrap();
        let client = reqwest::Client::builder().build().unwrap();
        let rt = tokio::runtime::Builder::new_current_thread().enable_all().build().unwrap();
        let got = rt.block_on(install_ornithe(&client, None, &dir, &vanilla())).unwrap();
        assert_eq!(got.id, v.id);
        std::fs::remove_dir_all(&dir).unwrap();
    }

    #[test]
    fn ornithe_library_upgrades_replace_vanilla_log4j() {
        let mut van = vanilla();
        van.libraries.push(serde_json::from_value(serde_json::json!({"name": OLD_LOG4J})).unwrap());
        let upgrades: Vec<Library> = serde_json::from_value(serde_json::json!([
            {"name": "org.apache.logging.log4j:log4j-api:2.19.0", "url": "https://libraries.minecraft.net/"},
            {"name": "net.ornithemc:log4j-patch:1.0.0", "url": "https://maven.ornithemc.net/releases/"},
            {"name": "org.ow2.asm:asm:9.0", "url": "https://libraries.minecraft.net/"}
        ]))
        .unwrap();
        let v = ornithe_version(profile(), &upgrades, &van, false).unwrap();
        let names: Vec<&str> = v.libraries.iter().map(|l| l.name.as_str()).collect();
        assert!(!names.contains(&OLD_LOG4J));
        assert!(names.contains(&"org.apache.logging.log4j:log4j-api:2.19.0"));
        assert!(names.contains(&"net.ornithemc:log4j-patch:1.0.0"));
        assert!(names.contains(&"org.ow2.asm:asm:9.10.1"), "the loader's own libraries still win");
        assert!(!names.contains(&"org.ow2.asm:asm:9.0"));
    }
}

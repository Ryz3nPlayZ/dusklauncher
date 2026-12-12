//! Dusk+, the menus, lobby, settings screen and chat UI that ride on top of
//! DuskClient. It is a GPL-3.0 fork of Polyfrost's PolyPlus (source in
//! `duskplus/`), built per game version by CI and attached to each launcher
//! release as `duskplus-<mc>.jar`. Like DuskClient it goes in through
//! `-Dfabric.addMods`, so mods/ stays as its owner left it. It needs three
//! libraries that live on Modrinth unchanged: OneConfig, polycompose and
//! Fabric Language Kotlin. All four go in together or none do: the fork
//! without OneConfig stops the game at mod resolution.

use crate::appstate::AppState;
use fasterlauncher_core::{download, modrinth as mr};
use std::path::{Path, PathBuf};

/// OneConfig's newest builds need this loader; older pins launch without Dusk+.
const MIN_LOADER: [u32; 3] = [0, 19, 5];

/// The fork's own mod id, and the libraries with their Modrinth projects.
pub const MOD_ID: &str = "polyplus";
const LIBS: [(&str, &str); 3] = [
    ("oneconfig", "oneconfig"),
    ("polycompose", "polycompose"),
    ("fabric-language-kotlin", "fabric-language-kotlin"),
];

/// The 1.8.9 build runs on Ornithe, whose libraries are pinned by Modrinth
/// version id: the set tested together. OneConfig 1.9.5 and polycompose 3.0.10
/// (Ornithe builds), Fabric Language Kotlin 1.14.2 (Modrinth lists it for
/// 1.14+ only, but it doesn't touch the game), and Pylon 0.3.0 and the
/// Ornithe Standard Libraries 0.26.3, which an Ornithe instance carries in
/// its mods already and only come from here when they were taken out.
const LIBS_1_8_9: [(&str, &str); 5] = [
    ("oneconfig", "qX0lsG8i"),
    ("polycompose", "hexiUoUr"),
    ("fabric-language-kotlin", "SKW1BTL3"),
    ("pylon", "pnIcE2ML"),
    ("osl", "rbQO9s4r"),
];
const LEGACY: &str = "1.8.9";

/// Evergreen HUD, OneClient's HUD pack (synced lyrics, now playing and the
/// rest, all off until added in the HUD editor), pinned to the 3.10.0 builds
/// Dusk+ compiles against; both need only OneConfig 1.9+ and polycompose.
/// Optional: a launch without it still has Dusk+.
fn evergreen_pin(target: &str) -> Option<&'static str> {
    match target {
        LEGACY => Some("SbEQNaUw"),
        "1.21.11" => Some("YjEX9asb"),
        _ => None,
    }
}

/// The Fabric builds' libraries, pinned by Modrinth version id in [`LIBS`]
/// order: OneConfig 1.10.4, polycompose 3.1.2 and Fabric Language Kotlin
/// 1.14.2, the set Dusk+ ran with before OneConfig 1.11 (needing a newer
/// Kotlin) broke launches. Taking the newest from Modrinth let an upstream
/// release drop Dusk+ with no change on our side; a pin moves only when we
/// move it.
fn pins(target: &str) -> Option<[&'static str; 3]> {
    const FLK: &str = "SKW1BTL3";
    Some(match target {
        "1.21.1" => ["WRmSeFw8", "itVdSI5W", FLK],
        "1.21.4" => ["mppAt865", "aQlbM1FE", FLK],
        "1.21.5" => ["x73VJGuk", "Cla4GJTq", FLK],
        "1.21.8" => ["B3qkfngg", "po8ti06u", FLK],
        "1.21.10" => ["zyiU3Ntq", "uWln1w8Z", FLK],
        "1.21.11" => ["U0BXcWdK", "eCVfhBpC", FLK],
        "26.1" => ["1FT9UDy4", "aA4NJIld", FLK],
        "26.2" => ["95sW4TeX", "X26Eflix", FLK],
        "26.3" => ["y34ihcZy", "4UMUCGTE", FLK],
        _ => return None,
    })
}

/// The fork build a game version runs: exact for 1.21.x, the release line
/// for 26.x (one build covers 26.1, 26.1.1 and so on). 1.8.9's runs on
/// Ornithe, the rest on Fabric.
pub fn target_for(game_version: &str) -> Option<&'static str> {
    const EXACT: [&str; 7] = [LEGACY, "1.21.1", "1.21.4", "1.21.5", "1.21.8", "1.21.10", "1.21.11"];
    const LINES: [&str; 3] = ["26.1", "26.2", "26.3"];
    if let Some(v) = EXACT.iter().find(|v| **v == game_version) {
        return Some(v);
    }
    LINES
        .iter()
        .find(|line| game_version == **line || game_version.strip_prefix(**line).is_some_and(|rest| rest.starts_with('.')))
        .copied()
}

pub fn loader_ok(loader_version: Option<&str>) -> bool {
    let Some(v) = loader_version else { return true };
    let mut have = [0u32; 3];
    for (slot, part) in have.iter_mut().zip(v.split(['.', '+', '-']).take(3)) {
        match part.parse() {
            Ok(n) => *slot = n,
            Err(_) => return true,
        }
    }
    have >= MIN_LOADER
}

/// Jars to add for this launch: the fork plus whichever libraries the
/// instance doesn't carry itself. Empty when Dusk+ doesn't apply or a piece
/// couldn't be had (then the game starts with DuskClient alone).
pub async fn jars(state: &AppState, game_version: &str, mods_dir: &Path) -> Vec<PathBuf> {
    let Some(target) = target_for(game_version) else { return Vec::new() };
    let mods = mods_dir.to_path_buf();
    let theirs = tokio::task::spawn_blocking(move || metas(&jars_in(&mods))).await.unwrap_or_default();
    let have = mod_set(&theirs);
    let have = |id: &str| have.contains_key(id);
    // the player installed PolyPlus (or Dusk+) themselves: theirs runs
    if have(MOD_ID) {
        return Vec::new();
    }
    // The fork and every library are looked up at once: each library is a
    // Modrinth round trip (up to 25 s when Modrinth is slow), and one after
    // another they held the launch for all four.
    // 1.8.9 runs on Ornithe: its libraries are pinned below, and e4mc has no build for it
    let legacy = target == LEGACY;
    let need = |id: &str| !legacy && !have(id);
    let pin = pins(target).unwrap_or_default();
    let (fork, a, b, c, relay) = tokio::join!(
        fork_jar(state, target),
        library(state, LIBS[0], pin[0], need(LIBS[0].0)),
        library(state, LIBS[1], pin[1], need(LIBS[1].0)),
        library(state, LIBS[2], pin[2], need(LIBS[2].0)),
        async {
            // e4mc, so a world hosted from the social screen gets an address
            // friends can join. It sits idle until a world is opened to LAN.
            match need(crate::hosting::E4MC_MOD_ID) {
                true => Some(crate::hosting::relay_jar(state, game_version).await),
                false => None,
            }
        },
    );
    let Some(fork) = fork else {
        tracing::warn!("Dusk+ for {target} isn't available; launching without it");
        return Vec::new();
    };
    let mut out = vec![fork];
    if legacy {
        for (mod_id, version) in LIBS_1_8_9 {
            if have(mod_id) {
                continue;
            }
            match pinned_jar(state, mod_id, version).await {
                Some(jar) => out.push(jar),
                None => {
                    tracing::warn!("could not get {mod_id} for {game_version}; launching without Dusk+");
                    return Vec::new();
                }
            }
        }
    }
    for lib in [a, b, c] {
        match lib {
            Lib::Theirs => {}
            Lib::Ours(jar) => out.push(jar),
            Lib::Missing(project) => {
                tracing::warn!("could not get {project} for {game_version}; launching without Dusk+");
                return Vec::new();
            }
        }
    }
    match relay {
        Some(Some(jar)) => out.push(jar),
        Some(None) => tracing::warn!("could not get e4mc for {game_version}; in-game hosting will have no address"),
        None => {}
    }
    if let Some(pin) = evergreen_pin(target).filter(|_| !have("evergreenhud")) {
        match pinned_jar(state, "evergreenhud", pin).await {
            Some(jar) => out.push(jar),
            None => tracing::warn!("could not get Evergreen HUD for {game_version}; launching without its HUDs"),
        }
    }
    // No Polydium here: added to every instance it moved the game onto its
    // Vulkan backend, which crashed with Astra and Iris shaders, and its
    // OpenGL mode cost frames. An instance that wants it has it in its mods.
    //
    // The instance's own copies of the libraries stand in for ours, and its
    // other mods sit next to them: an old Kotlin or a mod that breaks
    // OneConfig stops the loader before the game opens. Then this launch
    // goes without Dusk+ rather than not at all.
    let added = out.clone();
    let mut ours = tokio::task::spawn_blocking(move || metas(&added)).await.unwrap_or_default();
    // An instance copy of a library older than ours need (OneConfig moving to
    // a newer Kotlin) is updated the way the player would: ours goes in and
    // theirs is turned off, instead of the launch going without Dusk+.
    let old = if legacy { Vec::new() } else { stale(&theirs, &ours) };
    for (i, (id, _)) in LIBS.iter().enumerate().filter(|(_, (id, _))| old.contains(id)) {
        let Some(jar) = pinned_jar(state, id, pin[i]).await else {
            tracing::warn!("could not get a newer {id} for {game_version}; launching without Dusk+");
            return Vec::new();
        };
        let j = jar.clone();
        ours.extend(tokio::task::spawn_blocking(move || metas(&[j])).await.unwrap_or_default());
        out.push(jar);
    }
    let theirs: Vec<_> = theirs.into_iter().filter(|m| !old.iter().any(|o| *o == text(m, "id"))).collect();
    if let Some(why) = clash(&theirs, &ours) {
        tracing::warn!("launching without Dusk+: {why}");
        return Vec::new();
    }
    let mods = mods_dir.to_path_buf();
    if !old.is_empty() {
        let m = mods.clone();
        for off in tokio::task::spawn_blocking(move || turn_off(&jars_in(&m), &old)).await.unwrap_or_default() {
            tracing::warn!("turned off {}: Dusk+ needs a newer one, which this launch adds", off.display());
        }
    }
    if target == LEGACY {
        return out;
    }
    for off in tokio::task::spawn_blocking(move || turn_off_for_relay(&jars_in(&mods))).await.unwrap_or_default() {
        tracing::warn!("turned off {} for this instance: it drops singleplayer joins next to e4mc", off.display());
    }
    out
}

/// Mods that stop a singleplayer world from opening once e4mc is in. With
/// Krypton and e4mc both rewriting the server's login handler, the join to
/// the game's own world dies at login every time (an instance with Krypton
/// turned off joins fine). Krypton does next to nothing on a client, so it is
/// turned off the way the player would: renamed to `.jar.disabled`.
const BREAKS_WITH_RELAY: [&str; 1] = ["krypton"];

fn turn_off_for_relay(jars: &[PathBuf]) -> Vec<PathBuf> {
    turn_off(jars, &BREAKS_WITH_RELAY)
}

/// Renames the jars whose mod id is one of `ids` to `.jar.disabled`.
fn turn_off(jars: &[PathBuf], ids: &[&str]) -> Vec<PathBuf> {
    let mut off = Vec::new();
    for jar in jars {
        let Some(meta) = crate::mods::fabric_meta(jar) else { continue };
        if !ids.contains(&text(&meta, "id")) {
            continue;
        }
        let to = PathBuf::from(format!("{}.disabled", jar.display()));
        match std::fs::rename(jar, &to) {
            Ok(()) => off.push(to),
            Err(e) => tracing::warn!("could not turn off {}: {e}", jar.display()),
        }
    }
    off
}

/// fabric.mod.json of each jar that has one, and an id-and-version entry for
/// each mod a jar bundles: the Ornithe Standard Libraries are one jar whose
/// modules (`osl-keybinds`, `osl-core`, ...) are what other mods depend on.
fn metas(jars: &[PathBuf]) -> Vec<serde_json::Value> {
    let mut out = Vec::new();
    for jar in jars {
        let Some(meta) = crate::mods::fabric_meta(jar) else { continue };
        out.extend(bundled(jar, &meta));
        out.push(meta);
    }
    out
}

/// The mods bundled one level down in a jar, as bare `{id, version}` entries.
fn bundled(jar: &Path, meta: &serde_json::Value) -> Vec<serde_json::Value> {
    use std::io::Read;
    let files: Vec<&str> = meta.get("jars").and_then(|v| v.as_array()).into_iter().flatten().filter_map(|j| j.get("file")?.as_str()).collect();
    if files.is_empty() {
        return Vec::new();
    }
    let Some(mut zip) = std::fs::File::open(jar).ok().and_then(|f| zip::ZipArchive::new(f).ok()) else { return Vec::new() };
    let mut out = Vec::new();
    for file in files {
        let Some(bytes) = crate::mods::read_zip_entry(&mut zip, file, 64 << 20) else { continue };
        let Ok(mut inner) = zip::ZipArchive::new(std::io::Cursor::new(bytes)) else { continue };
        let Ok(mut entry) = inner.by_name("fabric.mod.json") else { continue };
        let mut raw = Vec::new();
        if entry.read_to_end(&mut raw).is_err() {
            continue;
        }
        let Ok(m) = serde_json::from_slice::<serde_json::Value>(&raw) else { continue };
        let mut bare = serde_json::json!({"id": text(&m, "id"), "version": text(&m, "version")});
        if let Some(p) = m.get("provides") {
            bare["provides"] = p.clone();
        }
        out.push(bare);
    }
    out
}

fn text<'a>(meta: &'a serde_json::Value, key: &str) -> &'a str {
    meta.get(key).and_then(|v| v.as_str()).unwrap_or("")
}

/// Every id the jars answer to, its own and what it provides, with its version.
fn mod_set(metas: &[serde_json::Value]) -> std::collections::HashMap<String, String> {
    let mut set = std::collections::HashMap::new();
    for m in metas {
        let version = text(m, "version").to_string();
        let provides = m.get("provides").and_then(|v| v.as_array()).into_iter().flatten().filter_map(|v| v.as_str());
        for id in std::iter::once(text(m, "id")).chain(provides).filter(|id| !id.is_empty()) {
            set.insert(id.to_string(), version.clone());
        }
    }
    set
}

/// A depends/breaks table: id to the version ranges, any of which counts.
fn ranges(meta: &serde_json::Value, key: &str) -> Vec<(String, Vec<String>)> {
    let Some(table) = meta.get(key).and_then(|v| v.as_object()) else { return Vec::new() };
    table
        .iter()
        .map(|(id, v)| {
            let any = match v {
                serde_json::Value::Array(a) => a.iter().filter_map(|s| s.as_str().map(str::to_string)).collect(),
                v => vec![v.as_str().unwrap_or("*").to_string()],
            };
            (id.clone(), any)
        })
        .collect()
}

/// Why the jars we add can't load next to the instance's mods, when the
/// loader would refuse them: something ours needs is missing or too old, or
/// one side's `breaks` names the other. (`conflicts` only warns, so it's left.)
fn clash(theirs: &[serde_json::Value], ours: &[serde_json::Value]) -> Option<String> {
    // the loader, the game, Java and Fabric API are the launcher's to get right
    const SKIP: [&str; 5] = ["minecraft", "java", "fabricloader", "fabric-api", "fabric"];
    let their_set = mod_set(theirs);
    let our_set = mod_set(ours);
    let mut all = their_set.clone();
    all.extend(our_set.clone());
    for m in ours {
        let name = text(m, "id");
        for (dep, any) in ranges(m, "depends") {
            if SKIP.contains(&dep.as_str()) {
                continue;
            }
            match all.get(&dep) {
                None => return Some(format!("{name} needs {dep}, which isn't there")),
                Some(v) if !in_ranges(&any, v) => {
                    return Some(format!("{name} needs {dep} {}, the instance has {v}", any.join(" or ")));
                }
                _ => {}
            }
        }
        for (other, any) in ranges(m, "breaks") {
            if let Some(v) = their_set.get(&other).filter(|v| in_ranges(&any, v)) {
                return Some(format!("{name} can't run with {other} {v} from the instance's mods"));
            }
        }
    }
    for m in theirs {
        // a library ours brings in (or updates) has to suit the instance's mods too
        for (dep, any) in ranges(m, "depends") {
            if let Some(v) = our_set.get(&dep).filter(|v| !in_ranges(&any, v)) {
                return Some(format!("{} in the instance's mods needs {dep} {}, ours is {v}", text(m, "id"), any.join(" or ")));
            }
        }
        for (other, any) in ranges(m, "breaks") {
            if let Some(v) = our_set.get(&other).filter(|v| in_ranges(&any, v)) {
                return Some(format!("{} in the instance's mods can't run with {other} {v}", text(m, "id")));
            }
        }
    }
    None
}

/// The libraries the instance carries in a version one of our jars won't take.
fn stale(theirs: &[serde_json::Value], ours: &[serde_json::Value]) -> Vec<&'static str> {
    let have = mod_set(theirs);
    LIBS.iter()
        .map(|(id, _)| *id)
        .filter(|id| {
            have.get(*id).is_some_and(|v| ours.iter().any(|m| ranges(m, "depends").iter().any(|(d, any)| d == id && !in_ranges(any, v))))
        })
        .collect()
}

/// Fabric's version ranges: any of the alternatives, each a space-separated
/// list of terms that all hold (`>=1.2`, `<2`, `~1.4`, `^3.0`, `1.21.x`, `*`).
fn in_ranges(any: &[String], version: &str) -> bool {
    any.is_empty() || any.iter().any(|r| r.split_whitespace().all(|term| holds(term, version)))
}

fn holds(term: &str, version: &str) -> bool {
    use std::cmp::Ordering::*;
    if term == "*" {
        return true;
    }
    let (op, want) = ["^", "~", ">=", "<=", ">", "<", "="]
        .iter()
        .find_map(|op| term.strip_prefix(op).map(|rest| (*op, rest)))
        .unwrap_or(("=", term));
    let (Some(have), Some(want_v)) = (Ver::parse(version), Ver::parse(want)) else {
        // a version we can't read (a placeholder, a date) isn't ours to block on
        return true;
    };
    let ord = have.cmp(&want_v);
    let same = |k: usize| have.prefix(k) == want_v.prefix(k);
    match op {
        ">=" => ord != Less,
        "<=" => ord != Greater,
        ">" => ord == Greater,
        "<" => ord == Less,
        // ~1.4.2 keeps 1.4, ~1 keeps 1; ^3.0 keeps 3
        "~" => ord != Less && same(want_v.core.len().clamp(1, 2)),
        "^" => ord != Less && same(1),
        _ if want.split('.').any(|p| matches!(p, "x" | "X" | "*")) => {
            same(want.split('.').take_while(|p| !matches!(*p, "x" | "X" | "*")).count())
        }
        _ => ord == Equal,
    }
}

/// A version as Fabric compares it: numeric core, then a pre-release that
/// sorts below the plain release; build metadata after `+` doesn't count.
#[derive(PartialEq, Eq)]
struct Ver {
    core: Vec<u64>,
    pre: Option<String>,
}

impl Ver {
    fn parse(s: &str) -> Option<Ver> {
        let s = s.split('+').next()?.trim();
        let (core, pre) = match s.split_once('-') {
            Some((c, p)) => (c, Some(p.to_string())),
            None => (s, None),
        };
        let core = core
            .split('.')
            .map(|p| if matches!(p, "x" | "X" | "*") { Some(0) } else { p.parse().ok() })
            .collect::<Option<Vec<u64>>>()?;
        (!core.is_empty()).then_some(Ver { core, pre })
    }

    /// The first `k` parts, missing ones as 0.
    fn prefix(&self, k: usize) -> Vec<u64> {
        (0..k).map(|i| self.core.get(i).copied().unwrap_or(0)).collect()
    }
}

impl Ord for Ver {
    fn cmp(&self, other: &Self) -> std::cmp::Ordering {
        let n = self.core.len().max(other.core.len());
        let at = |v: &Ver, i: usize| v.core.get(i).copied().unwrap_or(0);
        (0..n).map(|i| at(self, i).cmp(&at(other, i))).find(|o| o.is_ne()).unwrap_or_else(|| match (&self.pre, &other.pre) {
            (None, None) => std::cmp::Ordering::Equal,
            (None, Some(_)) => std::cmp::Ordering::Greater,
            (Some(_), None) => std::cmp::Ordering::Less,
            (Some(a), Some(b)) => a.cmp(b),
        })
    }
}

impl PartialOrd for Ver {
    fn partial_cmp(&self, other: &Self) -> Option<std::cmp::Ordering> {
        Some(self.cmp(other))
    }
}

fn safe(name: &str) -> String {
    name.chars()
        .map(|c| if c.is_ascii_alphanumeric() || matches!(c, '.' | '-' | '_') { c } else { '_' })
        .collect()
}

/// A jar is the fork when its fabric.mod.json says so; a cut-off download or
/// an HTML error page isn't.
fn is_fork(path: &Path) -> bool {
    crate::mods::fabric_meta(path).and_then(|m| m.get("id")?.as_str().map(|id| id == MOD_ID)).unwrap_or(false)
}

/// The loader a fork build is made for, as its folder under `duskplus/versions/` says.
fn platform(target: &str) -> &'static str {
    if target == LEGACY { "ornithe" } else { "fabric" }
}

/// A local build of the fork: `DUSK_PLUS_JAR` (a jar, or a folder holding
/// one) when set, else in debug builds the repo's own `duskplus/` output.
fn local_fork(target: &str) -> Option<PathBuf> {
    let pick = |dir: &Path| -> Option<PathBuf> {
        std::fs::read_dir(dir)
            .ok()?
            .flatten()
            .map(|e| e.path())
            .filter(|p| {
                let name = p.file_name().and_then(|n| n.to_str()).unwrap_or("");
                name.ends_with(".jar") && !name.contains("-sources") && !name.contains("-dev")
            })
            .find(|p| is_fork(p))
    };
    if let Some(over) = std::env::var_os("DUSK_PLUS_JAR").map(PathBuf::from) {
        if over.is_file() {
            return is_fork(&over).then_some(over);
        }
        return pick(&over).or_else(|| pick(&over.join(format!("{target}-{}/build/libs", platform(target)))));
    }
    if cfg!(debug_assertions) {
        let dir = Path::new(env!("CARGO_MANIFEST_DIR"))
            .join("../../duskplus/versions")
            .join(format!("{target}-{}/build/libs", platform(target)));
        return pick(&dir);
    }
    None
}

/// The fork build this launcher release ships, fetched once into
/// `tools/duskplus/<target>/`. Offline, the copy fetched last time.
async fn fork_jar(state: &AppState, target: &str) -> Option<PathBuf> {
    if let Some(local) = local_fork(target) {
        return Some(local);
    }
    let dir = state.data_dir.join("tools").join("duskplus").join(safe(target));
    let release = env!("CARGO_PKG_VERSION");
    let dest = dir.join(format!("duskplus-{target}-{release}.jar"));
    if dest.is_file() && is_fork(&dest) {
        return Some(dest);
    }
    let dl = download::Download {
        url: format!("https://github.com/ryz3nplayz/dusklauncher/releases/download/v{release}/duskplus-{target}.jar"),
        dest: dest.clone(),
        sha1: None,
        size: None,
    };
    match download::download_one(&state.client, &dl).await {
        Ok(()) if is_fork(&dest) => {
            for old in jars_in(&dir).into_iter().filter(|p| *p != dest) {
                let _ = std::fs::remove_file(old);
            }
            Some(dest)
        }
        res => {
            if let Err(e) = res {
                tracing::warn!("could not fetch Dusk+ {target}: {e}");
            }
            let _ = std::fs::remove_file(&dest);
            jars_in(&dir).into_iter().find(|p| is_fork(p))
        }
    }
}

/// One of Dusk+'s libraries for this launch.
enum Lib {
    /// Not wanted: the instance has its own copy, which stands in for ours,
    /// or the build doesn't use it (1.8.9).
    Theirs,
    Ours(PathBuf),
    /// Neither a download nor an earlier copy: the Modrinth project.
    Missing(&'static str),
}

async fn library(state: &AppState, (id, project): (&str, &'static str), pin: &str, needed: bool) -> Lib {
    if !needed {
        return Lib::Theirs;
    }
    match pinned_jar(state, id, pin).await {
        Some(jar) => Lib::Ours(jar),
        None => Lib::Missing(project),
    }
}

/// How long a library this launcher build fetched counts as current. Inside
/// it, launches use the copy on disk without asking Modrinth again.
const RECHECK_AFTER: std::time::Duration = std::time::Duration::from_secs(6 * 60 * 60);
const CHECKED: &str = ".checked";

/// The jar in `dir` if this launcher build asked Modrinth about it less than
/// [`RECHECK_AFTER`] ago. A new launcher build asks again at once, so a Dusk+
/// that needs a newer library never starts next to an old one.
pub(crate) fn fresh_jar(dir: &Path) -> Option<PathBuf> {
    let stamp = dir.join(CHECKED);
    let age = std::fs::metadata(&stamp).ok()?.modified().ok()?.elapsed().ok()?;
    if age > RECHECK_AFTER || std::fs::read_to_string(&stamp).ok()?.trim() != env!("CARGO_PKG_VERSION") {
        return None;
    }
    let mut jars = jars_in(dir);
    match jars.len() {
        1 => jars.pop(),
        _ => None,
    }
}

/// Notes that the jar in `dir` is the newest Modrinth had just now.
pub(crate) fn mark_fresh(dir: &Path) {
    let _ = std::fs::write(dir.join(CHECKED), env!("CARGO_PKG_VERSION"));
}

/// Pylon, for an Ornithe instance whose mods/ lacks it: Ornithe's 1.8.9 runs
/// without LWJGL 2 (see `ornithe.rs` in core), so without Pylon no window opens.
pub async fn pylon_if_missing(state: &AppState, mods_dir: &Path) -> Option<PathBuf> {
    let mods = mods_dir.to_path_buf();
    let have = tokio::task::spawn_blocking(move || crate::mods::fabric_mod_ids(&mods).contains("pylon")).await.unwrap_or(false);
    if have {
        return None;
    }
    let (mod_id, version) = LIBS_1_8_9.iter().copied().find(|(id, _)| *id == "pylon")?;
    pinned_jar(state, mod_id, version).await
}

/// A library pinned by Modrinth version id, kept in
/// `tools/duskplus/libs/<mod>/<version id>/`. A pin never changes, so a copy
/// on disk is used as it is.
async fn pinned_jar(state: &AppState, mod_id: &str, version_id: &str) -> Option<PathBuf> {
    let dir = state.data_dir.join("tools").join("duskplus").join("libs").join(safe(mod_id)).join(safe(version_id));
    if let Some(jar) = jars_in(&dir).into_iter().next() {
        return Some(jar);
    }
    let fetched = async {
        let ver = mr::version(&state.client, version_id).await.map_err(|e| e.to_string())?;
        let file = ver.files.iter().find(|f| f.primary).or_else(|| ver.files.first()).ok_or("no file")?;
        let dest = dir.join(crate::mods::sanitize_filename(&file.filename)?);
        let dl = download::Download {
            url: file.url.clone(),
            dest: dest.clone(),
            sha1: file.hashes.get("sha1").cloned(),
            size: Some(file.size),
        };
        download::download_one(&state.client, &dl).await.map_err(|e| e.to_string())?;
        Ok::<_, String>(dest)
    }
    .await;
    fetched.map_err(|e| tracing::warn!("could not fetch {mod_id} ({version_id}): {e}")).ok()
}

fn jars_in(dir: &Path) -> Vec<PathBuf> {
    std::fs::read_dir(dir)
        .map(|rd| rd.flatten().map(|e| e.path()).filter(|p| p.extension().is_some_and(|x| x == "jar")).collect())
        .unwrap_or_default()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn picks_the_fork_build_for_a_game_version() {
        assert_eq!(target_for("1.21.11"), Some("1.21.11"));
        assert_eq!(target_for("1.21.1"), Some("1.21.1"));
        assert_eq!(target_for("1.21.3"), None);
        assert_eq!(target_for("26.1"), Some("26.1"));
        assert_eq!(target_for("26.1.2"), Some("26.1"));
        assert_eq!(target_for("26.10"), None);
        assert_eq!(target_for("1.8.9"), Some("1.8.9"));
        assert_eq!(target_for("1.8.8"), None);
    }

    #[test]
    fn every_fabric_build_has_pinned_libraries() {
        for v in ["1.21.1", "1.21.4", "1.21.5", "1.21.8", "1.21.10", "1.21.11", "26.1", "26.2", "26.3"] {
            assert!(pins(target_for(v).unwrap()).is_some(), "{v}");
        }
    }

    #[test]
    fn reads_fabric_version_ranges() {
        let r = |s: &str| vec![s.to_string()];
        assert!(in_ranges(&r(">=1.14.1+kotlin.2.4.20"), "1.14.2+kotlin.2.4.21"));
        assert!(!in_ranges(&r(">=1.14.1+kotlin.2.4.20"), "1.13.4+kotlin.2.2.0"));
        assert!(in_ranges(&r("<0.8.12-beta.1"), "0.8.11"));
        assert!(!in_ranges(&r("<0.8.12-beta.1"), "0.8.12"));
        assert!(in_ranges(&r(">=1.21.11 <=1.21.11"), "1.21.11"));
        assert!(!in_ranges(&r(">=1.21.11 <=1.21.11"), "1.21.10"));
        assert!(in_ranges(&r("~1.4.2"), "1.4.9"));
        assert!(!in_ranges(&r("~1.4.2"), "1.5.0"));
        assert!(in_ranges(&r("^3.0.7"), "3.9.0"));
        assert!(!in_ranges(&r("^3.0.7"), "4.0.0"));
        assert!(in_ranges(&r("1.21.x"), "1.21.4"));
        assert!(in_ranges(&r("*"), "anything"));
        assert!(in_ranges(&[], "1.0"));
        assert!(in_ranges(&r(">=1.0"), "${version}"));
        assert!(in_ranges(&["<1".to_string(), ">=2".to_string()], "2.1"));
    }

    #[test]
    fn spots_instances_our_jars_cannot_join() {
        use serde_json::json;
        let ours = vec![
            json!({"id": "polyplus", "version": "2.4.1", "depends": {"minecraft": "1.21.11", "fabric-language-kotlin": ">=1.14.1", "oneconfigv1": ">=1.9.0"}, "breaks": {"auto-reauth": "*"}}),
            json!({"id": "oneconfig", "version": "1.9.5", "provides": ["oneconfigv1"], "depends": {"fabric-language-kotlin": ">=1.14.1+kotlin.2.4.20"}}),
        ];
        let kotlin = |v: &str| json!({"id": "fabric-language-kotlin", "version": v});
        assert_eq!(clash(&[kotlin("1.14.2+kotlin.2.4.21")], &ours), None);
        assert!(clash(&[kotlin("1.13.4+kotlin.2.2.0")], &ours).unwrap().contains("fabric-language-kotlin"));
        assert!(clash(&[], &ours).unwrap().contains("isn't there"));
        let reauth = json!({"id": "auto-reauth", "version": "1.0"});
        assert!(clash(&[kotlin("1.14.2"), reauth], &ours).unwrap().contains("auto-reauth"));
        let old_hud = json!({"id": "vanillahud", "version": "2.0", "breaks": {"oneconfig": "<2"}});
        assert!(clash(&[kotlin("1.14.2"), old_hud], &ours).unwrap().contains("vanillahud"));
    }

    #[test]
    fn spots_instance_libraries_too_old_for_ours() {
        use serde_json::json;
        let ours = vec![json!({"id": "oneconfig", "version": "1.11.0", "depends": {"fabric-language-kotlin": ">=1.14.4+kotlin.2.5.0"}})];
        let kotlin = |v: &str| json!({"id": "fabric-language-kotlin", "version": v});
        assert_eq!(stale(&[kotlin("1.14.2+kotlin.2.4.21")], &ours), vec!["fabric-language-kotlin"]);
        assert!(stale(&[kotlin("1.14.5+kotlin.2.5.1")], &ours).is_empty());
        assert!(stale(&[], &ours).is_empty());
        let pinned = json!({"id": "oldmod", "version": "1", "depends": {"fabric-language-kotlin": "<1.14.4"}});
        assert!(clash(&[pinned], &[kotlin("1.14.4+kotlin.2.5.0")]).unwrap().contains("oldmod"));
    }

    #[test]
    fn turns_off_krypton_next_to_e4mc() {
        use std::io::Write;
        let dir = std::env::temp_dir().join(format!("duskplus-relay-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        std::fs::create_dir_all(&dir).unwrap();
        let jar = |name: &str, id: &str| {
            let mut zip = zip::ZipWriter::new(std::fs::File::create(dir.join(name)).unwrap());
            zip.start_file("fabric.mod.json", zip::write::SimpleFileOptions::default()).unwrap();
            write!(zip, r#"{{"schemaVersion":1,"id":"{id}","version":"1"}}"#).unwrap();
            zip.finish().unwrap();
        };
        jar("krypton-0.2.10.jar", "krypton");
        jar("sodium.jar", "sodium");
        let off = turn_off_for_relay(&jars_in(&dir));
        assert_eq!(off, vec![dir.join("krypton-0.2.10.jar.disabled")]);
        assert!(!dir.join("krypton-0.2.10.jar").exists());
        assert!(dir.join("sodium.jar").exists());
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn reads_the_modules_a_jar_bundles() {
        use std::io::Write;
        let dir = std::env::temp_dir().join(format!("duskplus-bundled-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        std::fs::create_dir_all(&dir).unwrap();
        let mut inner = zip::ZipWriter::new(std::io::Cursor::new(Vec::new()));
        inner.start_file("fabric.mod.json", zip::write::SimpleFileOptions::default()).unwrap();
        write!(inner, r#"{{"schemaVersion":1,"id":"osl-keybinds","version":"0.3.4"}}"#).unwrap();
        let inner = inner.finish().unwrap().into_inner();
        let path = dir.join("osl.jar");
        let mut outer = zip::ZipWriter::new(std::fs::File::create(&path).unwrap());
        let opts = zip::write::SimpleFileOptions::default();
        outer.start_file("fabric.mod.json", opts).unwrap();
        write!(outer, r#"{{"schemaVersion":1,"id":"osl","version":"0.26.3","jars":[{{"file":"META-INF/jars/keybinds.jar"}}]}}"#).unwrap();
        outer.start_file("META-INF/jars/keybinds.jar", opts).unwrap();
        outer.write_all(&inner).unwrap();
        outer.finish().unwrap();

        let theirs = metas(&[path]);
        let ours = vec![serde_json::json!({"id": "polyplus", "version": "2.4.1", "depends": {"osl-keybinds": "*"}})];
        assert_eq!(clash(&theirs, &ours), None);
        assert!(clash(&[], &ours).is_some());
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn reuses_a_library_checked_recently_by_this_build() {
        let dir = std::env::temp_dir().join(format!("duskplus-fresh-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        std::fs::create_dir_all(&dir).unwrap();
        let jar = dir.join("oneconfig-1.9.5.jar");
        std::fs::write(&jar, b"jar").unwrap();
        // never checked
        assert_eq!(fresh_jar(&dir), None);
        mark_fresh(&dir);
        assert_eq!(fresh_jar(&dir), Some(jar.clone()));
        // checked by another launcher build
        std::fs::write(dir.join(CHECKED), "0.0.1").unwrap();
        assert_eq!(fresh_jar(&dir), None);
        // checked too long ago
        mark_fresh(&dir);
        let old = std::time::SystemTime::now() - RECHECK_AFTER - std::time::Duration::from_secs(60);
        std::fs::File::options().write(true).open(dir.join(CHECKED)).unwrap().set_modified(old).unwrap();
        assert_eq!(fresh_jar(&dir), None);
        // two jars: not sure which is current
        mark_fresh(&dir);
        std::fs::write(dir.join("oneconfig-1.9.4.jar"), b"jar").unwrap();
        assert_eq!(fresh_jar(&dir), None);
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn needs_a_new_enough_loader() {
        assert!(loader_ok(None));
        assert!(loader_ok(Some("0.19.5")));
        assert!(loader_ok(Some("0.20.0")));
        assert!(!loader_ok(Some("0.19.4")));
        assert!(!loader_ok(Some("0.17.2")));
    }
}

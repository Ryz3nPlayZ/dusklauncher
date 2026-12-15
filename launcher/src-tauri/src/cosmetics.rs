//! Cosmetics: the catalog shipped inside the bundled DuskClient jar and the
//! player's chosen loadout (docs/COSMETICS.md).
//!
//! The jar is the single source of truth for what exists — the launcher
//! reads `assets/duskclient/cosmetics/registry.json` (and the cape PNGs)
//! straight out of the zip, so there is never a second copy of the catalog
//! to keep in sync. The loadout is launcher-wide (`<data>/cosmetics.json`)
//! and is written into every Fabric instance's `config/duskclient.json` at
//! launch, which is where the mod picks it up; it is also pushed to the Dusk
//! service so other Dusk players see it (`dusk::publish_loadout`).
//!
//! What the player *owns* lives on the Dusk service (coins, purchases,
//! redeem codes — `dusk.rs`). `<data>/inventory.json` is only a cache of the
//! service's answer so the wardrobe still lists what you own offline.

use crate::appstate::AppState;
use serde::{Deserialize, Serialize};
use serde_json::{Map, Value};
use std::io::Read;
use std::path::{Path, PathBuf};
use std::collections::BTreeSet;
use tauri::{AppHandle, Manager, State};

/// The jars this build ships, one per game line: intermediary mappings are
/// per-version (a 1.21.x build fails to even load on 26.x) and the
/// rendering/HUD APIs the mod hooks moved between lines (post chains,
/// render states, HUD layers, screen ownership), so the mod is compiled per
/// target (`client-mod/build.gradle -Pmc=…`) and the launcher picks the one
/// matching the profile. Together they cover every release from 1.21
/// through 26.3. Keep in step with `client-mod/gradle.properties`.
pub const CLIENT_MOD_JARS: [&str; 10] = [
    "duskclient-1.21.1.jar",  // 1.21, 1.21.1
    "duskclient-1.21.3.jar",  // 1.21.2, 1.21.3
    "duskclient-1.21.4.jar",  // 1.21.4
    "duskclient-1.21.5.jar",  // 1.21.5
    "duskclient-1.21.8.jar",  // 1.21.6 – 1.21.8
    "duskclient-1.21.10.jar", // 1.21.9, 1.21.10
    "duskclient-1.21.11.jar", // 1.21.11
    "duskclient-26.1.jar",    // 26.1.x
    "duskclient-26.2.jar",    // 26.2.x
    "duskclient-26.3.jar",    // 26.3.x
];
/// Human-readable list of the game versions those jars cover.
pub const CLIENT_MOD_GAME_VERSIONS: &str = "1.21 through 26.3";

/// The bundled jar to inject into a `game_version`, or `None` when this
/// build has nothing compiled for it.
pub fn client_mod_jar_for(game_version: &str) -> Option<&'static str> {
    // a pre-release, release candidate or snapshot (1.21.11-pre1, 26.1-snapshot-1)
    // sorts below its release, outside every jar's `minecraft` range: Fabric
    // would stop the game at mod resolution
    if game_version.contains('-') {
        return None;
    }
    let mut parts = game_version.split('.');
    let major = parts.next();
    let minor = parts.next();
    let patch = parts.next().and_then(|p| p.parse::<u32>().ok()).unwrap_or(0);
    match (major, minor) {
        (Some("1"), Some("21")) => Some(match patch {
            0 | 1 => CLIENT_MOD_JARS[0],
            2 | 3 => CLIENT_MOD_JARS[1],
            4 => CLIENT_MOD_JARS[2],
            5 => CLIENT_MOD_JARS[3],
            6..=8 => CLIENT_MOD_JARS[4],
            9 | 10 => CLIENT_MOD_JARS[5],
            11 => CLIENT_MOD_JARS[6],
            _ => return None,
        }),
        (Some("26"), Some("1")) => Some(CLIENT_MOD_JARS[7]),
        (Some("26"), Some("2")) => Some(CLIENT_MOD_JARS[8]),
        (Some("26"), Some("3")) => Some(CLIENT_MOD_JARS[9]),
        _ => None,
    }
}

/// The oldest Fabric Loader DuskClient runs on. Keep in step with
/// `fabricloader` in `client-mod/src/main/resources/fabric.mod.json`.
const CLIENT_MOD_MIN_LOADER: [u32; 3] = [0, 17, 0];

/// Whether the instance's Fabric Loader can run DuskClient. A pack or an
/// imported instance may pin an older one; adding DuskClient there would stop
/// the game at mod resolution, so it's left out instead. No pin (the newest
/// stable) or one that doesn't read as a version is taken as fine.
pub fn loader_runs_client(loader_version: Option<&str>) -> bool {
    let Some(v) = loader_version else { return true };
    let mut have = [0u32; 3];
    for (slot, part) in have.iter_mut().zip(v.split(['.', '+', '-']).take(3)) {
        match part.parse() {
            Ok(n) => *slot = n,
            Err(_) => return true,
        }
    }
    have >= CLIENT_MOD_MIN_LOADER
}

/// Whether a `mods/` folder already carries one of our jars (a copy from
/// "install bundled client mod" wins over the forced one), switched on or
/// off: a copy the player disabled means they don't want DuskClient there.
pub fn client_mod_in_mods(mods_dir: &Path) -> bool {
    CLIENT_MOD_JARS
        .iter()
        .any(|j| mods_dir.join(j).exists() || mods_dir.join(format!("{j}.disabled")).exists())
}

/// Whether the player turned DuskClient off in `mods_dir`: a disabled copy
/// and no enabled one. The disabled copy also stops the injected jar.
pub fn client_mod_turned_off(mods_dir: &Path) -> bool {
    CLIENT_MOD_JARS.iter().any(|j| mods_dir.join(format!("{j}.disabled")).exists())
        && !CLIENT_MOD_JARS.iter().any(|j| mods_dir.join(j).exists())
}

/// Whether DuskClient runs in an instance on `game_version` and draws resource
/// packs' OptiFine custom skies itself (1.21.11 on). It doesn't when the
/// player turned it off in `mods_dir`, or when the instance pins a Fabric
/// Loader too old for it (the launch leaves it out).
pub fn client_draws_skies(game_version: &str, loader_version: Option<&str>, mods_dir: &Path) -> bool {
    let Some(jar) = client_mod_jar_for(game_version) else { return false };
    CLIENT_MOD_JARS[6..].contains(&jar) && loader_runs_client(loader_version) && !client_mod_turned_off(mods_dir)
}

/// Keep a visible DuskClient copy in `mods/` in step with the launcher: a
/// copy is made once and the launcher updates under it, and an instance moved
/// to another game version still holds the old line's jar, which the loader
/// can't run. The enabled copy is replaced by this build's jar for the
/// instance's version (or removed when there's none); a disabled one is left.
pub fn refresh_client_mod_copy(app: &AppHandle, data_dir: &Path, mods_dir: &Path, game_version: &str) {
    let want = client_mod_jar_for(game_version);
    for jar in CLIENT_MOD_JARS {
        let path = mods_dir.join(jar);
        if !path.is_file() {
            continue;
        }
        let Some(want) = want else {
            let _ = std::fs::remove_file(&path);
            continue;
        };
        let Some(src) = bundled_client_mod_jar(app, data_dir, want) else { continue };
        let same = jar == want && same_contents(&src, &path);
        if same {
            continue;
        }
        let dest = mods_dir.join(want);
        if std::fs::copy(&src, &dest).is_ok() && dest != path {
            let _ = std::fs::remove_file(&path);
        }
    }
}

/// Whether two files hold the same bytes, read a block at a time so a
/// mismatch stops early and neither jar is held whole in memory.
fn same_contents(a: &Path, b: &Path) -> bool {
    use std::io::Read;
    let (Ok(fa), Ok(fb)) = (std::fs::File::open(a), std::fs::File::open(b)) else { return false };
    if fa.metadata().ok().map(|m| m.len()) != fb.metadata().ok().map(|m| m.len()) {
        return false;
    }
    let (mut ra, mut rb) = (std::io::BufReader::new(fa), std::io::BufReader::new(fb));
    let (mut ba, mut bb) = (vec![0u8; 64 * 1024], vec![0u8; 64 * 1024]);
    loop {
        let Ok(n) = ra.read(&mut ba) else { return false };
        if n == 0 {
            return true;
        }
        if rb.read_exact(&mut bb[..n]).is_err() || ba[..n] != bb[..n] {
            return false;
        }
    }
}

const REGISTRY_PATH: &str = "assets/duskclient/cosmetics/registry.json";
const COSMETICS_PREFIX: &str = "assets/duskclient/cosmetics/";

/// Where a bundled DuskClient jar lives, in priority order:
/// 1. `DUSK_CLIENT_MOD_JAR` (developer override, any version),
/// 2. the Tauri resource (`resources/<jar>`, populated by the client-mod
///    Gradle build via `installToLauncher`),
/// 3. the client-mod source tree next to this crate (debug builds only, so
///    `tauri dev` works without a packaging step),
/// 4. a jar dropped into the launcher data dir by hand.
pub fn bundled_client_mod_jar(app: &AppHandle, data_dir: &Path, jar: &str) -> Option<PathBuf> {
    let mut candidates: Vec<PathBuf> = Vec::new();
    if let Some(p) = std::env::var_os("DUSK_CLIENT_MOD_JAR") {
        candidates.push(PathBuf::from(p));
    }
    if let Ok(res) = app.path().resource_dir() {
        candidates.push(res.join("resources").join(jar));
        candidates.push(res.join(jar));
    }
    if cfg!(debug_assertions) {
        let src_tauri = Path::new(env!("CARGO_MANIFEST_DIR"));
        candidates.push(src_tauri.join("resources").join(jar));
    }
    candidates.push(data_dir.join(jar));
    candidates.push(data_dir.join("bundled").join(jar));
    candidates.into_iter().find(|p| p.is_file())
}

/// Any bundled jar — the catalog inside is identical across versions, so the
/// store and wardrobe read whichever one is present.
pub fn any_bundled_client_mod_jar(app: &AppHandle, data_dir: &Path) -> Option<PathBuf> {
    CLIENT_MOD_JARS.iter().find_map(|j| bundled_client_mod_jar(app, data_dir, j))
}

// ── catalog ────────────────────────────────────────────────────────────────

/// One cape as the registry describes it. `frames` is derived by the UI from
/// the PNG (MinecraftCapes rule: height ≠ width/2 ⇒ vertical frame strip).
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CapeEntry {
    pub id: u32,
    pub name: String,
    #[serde(default)]
    pub glint: bool,
    #[serde(default)]
    pub upside_down: bool,
    /// true when `capes/<id>/ears.png` ships alongside the cape
    #[serde(default)]
    pub ears: bool,
    /// animation speed in ms per frame (100 = the MinecraftCapes default)
    #[serde(default = "default_frame_ms")]
    pub frame_ms: u32,
}

fn default_frame_ms() -> u32 {
    100
}

fn one() -> u32 {
    1
}

/// One Cosmetica-style model accessory (`accessories/<id>/model.json` +
/// `texture.png`). `offset` is Cosmetica's pixel offset, `attachment` one
/// of head|body|left_arm|right_arm|left_leg|right_leg (docs/COSMETICS.md §5).
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AccessoryEntry {
    pub id: u32,
    pub name: String,
    #[serde(default = "default_attachment")]
    pub attachment: String,
    #[serde(default)]
    pub offset: [f32; 3],
    #[serde(default)]
    pub mirrored: bool,
    #[serde(default = "one")]
    pub frames: u32,
    #[serde(default = "one")]
    pub ticks_per_frame: u32,
    #[serde(default)]
    pub flags: u32,
    /// where it was imported from (informational, e.g. `cosmetica:ufa1T`)
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub source: Option<String>,
}

fn default_attachment() -> String {
    "body".into()
}

/// `registry.json` as shipped in the jar.
#[derive(Debug, Clone, Serialize, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct Catalog {
    #[serde(default)]
    pub version: u32,
    #[serde(default)]
    pub capes: Vec<CapeEntry>,
    #[serde(default)]
    pub accessories: Vec<AccessoryEntry>,
}

fn read_jar_entry(jar: &Path, name: &str) -> Result<Vec<u8>, String> {
    let file = std::fs::File::open(jar).map_err(|e| format!("open {}: {e}", jar.display()))?;
    let mut zip = zip::ZipArchive::new(file).map_err(|e| e.to_string())?;
    let mut entry = zip
        .by_name(name)
        .map_err(|_| format!("{name} is not in the client mod jar"))?;
    let mut buf = Vec::with_capacity(entry.size() as usize);
    entry.read_to_end(&mut buf).map_err(|e| e.to_string())?;
    Ok(buf)
}

/// The catalog inside the bundled jar. An empty catalog (not an error) when
/// no jar is packaged, so the wardrobe can say so instead of breaking.
#[tauri::command(async)]
pub fn list_cosmetics(app: AppHandle, state: State<AppState>) -> Result<Catalog, String> {
    let Some(jar) = any_bundled_client_mod_jar(&app, &state.data_dir) else {
        return Ok(Catalog::default());
    };
    let bytes = read_jar_entry(&jar, REGISTRY_PATH)?;
    serde_json::from_slice(&bytes).map_err(|e| format!("registry.json: {e}"))
}

/// A cosmetic texture out of the jar as a PNG data URL. `kind` is `cape` or
/// `ears` (both under `capes/<id>/`) or `accessory` (`accessories/<id>/texture.png`).
#[tauri::command(async)]
pub fn read_cosmetic_texture(
    app: AppHandle,
    state: State<AppState>,
    kind: String,
    id: u32,
) -> Result<String, String> {
    let path = match kind.as_str() {
        "cape" => format!("capes/{id}/cape.png"),
        "ears" => format!("capes/{id}/ears.png"),
        "accessory" => format!("accessories/{id}/texture.png"),
        _ => return Err("unknown texture kind (want cape|ears|accessory)".into()),
    };
    let jar = any_bundled_client_mod_jar(&app, &state.data_dir)
        .ok_or("Bundled client mod is not packaged in this build yet.")?;
    let bytes = read_jar_entry(&jar, &format!("{COSMETICS_PREFIX}{path}"))?;
    use base64::Engine;
    let b64 = base64::engine::general_purpose::STANDARD.encode(bytes);
    Ok(format!("data:image/png;base64,{b64}"))
}

/// An accessory's Blockbench model JSON out of the jar, for the wardrobe
/// preview (the mod bakes the very same file in-game).
#[tauri::command(async)]
pub fn read_cosmetic_model(app: AppHandle, state: State<AppState>, id: u32) -> Result<Value, String> {
    let jar = any_bundled_client_mod_jar(&app, &state.data_dir)
        .ok_or("Bundled client mod is not packaged in this build yet.")?;
    let bytes = read_jar_entry(&jar, &format!("{COSMETICS_PREFIX}accessories/{id}/model.json"))?;
    serde_json::from_slice(&bytes).map_err(|e| format!("model.json: {e}"))
}

// ── loadout ────────────────────────────────────────────────────────────────

/// The loadout is the JSON object from docs/COSMETICS.md §1.3 — slot → id,
/// plus an optional `settings` object — kept as raw JSON so the launcher
/// never has to know about slots the mod adds later.
pub type Loadout = Map<String, Value>;

/// Also handed to the game as `-Ddusk.loadout`, which the mod watches so an
/// equip in the launcher shows up without relaunching.
pub fn loadout_path(data_dir: &Path) -> PathBuf {
    data_dir.join("cosmetics.json")
}

pub fn load_loadout(data_dir: &Path) -> Loadout {
    std::fs::read(loadout_path(data_dir))
        .ok()
        .and_then(|b| serde_json::from_slice::<Value>(&b).ok())
        .and_then(|v| v.as_object().cloned())
        .unwrap_or_default()
}

/// Sanity-check what the UI sends: slot values are small non-negative ints
/// (or, for multi-slots like `accessories`, arrays of them), `settings` (if
/// present) is an object. Anything else is a bug upstream.
fn validate_loadout(loadout: &Loadout) -> Result<(), String> {
    let is_id = |v: &Value| matches!(v.as_u64(), Some(n) if n <= u32::MAX as u64);
    for (slot, v) in loadout {
        // `models` is what Dusk+ wears from its own rack, by key; the game and the service own it
        if slot == "settings" || slot == "models" {
            if !v.is_object() {
                return Err(format!("loadout.{slot} must be an object"));
            }
            continue;
        }
        let ok = match v {
            Value::Array(items) => items.iter().all(is_id),
            other => is_id(other),
        };
        if !ok {
            return Err(format!("loadout slot {slot:?} must be a non-negative id (or a list of them)"));
        }
    }
    Ok(())
}

#[tauri::command(async)]
pub fn get_loadout(state: State<'_, AppState>) -> Result<Loadout, String> {
    Ok(load_loadout(&state.data_dir))
}

/// Replace the loadout wholesale (the UI sends the full object; a slot that
/// is absent is unequipped). The service is asked first — it is the
/// authority on what the account owns, and it is what other Dusk players
/// read — and only its answer is written locally.
#[tauri::command]
pub async fn set_loadout(state: State<'_, AppState>, loadout: Loadout) -> Result<Loadout, String> {
    validate_loadout(&loadout)?;
    let loadout = crate::dusk::publish_loadout(&state, &loadout).await?;
    save_loadout(&state.data_dir, &loadout)?;
    Ok(loadout)
}

pub fn save_loadout(data_dir: &Path, loadout: &Loadout) -> Result<(), String> {
    let path = loadout_path(data_dir);
    fasterlauncher_core::write_atomic(&path, &serde_json::to_vec_pretty(loadout).unwrap()).map_err(|e| e.to_string())
}

/// Merge the current loadout into an instance's `config/duskclient.json`
/// (the file the mod and the launcher share), leaving every other key the
/// mod stores there untouched. Called right before a Fabric or Forge launch.
pub fn write_loadout_to_instance(data_dir: &Path, instance_root: &Path) -> Result<(), String> {
    let cfg_dir = instance_root.join("config");
    let path = cfg_dir.join("duskclient.json");
    let mut doc = crate::client_settings::read_object(&path);
    let mut cosmetics = doc
        .get("cosmetics")
        .and_then(|v| v.as_object().cloned())
        .unwrap_or_default();
    cosmetics.insert("loadout".into(), Value::Object(load_loadout(data_dir)));
    doc.insert("cosmetics".into(), Value::Object(cosmetics));
    std::fs::create_dir_all(&cfg_dir).map_err(|e| e.to_string())?;
    fasterlauncher_core::write_atomic(&path, &serde_json::to_vec_pretty(&doc).unwrap()).map_err(|e| e.to_string())
}

// ── inventory (the store) ───────────────────────────────────────────────

/// What the account owns, by registry id — a cache of the service's answer
/// (`dusk::fetch_me` refreshes it). Equipped items are always owned.
#[derive(Debug, Clone, Serialize, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct Inventory {
    #[serde(default)]
    pub owned: Vec<u32>,
}

fn inventory_path(data_dir: &Path) -> PathBuf {
    data_dir.join("inventory.json")
}

/// The ids a loadout wears, whatever the slot (`cape: 7`, `accessories: [16]`).
fn loadout_ids(loadout: &Loadout) -> impl Iterator<Item = u32> + '_ {
    loadout.iter().filter(|(k, _)| k.as_str() != "settings" && k.as_str() != "models").flat_map(|(_, v)| match v {
        Value::Array(items) => items.iter().filter_map(Value::as_u64).collect::<Vec<_>>(),
        other => other.as_u64().into_iter().collect(),
    })
    .filter_map(|n| u32::try_from(n).ok())
}

pub fn load_inventory(data_dir: &Path) -> Inventory {
    let stored: Inventory = std::fs::read(inventory_path(data_dir))
        .ok()
        .and_then(|b| serde_json::from_slice(&b).ok())
        .unwrap_or_default();
    let mut owned: BTreeSet<u32> = stored.owned.into_iter().collect();
    owned.extend(loadout_ids(&load_loadout(data_dir)));
    Inventory { owned: owned.into_iter().collect() }
}

pub fn save_inventory(data_dir: &Path, inv: &Inventory) -> Result<(), String> {
    let path = inventory_path(data_dir);
    fasterlauncher_core::write_atomic(&path, &serde_json::to_vec_pretty(inv).unwrap()).map_err(|e| e.to_string())
}

/// The cached inventory, refreshed from the service when it can be reached
/// (offline, the cache is what you get).
#[tauri::command]
pub async fn get_inventory(state: State<'_, AppState>) -> Result<Inventory, String> {
    match crate::dusk::fetch_me(&state).await {
        Ok(me) => Ok(Inventory { owned: me.owned }),
        Err(_) => Ok(load_inventory(&state.data_dir)),
    }
}

// ── the Essential-format catalog Dusk+ wears (`models`) ────────────────────

/// One wearable from an instance's `essential/cosmetics/cosmetics/<slot>/<key>/`
/// folder — the files Dusk+ reads in game. `variants` are the look folders,
/// in the order the item's VARIANTS rule lists them.
#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct CatalogItem {
    pub slot: String,
    pub key: String,
    pub name: String,
    pub tier: String,
    pub categories: Vec<String>,
    pub variants: Vec<String>,
    pub alex: bool,
    /// slots this item can't be worn with (MUTUALLY_EXCLUSIVE rules)
    pub exclusive: Vec<String>,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ModelCatalog {
    pub instance: Option<String>,
    pub items: Vec<CatalogItem>,
}

/// The selected instance first, then the most recently played, that has the
/// catalog unpacked.
pub(crate) fn catalog_root(state: &AppState) -> Option<(String, PathBuf)> {
    let selected = state.settings.lock().unwrap().selected_profile_id.clone();
    let store = state.profiles.lock().unwrap();
    let mut profiles: Vec<_> = store.profiles.iter().collect();
    profiles.sort_by_key(|p| (Some(&p.id) != selected.as_ref(), std::cmp::Reverse(p.last_played)));
    profiles.into_iter().find_map(|p| {
        let dir = p.dirs(&state.data_dir).root.join("essential/cosmetics/cosmetics");
        dir.is_dir().then(|| (p.name.clone(), dir))
    })
}

/// `root/<parts…>`, refusing anything that would leave `root`.
fn catalog_file(root: &Path, parts: &[&str]) -> Result<PathBuf, String> {
    if parts.iter().any(|p| p.is_empty() || p.contains(['/', '\\']) || p.contains("..")) {
        return Err("bad catalog path".into());
    }
    let path = parts.iter().fold(root.to_path_buf(), |acc, p| acc.join(p));
    let canon = path.canonicalize().map_err(|e| e.to_string())?;
    let base = root.canonicalize().map_err(|e| e.to_string())?;
    if !canon.starts_with(&base) {
        return Err("bad catalog path".into());
    }
    Ok(canon)
}

fn read_json(path: &Path) -> Option<Value> {
    serde_json::from_slice(&std::fs::read(path).ok()?).ok()
}

fn catalog_item(slot: &str, key: &str, dir: &Path) -> Option<CatalogItem> {
    let geo = read_json(&dir.join(format!("{key}.geometry.steve.json")))?;
    let has_cube = geo["minecraft:geometry"][0]["bones"]
        .as_array()
        .is_some_and(|bones| bones.iter().any(|b| b["cubes"].as_array().is_some_and(|c| !c.is_empty())));
    if !has_cube {
        return None;
    }
    let meta = read_json(&dir.join(format!("{key}.cosmetic-metadata.json"))).unwrap_or(Value::Null);
    let rules = read_json(&dir.join(format!("{key}.settings.json"))).unwrap_or(Value::Null);
    let rules: Vec<&Value> = rules.as_array().map(|a| a.iter().filter(|r| r["enabled"] != false).collect()).unwrap_or_default();
    let rule = |ty: &'static str| rules.iter().filter(move |r| r["type"] == ty).copied();

    let mut variants: Vec<String> = std::fs::read_dir(dir.join("variants"))
        .map(|rd| rd.flatten().filter(|e| e.path().join("texture.png").is_file()).filter_map(|e| e.file_name().into_string().ok()).collect())
        .unwrap_or_default();
    if variants.is_empty() && !dir.join(format!("{key}.texture.png")).is_file() {
        return None;
    }
    let order: Vec<String> = rule("VARIANTS")
        .flat_map(|r| r["data"]["variants"].as_array().cloned().unwrap_or_default())
        .filter_map(|v| v["name"].as_str().map(str::to_owned))
        .collect();
    variants.sort_by_key(|v| (order.iter().position(|o| o == v).unwrap_or(usize::MAX), v.clone()));

    Some(CatalogItem {
        slot: slot.to_owned(),
        key: key.to_owned(),
        name: meta["display_name"]["en_us"].as_str().unwrap_or(key).to_owned(),
        tier: meta["tier"].as_str().unwrap_or("COMMON").to_owned(),
        categories: meta["categories"].as_object().map(|m| m.keys().cloned().collect()).unwrap_or_default(),
        variants,
        alex: dir.join(format!("{key}.geometry.alex.json")).is_file(),
        exclusive: rule("MUTUALLY_EXCLUSIVE")
            .flat_map(|r| r["data"]["slots"].as_array().cloned().unwrap_or_default())
            .filter_map(|s| s.as_str().map(str::to_owned))
            .collect(),
    })
}

/// Everything Dusk+ can wear, read from the first instance that has the
/// catalog. Items with no cubes and the `icon` slot are left out, as in game.
#[tauri::command(async)]
pub fn list_catalog(state: State<'_, AppState>) -> Result<ModelCatalog, String> {
    let Some((instance, root)) = catalog_root(&state) else {
        return Ok(ModelCatalog { instance: None, items: vec![] });
    };
    let mut items = Vec::new();
    for slot in std::fs::read_dir(&root).map_err(|e| e.to_string())?.flatten() {
        let Ok(slot_name) = slot.file_name().into_string() else { continue };
        if slot_name == "icon" || !slot.path().is_dir() {
            continue;
        }
        for item in std::fs::read_dir(slot.path()).into_iter().flatten().flatten() {
            if let Ok(key) = item.file_name().into_string() {
                items.extend(catalog_item(&slot_name, &key, &item.path()));
            }
        }
    }
    items.sort_by(|a, b| (&a.slot, &a.name).cmp(&(&b.slot, &b.name)));
    Ok(ModelCatalog { instance: Some(instance), items })
}

/// An item's Bedrock geometry (`alex` falls back to steve when there is none).
#[tauri::command(async)]
pub fn read_catalog_geometry(state: State<'_, AppState>, slot: String, key: String, alex: bool) -> Result<Value, String> {
    let (_, root) = catalog_root(&state).ok_or("no instance has the catalog")?;
    let alex_file = format!("{key}.geometry.alex.json");
    let steve_file = format!("{key}.geometry.steve.json");
    let path = if alex { catalog_file(&root, &[&slot, &key, &alex_file]).ok() } else { None };
    let path = match path {
        Some(p) => p,
        None => catalog_file(&root, &[&slot, &key, &steve_file])?,
    };
    read_json(&path).ok_or_else(|| "unreadable geometry".into())
}

/// A look's texture as a PNG data URL (no `variant`: the item's single texture).
#[tauri::command(async)]
pub fn read_catalog_texture(state: State<'_, AppState>, slot: String, key: String, variant: Option<String>) -> Result<String, String> {
    use base64::Engine;
    let (_, root) = catalog_root(&state).ok_or("no instance has the catalog")?;
    let single = format!("{key}.texture.png");
    let path = match &variant {
        Some(v) => catalog_file(&root, &[&slot, &key, "variants", v, "texture.png"])?,
        None => catalog_file(&root, &[&slot, &key, &single])?,
    };
    let bytes = std::fs::read(path).map_err(|e| e.to_string())?;
    Ok(format!("data:image/png;base64,{}", base64::engine::general_purpose::STANDARD.encode(bytes)))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn duskclient_stays_out_of_loaders_too_old_for_it() {
        assert!(loader_runs_client(None));
        assert!(loader_runs_client(Some("0.17.0")) && loader_runs_client(Some("0.18.1")) && loader_runs_client(Some("1.0.0")));
        assert!(!loader_runs_client(Some("0.16.14")) && !loader_runs_client(Some("0.15.11")));
        assert!(loader_runs_client(Some("0.17.2+build.7")));
        assert!(loader_runs_client(Some("weird")));
    }

    #[test]
    fn jar_follows_the_game_line() {
        assert_eq!(client_mod_jar_for("1.21"), Some("duskclient-1.21.1.jar"));
        assert_eq!(client_mod_jar_for("1.21.1"), Some("duskclient-1.21.1.jar"));
        assert_eq!(client_mod_jar_for("1.21.2"), Some("duskclient-1.21.3.jar"));
        assert_eq!(client_mod_jar_for("1.21.3"), Some("duskclient-1.21.3.jar"));
        assert_eq!(client_mod_jar_for("1.21.4"), Some("duskclient-1.21.4.jar"));
        assert_eq!(client_mod_jar_for("1.21.5"), Some("duskclient-1.21.5.jar"));
        assert_eq!(client_mod_jar_for("1.21.6"), Some("duskclient-1.21.8.jar"));
        assert_eq!(client_mod_jar_for("1.21.7"), Some("duskclient-1.21.8.jar"));
        assert_eq!(client_mod_jar_for("1.21.8"), Some("duskclient-1.21.8.jar"));
        assert_eq!(client_mod_jar_for("1.21.9"), Some("duskclient-1.21.10.jar"));
        assert_eq!(client_mod_jar_for("1.21.10"), Some("duskclient-1.21.10.jar"));
        assert_eq!(client_mod_jar_for("1.21.11"), Some("duskclient-1.21.11.jar"));
        assert_eq!(client_mod_jar_for("1.21.12"), None);
        assert_eq!(client_mod_jar_for("26.2"), Some("duskclient-26.2.jar"));
        assert_eq!(client_mod_jar_for("26.2.1"), Some("duskclient-26.2.jar"));
        assert_eq!(client_mod_jar_for("26.1"), Some("duskclient-26.1.jar"));
        assert_eq!(client_mod_jar_for("26.1.2"), Some("duskclient-26.1.jar"));
        assert_eq!(client_mod_jar_for("26.3"), Some("duskclient-26.3.jar"));
        assert_eq!(client_mod_jar_for("26.3.1"), Some("duskclient-26.3.jar"));
        assert_eq!(client_mod_jar_for("26.4"), None);
        assert_eq!(client_mod_jar_for("1.20.1"), None);
        assert_eq!(client_mod_jar_for("1.8.9"), None);
        // below their release, so outside the jar's range
        assert_eq!(client_mod_jar_for("1.21.11-pre1"), None);
        assert_eq!(client_mod_jar_for("1.21-rc1"), None);
        assert_eq!(client_mod_jar_for("26.1-snapshot-1"), None);
    }

    #[test]
    fn the_client_draws_skies_from_1_21_11_unless_turned_off() {
        let tmp = std::env::temp_dir().join(format!("dusk-skies-{}", std::process::id()));
        std::fs::create_dir_all(&tmp).unwrap();
        assert!(!client_draws_skies("1.21.10", None, &tmp));
        assert!(client_draws_skies("1.21.11", None, &tmp) && client_draws_skies("26.3", Some("0.19.5"), &tmp));
        assert!(!client_draws_skies("26.4", None, &tmp));
        assert!(!client_draws_skies("1.21.11", Some("0.16.14"), &tmp));
        std::fs::write(tmp.join("duskclient-1.21.11.jar.disabled"), b"x").unwrap();
        assert!(!client_draws_skies("1.21.11", None, &tmp));
        // an enabled copy beside a stale disabled one still runs
        std::fs::write(tmp.join("duskclient-26.3.jar"), b"x").unwrap();
        assert!(client_draws_skies("26.3", None, &tmp));
        let _ = std::fs::remove_dir_all(&tmp);
    }

    #[test]
    fn same_contents_compares_bytes() {
        let dir = std::env::temp_dir().join(format!("dusk-same-{}", std::process::id()));
        std::fs::create_dir_all(&dir).unwrap();
        let big: Vec<u8> = (0..200_000u32).map(|i| (i % 251) as u8).collect();
        let mut other = big.clone();
        other[150_000] ^= 1;
        let (a, b, c, d) = (dir.join("a"), dir.join("b"), dir.join("c"), dir.join("d"));
        std::fs::write(&a, &big).unwrap();
        std::fs::write(&b, &big).unwrap();
        std::fs::write(&c, &other).unwrap();
        std::fs::write(&d, &big[..1000]).unwrap();
        assert!(same_contents(&a, &b));
        assert!(!same_contents(&a, &c));
        assert!(!same_contents(&a, &d));
        assert!(!same_contents(&a, &dir.join("missing")));
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn loadout_validation() {
        let mut ok = Loadout::new();
        ok.insert("cape".into(), Value::from(7));
        ok.insert("settings".into(), Value::Object(Map::new()));
        ok.insert("accessories".into(), Value::Array(vec![Value::from(16), Value::from(2)]));
        assert!(validate_loadout(&ok).is_ok());

        let mut bad = Loadout::new();
        bad.insert("accessories".into(), Value::Array(vec![Value::from("x")]));
        assert!(validate_loadout(&bad).is_err());

        let mut bad = Loadout::new();
        bad.insert("cape".into(), Value::from("seven"));
        assert!(validate_loadout(&bad).is_err());
        let mut bad = Loadout::new();
        bad.insert("cape".into(), Value::from(-1));
        assert!(validate_loadout(&bad).is_err());
    }

    #[test]
    fn inventory_always_contains_the_worn_ids() {
        let tmp = std::env::temp_dir().join(format!("dusk-inventory-{}", std::process::id()));
        std::fs::create_dir_all(&tmp).unwrap();
        std::fs::write(tmp.join("cosmetics.json"), r#"{"cape":5,"accessories":[16,12],"settings":{}}"#).unwrap();
        std::fs::write(tmp.join("inventory.json"), r#"{"owned":[12,3]}"#).unwrap();
        assert_eq!(load_inventory(&tmp).owned, vec![3, 5, 12, 16]);
        let _ = std::fs::remove_dir_all(&tmp);
    }

    #[test]
    fn instance_config_merge_keeps_other_keys() {
        let tmp = std::env::temp_dir().join(format!("dusk-cosmetics-{}", std::process::id()));
        let data = tmp.join("data");
        let inst = tmp.join("inst");
        std::fs::create_dir_all(inst.join("config")).unwrap();
        std::fs::create_dir_all(&data).unwrap();
        std::fs::write(
            inst.join("config/duskclient.json"),
            r#"{"backgroundPath":"/x.png","cosmetics":{"showOthers":false}}"#,
        )
        .unwrap();
        std::fs::write(data.join("cosmetics.json"), r#"{"cape":3}"#).unwrap();

        write_loadout_to_instance(&data, &inst).unwrap();
        let doc: Value =
            serde_json::from_slice(&std::fs::read(inst.join("config/duskclient.json")).unwrap()).unwrap();
        assert_eq!(doc["backgroundPath"], "/x.png");
        assert_eq!(doc["cosmetics"]["showOthers"], false);
        assert_eq!(doc["cosmetics"]["loadout"]["cape"], 3);
        let _ = std::fs::remove_dir_all(&tmp);
    }

    #[test]
    fn catalog_paths_stay_inside_the_catalog() {
        let tmp = std::env::temp_dir().join(format!("dusk-catalog-{}", std::process::id()));
        std::fs::create_dir_all(tmp.join("root/hat/cap")).unwrap();
        std::fs::write(tmp.join("root/hat/cap/cap.texture.png"), b"x").unwrap();
        std::fs::write(tmp.join("secret.png"), b"x").unwrap();
        let root = tmp.join("root");
        assert!(catalog_file(&root, &["hat", "cap", "cap.texture.png"]).is_ok());
        assert!(catalog_file(&root, &["..", "secret.png"]).is_err());
        assert!(catalog_file(&root, &["hat/../..", "secret.png"]).is_err());
        assert!(catalog_file(&root, &["", "secret.png"]).is_err());
        let _ = std::fs::remove_dir_all(&tmp);
    }
}

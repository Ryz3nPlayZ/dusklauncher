//! The 1.8.9 Ornithe instance: Fabric Loader on Ornithe (see `ornithe.rs` in
//! core), DuskClient's Ornithe build (client-mod-ornithe), Dusk+ on top when
//! it's turned on, and a performance set from Modrinth (plus Starlight from
//! GitHub). The mods are fetched by pinned version id when the instance is
//! made. DuskClient ships
//! with the launcher and goes in at launch, like on Fabric (`dusk_client_jar`).

use crate::appstate::AppState;
use crate::commands::{dto, new_profile, ProfileDto};
use fasterlauncher_core::{download, ornithe, profile::Loader};
use serde::Serialize;
use std::path::{Path, PathBuf};
use tauri::{AppHandle, Manager, State};

/// DuskClient's 1.8.9 Ornithe build, a Tauri resource like the Fabric jars.
pub const DUSK_JAR: &str = "duskclient-1.8.9-ornithe.jar";

/// The DuskClient jar an Ornithe launch hands the loader through
/// `-Dfabric.addMods`, so nothing is copied into the instance. None when the
/// instance has its own copy in mods/ (it would load twice), when the player
/// turned that copy off, or when this launcher build has no jar.
pub fn dusk_client_jar(app: &AppHandle, data_dir: &Path, mods_dir: &Path) -> Option<PathBuf> {
    if mods_dir.join(format!("{DUSK_JAR}.disabled")).exists()
        || crate::mods::fabric_mod_ids(mods_dir).contains("duskclient")
    {
        return None;
    }
    let mut candidates = Vec::new();
    if let Ok(res) = app.path().resource_dir() {
        candidates.push(res.join("resources").join(DUSK_JAR));
        candidates.push(res.join(DUSK_JAR));
    }
    if cfg!(debug_assertions) {
        candidates.push(Path::new(env!("CARGO_MANIFEST_DIR")).join("resources").join(DUSK_JAR));
    }
    candidates.push(data_dir.join(DUSK_JAR));
    candidates.into_iter().find(|p| p.is_file())
}

/// What goes in mods/, by Modrinth version id. The first two are needed for
/// the game to start at all: Pylon stands in for LWJGL 2, and the Ornithe
/// Standard Libraries are what the others build on.
/// - Pylon 0.3.0 (LGPL-3.0): LWJGL 3 and SDL 3 under the LWJGL 2 API, with
///   Apple silicon natives and raw mouse input.
/// - Ornithe Standard Libraries 0.26.3 (Apache-2.0).
/// - Argentum 1.1.0: the Celeritas renderer, entity and particle culling,
///   faster fonts and clouds, a video settings menu. All rights reserved, so
///   it is only ever downloaded.
/// - Sarcio 1.2.0 (LGPL-3.0): memory leak fixes, fewer allocations, vanilla
///   bug fixes.
/// - Slipstream 0.1.0 (MIT): smoother frame presentation on macOS.
/// - Async Logger 2.2.3 (LGPL-3.0): logging off the game thread.
/// - Legacy Dynamic FPS 1.0.0 (MIT): lower frame rate and volume while the
///   window is in the background.
const MODS: [(&str, &str); 7] = [
    ("Pylon", "pnIcE2ML"),
    ("Ornithe Standard Libraries", "rbQO9s4r"),
    ("Argentum", "A9Knvoc8"),
    ("Sarcio", "9ORhjcez"),
    ("Slipstream", "7yvc7d4F"),
    ("Async Logger", "LQj9vOzN"),
    ("Dynamic FPS", "DpiAzkoT"),
];

/// Added to the set later, for more FPS, as (name, Modrinth version id,
/// fabric mod id). An instance made before them gets them once, at its next
/// launch (`top_up`).
/// - Polydium 1.4.23 (PolyForm Shield 1.0.0): HUD caching, tick and entity
///   culling, a precise frame limiter, fewer GL state changes. Downloaded
///   only.
/// - Argentum Extras 1.1.0 and Cera 1.1.0: more Argentum render work. No
///   licence given, so downloaded only.
const MODS_2: [(&str, &str, &str); 3] = [
    ("Polydium", "L699SZnJ", "polydium"),
    ("Argentum Extras", "CRLbcslU", "argentum-extras"),
    ("Cera", "lrgHqAdX", "cera"),
];

/// Starlight 1.0.0 (GPL-3.0), the faster lighting engine, isn't on Modrinth:
/// it comes from its GitHub release, pinned by hash.
const STARLIGHT_URL: &str =
    "https://github.com/Polyfrost/Legacy-Starlight/releases/download/v1.0.0/starlight-1.0.0%2B1.8.9.jar";
const STARLIGHT_FILE: &str = "starlight-1.0.0+1.8.9.jar";
const STARLIGHT_SHA1: &str = "c7fd8bb036da497bc07099fcad0d05f27acae611";
const STARLIGHT_SIZE: u64 = 74_238;

/// Written in the instance once it has the second set, so a mod the player
/// takes out later isn't put back.
const STACK_MARK: &str = ".dusk/ornithe-stack-2";

async fn add_starlight(state: &AppState, mods_dir: &Path) -> Result<(), String> {
    let dl = download::Download {
        url: STARLIGHT_URL.into(),
        dest: mods_dir.join(STARLIGHT_FILE),
        sha1: Some(STARLIGHT_SHA1.into()),
        size: Some(STARLIGHT_SIZE),
    };
    download::download_one(&state.client, &dl).await.map_err(|e| e.to_string())
}

/// Add the second set, skipping what's already in mods/. Returns the names
/// that couldn't be downloaded; the mark is only written when none failed.
async fn add_second_set(app: &AppHandle, state: &State<'_, AppState>, id: &str, root: &Path) -> Vec<&'static str> {
    let mods_dir = root.join("mods");
    let have = {
        let dir = mods_dir.clone();
        tokio::task::spawn_blocking(move || crate::mods::fabric_mod_ids(&dir)).await.unwrap_or_default()
    };
    let mut missing = Vec::new();
    for (mod_name, version, mod_id) in MODS_2 {
        if have.contains(mod_id) {
            continue;
        }
        if let Err(e) = crate::hypixel::add_modrinth(app, state, id, version, true).await {
            tracing::warn!("{mod_name} wasn't added: {e}");
            missing.push(mod_name);
        }
    }
    if !have.contains("starlight") {
        if let Err(e) = add_starlight(state, &mods_dir).await {
            tracing::warn!("Starlight wasn't added: {e}");
            missing.push("Starlight");
        }
    }
    if missing.is_empty() {
        let mark = root.join(STACK_MARK);
        if let Some(dir) = mark.parent() {
            let _ = std::fs::create_dir_all(dir);
        }
        let _ = std::fs::write(&mark, "");
    }
    missing
}

/// Before an Ornithe launch: an instance made before the second set gets it,
/// once. A download that falls through is tried again next launch and never
/// stops this one.
pub async fn top_up(app: &AppHandle, state: &State<'_, AppState>, id: &str, root: &Path) {
    if root.join(STACK_MARK).exists() {
        return;
    }
    // offline, a slow fail per mod mustn't hold PLAY up for long
    match tokio::time::timeout(std::time::Duration::from_secs(20), add_second_set(app, state, id, root)).await {
        Ok(missing) if missing.is_empty() => {}
        Ok(missing) => tracing::warn!("Ornithe top-up left out {}", missing.join(", ")),
        Err(_) => tracing::warn!("Ornithe top-up timed out"),
    }
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct OrnitheInstance {
    profile: ProfileDto,
    /// what didn't make it in, for the player to know about
    note: Option<String>,
}

/// Make the instance. It exists once this returns, even when a download after
/// saving it fell through: `note` says which.
#[tauri::command]
pub async fn create_ornithe_instance(
    app: AppHandle,
    state: State<'_, AppState>,
    name: String,
    copy_from: Option<String>,
) -> Result<OrnitheInstance, String> {
    let settings_from = copy_from.as_deref().map(|id| crate::servers::profile_root(&state, id)).transpose()?;

    let name = Some(name.trim().to_string()).filter(|n| !n.is_empty()).unwrap_or_else(|| "1.8.9 Ornithe".into());
    let mut profile = new_profile(&state, name, ornithe::GAME_VERSION.into(), Loader::Ornithe, None);
    profile.loader_version = Some(ornithe::LOADER_VERSION.into());
    let (id, root) = (profile.id.clone(), profile.dirs(&state.data_dir).root);
    {
        let mut store = state.profiles.lock().unwrap();
        store.profiles.push(profile);
        state.save_profiles(&store);
    }

    let mut notes = Vec::new();
    if let Some(from) = &settings_from {
        if let Err(e) = crate::carry::copy_options_to_1_8_9(from, &root) {
            notes.push(format!("Your settings weren't copied: {e}"));
        }
        if let Err(e) = crate::hypixel::copy_dusk_config(from, &root) {
            notes.push(format!("Your Dusk layout wasn't copied: {e}"));
        }
    }
    let mut missing = Vec::new();
    for (mod_name, version) in MODS {
        if let Err(e) = crate::hypixel::add_modrinth(&app, &state, &id, version, true).await {
            tracing::warn!("{mod_name} wasn't added: {e}");
            missing.push(mod_name);
        }
    }
    if !missing.is_empty() {
        notes.push(format!("{} couldn't be downloaded. You can add it later from the Mods tab.", missing.join(", ")));
    }
    let later = add_second_set(&app, &state, &id, &root).await;
    if !later.is_empty() {
        notes.push(format!("{} couldn't be downloaded yet. The launcher tries again when you play.", later.join(", ")));
    }

    let store = state.profiles.lock().unwrap();
    let profile = store.profiles.iter().find(|p| p.id == id).ok_or("profile not found")?;
    Ok(OrnitheInstance { profile: dto(profile, &state.data_dir), note: (!notes.is_empty()).then(|| notes.join(" ")) })
}

//! The 1.8.9 Ornithe instance: Fabric Loader on Ornithe (see `ornithe.rs` in
//! core), Dusk+ on top when it's turned on, and a performance set from
//! Modrinth. Every mod is fetched from Modrinth by pinned version id when the
//! instance is made; none ships with the launcher.

use crate::appstate::AppState;
use crate::commands::{dto, new_profile, ProfileDto};
use fasterlauncher_core::{ornithe, profile::Loader};
use serde::Serialize;
use tauri::{AppHandle, State};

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

    let store = state.profiles.lock().unwrap();
    let profile = store.profiles.iter().find(|p| p.id == id).ok_or("profile not found")?;
    Ok(OrnitheInstance { profile: dto(profile, &state.data_dir), note: (!notes.is_empty()).then(|| notes.join(" ")) })
}

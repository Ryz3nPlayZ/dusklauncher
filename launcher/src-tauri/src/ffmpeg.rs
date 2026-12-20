//! An ffmpeg that starts, for the game's recorder and clips.
//!
//! Homebrew's ffmpeg can be left linking a library a later upgrade replaced
//! (dyld "Library not loaded"), and every recording then dies at once. The
//! launcher tries the ffmpegs on this computer, and when none starts it fetches
//! the pinned static build the in-game exporter also uses, then hands the one
//! that works to the game as `-Ddusk.ffmpeg`.

use crate::appstate::AppState;
use sha2::{Digest, Sha256};
use std::io::Read;
use std::path::{Path, PathBuf};
use std::time::Duration;

const VERSION: &str = "6.1.1";
const BASE: &str = "https://github.com/eugeneware/ffmpeg-static/releases/download/b6.1.1/";

/// The release asset and the SHA-256 of its .gz, per computer. Same builds as the in-game fetcher.
fn build() -> Option<(&'static str, &'static str)> {
    match (std::env::consts::OS, std::env::consts::ARCH) {
        ("macos", "aarch64") => Some(("ffmpeg-darwin-arm64.gz", "8923876afa8db5585022d7860ec7e589af192f441c56793971276d450ed3bbfa")),
        ("macos", "x86_64") => Some(("ffmpeg-darwin-x64.gz", "929b375c1182d956c51f7ac25e0b2b0411fb01f6f407aa15c9758efeb4242106")),
        ("windows", _) => Some(("ffmpeg-win32-x64.gz", "8883a3dffbd0a16cf4ef95206ea05283f78908dbfb118f73c83f4951dcc06d77")),
        ("linux", "x86_64") => Some(("ffmpeg-linux-x64.gz", "bfe8a8fc511530457b528c48d77b5737527b504a3797a9bc4866aeca69c2dffa")),
        ("linux", "aarch64") => Some(("ffmpeg-linux-arm64.gz", "754a678672298bc68156adff58aa7385a592c2b30b1d0ae8750c45c915c4bac0")),
        _ => None,
    }
}

fn exe_name() -> &'static str {
    if cfg!(windows) { "ffmpeg.exe" } else { "ffmpeg" }
}

/// True when `exe -version` runs and exits cleanly.
async fn works(exe: &Path) -> bool {
    let mut cmd = tokio::process::Command::new(exe);
    cmd.arg("-version").stdin(std::process::Stdio::null()).stdout(std::process::Stdio::null()).stderr(std::process::Stdio::null()).kill_on_drop(true);
    #[cfg(windows)]
    cmd.creation_flags(0x0800_0000);
    match tokio::time::timeout(Duration::from_secs(8), cmd.status()).await {
        Ok(Ok(s)) => s.success(),
        _ => false,
    }
}

/// The ffmpeg the game should use, or None when there is none to offer (it then looks on its own).
pub async fn ensure(state: &AppState) -> Option<PathBuf> {
    let name = exe_name();
    let mut dirs: Vec<PathBuf> = std::env::var_os("PATH").map(|p| std::env::split_paths(&p).collect()).unwrap_or_default();
    // a launcher started from the dock doesn't get the shell's PATH
    dirs.extend(["/opt/homebrew/bin", "/usr/local/bin", "/usr/bin"].map(PathBuf::from));
    let fetched = state.data_dir.join("tools").join(format!("ffmpeg-{VERSION}")).join(name);
    let mut tried = std::collections::HashSet::new();
    for exe in dirs.iter().map(|d| d.join(name)).chain(std::iter::once(fetched.clone())) {
        if exe.is_file() && tried.insert(exe.clone()) && works(&exe).await {
            return Some(exe);
        }
    }
    let (asset, sha) = build()?;
    let got = fetch(&state.client, asset, sha, &fetched).await;
    match got {
        Ok(()) if works(&fetched).await => Some(fetched),
        Ok(()) => {
            tracing::warn!("the fetched ffmpeg does not start either");
            None
        }
        Err(e) => {
            tracing::warn!("could not fetch ffmpeg: {e}");
            None
        }
    }
}

async fn fetch(client: &reqwest::Client, asset: &str, sha: &str, dest: &Path) -> Result<(), String> {
    let res = client.get(format!("{BASE}{asset}")).send().await.map_err(|e| e.to_string())?;
    if !res.status().is_success() {
        return Err(format!("the server answered {}", res.status()));
    }
    let bytes = res.bytes().await.map_err(|e| e.to_string())?;
    if hex::encode(Sha256::digest(&bytes)) != sha {
        return Err("checksum mismatch".into());
    }
    let dest = dest.to_path_buf();
    tokio::task::spawn_blocking(move || {
        let mut out = Vec::new();
        flate2::read::GzDecoder::new(&bytes[..]).read_to_end(&mut out).map_err(|e| e.to_string())?;
        let dir = dest.parent().ok_or("no folder")?;
        std::fs::create_dir_all(dir).map_err(|e| e.to_string())?;
        // written beside it and renamed, so a cut-off write is never taken for the whole file
        let part = dest.with_extension("part");
        std::fs::write(&part, out).map_err(|e| e.to_string())?;
        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            std::fs::set_permissions(&part, std::fs::Permissions::from_mode(0o755)).map_err(|e| e.to_string())?;
        }
        std::fs::rename(&part, &dest).map_err(|e| e.to_string())
    })
    .await
    .map_err(|e| e.to_string())?
}

//! The model catalog: Bedrock-geometry cosmetics and emotes, served as one archive.
//!
//! Dusk's own capes and accessories ship inside the client mod (docs/COSMETICS.md §2). A model
//! catalog is too big for that, and is not Dusk's art to ship, so the server reads it from a
//! folder next to it at start (`DUSK_MODELS`, `models/` by default) instead of compiling it in:
//! a checkout without the folder builds and runs exactly as before.
//!
//! The folder holds what the packing tool wrote, `manifest.json` and `models.zip`, and the
//! manifest names the archive's SHA-256.
//!
//! * `GET /v1/catalog/models` is the manifest: what there is, for a client or the launcher.
//! * `GET /v1/catalog/models/{version}` is the archive, cacheable for good: its name is its hash.
//! * A loadout may carry `models`, the cosmetic worn in each slot by key and the look picked for
//!   each, the way the game's own equip file writes it:
//!   `{"HAT": "COWBOY_HAT", "variant:COWBOY_HAT": "Black"}`.
//! * Everything in the catalog is free, unless the manifest gives an item an `id` and a `price`:
//!   then it is bought with coins like any other item, and has to be owned to be worn.

use std::collections::{BTreeSet, HashMap};
use std::path::Path;

use axum::body::{Body, Bytes};
use axum::extract::{Path as AxumPath, State};
use axum::http::{header, HeaderMap, StatusCode};
use axum::response::{IntoResponse, Response};
use axum::Json;
use serde_json::{Map, Value};
use sha2::{Digest, Sha256};

use crate::{bad, ApiError, Shared};

const MANIFEST: &str = "manifest.json";
const ARCHIVE: &str = "models.zip";
/// how many entries a loadout's `models` may have: a slot each, and a look for each of those
const MAX_MODEL_ENTRIES: usize = 64;
const LOOK_PREFIX: &str = "variant:";

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
enum Kind {
    Cosmetic,
    Emote,
}

struct Item {
    kind: Kind,
    /// the slot folder a cosmetic sits in, upper-case (`HAT`); an emote has none
    slot: Option<String>,
    /// the looks a cosmetic has, as the game names them
    looks: Vec<String>,
    /// the id it is bought and owned under, when it has a price
    id: Option<u32>,
    price: Option<u64>,
}

pub struct ModelCatalog {
    version: String,
    manifest: Value,
    /// every item by key, upper-case as a loadout writes it
    items: HashMap<String, Item>,
    archive: Option<Bytes>,
}

impl ModelCatalog {
    /// Reads the folder. A folder that is missing, unreadable or does not agree with itself is
    /// no catalog: it is logged and left out, and nothing else about the service changes.
    pub fn load(dir: impl AsRef<Path>) -> ModelCatalog {
        Self::read(dir.as_ref())
            .inspect_err(|what| tracing::warn!("no model catalog: {what}"))
            .unwrap_or_else(|_| ModelCatalog::none())
    }

    fn none() -> ModelCatalog {
        ModelCatalog { version: String::new(), manifest: Value::Object(Map::new()), items: HashMap::new(), archive: None }
    }

    fn read(dir: &Path) -> Result<ModelCatalog, String> {
        if !dir.is_dir() {
            return Err(format!("no folder at {}", dir.display()));
        }
        let manifest: Value = serde_json::from_slice(&std::fs::read(dir.join(MANIFEST)).map_err(|e| format!("{MANIFEST}: {e}"))?)
            .map_err(|e| format!("{MANIFEST} is not JSON: {e}"))?;
        let listed = manifest.get("items").and_then(Value::as_array).ok_or("the manifest lists no items")?;
        let items = read_items(listed)?;
        let version = manifest.get("version").and_then(Value::as_str).ok_or("the manifest names no version")?.to_string();
        if version.is_empty() || !version.chars().all(|c| c.is_ascii_alphanumeric() || c == '-' || c == '_') {
            return Err("the manifest's version is not a plain word".into());
        }
        let sha = manifest.get("sha256").and_then(Value::as_str).ok_or("the manifest names no sha256")?;
        let archive = std::fs::read(dir.join(ARCHIVE)).map_err(|e| format!("{ARCHIVE}: {e}"))?;
        if !hex::encode(Sha256::digest(&archive)).eq_ignore_ascii_case(sha) {
            return Err(format!("{ARCHIVE} is not the file the manifest's sha256 names"));
        }
        tracing::info!("model catalog {version}: {} item(s), {} bytes of archive", items.len(), archive.len());
        Ok(ModelCatalog { version, manifest, items, archive: Some(Bytes::from(archive)) })
    }

    pub fn is_empty(&self) -> bool {
        self.archive.is_none()
    }

    #[allow(dead_code)] // a manifest-size probe for logs and tests
    pub fn len(&self) -> usize {
        self.items.len()
    }

    /// the items that cost coins, as the service's own catalog lists them: (id, name, price)
    pub fn priced(&self) -> Vec<(u32, &str, u64)> {
        self.manifest
            .get("items")
            .and_then(Value::as_array)
            .into_iter()
            .flatten()
            .filter_map(|item| {
                let id = u32::try_from(item.get("id")?.as_u64()?).ok()?;
                let price = item.get("price")?.as_u64()?;
                Some((id, item.get("name")?.as_str()?, price))
            })
            .collect()
    }
}

fn read_items(listed: &[Value]) -> Result<HashMap<String, Item>, String> {
    let mut items = HashMap::new();
    for entry in listed {
        let key = entry.get("key").and_then(Value::as_str).filter(|k| !k.is_empty()).ok_or("an item has no key")?.to_uppercase();
        let kind = match entry.get("kind").and_then(Value::as_str) {
            Some("cosmetic") => Kind::Cosmetic,
            Some("emote") => Kind::Emote,
            _ => return Err(format!("{key}: an item is a cosmetic or an emote")),
        };
        let slot = match (kind, entry.get("slot").and_then(Value::as_str)) {
            (Kind::Cosmetic, Some(slot)) if !slot.is_empty() => Some(slot.to_uppercase()),
            (Kind::Cosmetic, _) => return Err(format!("{key}: a cosmetic names no slot")),
            (Kind::Emote, _) => None,
        };
        let looks = entry
            .get("looks")
            .and_then(Value::as_array)
            .map(|looks| looks.iter().map(|look| look.as_str().unwrap_or_default().to_string()).filter(|look| !look.is_empty()).collect())
            .unwrap_or_default();
        let id = entry.get("id").and_then(Value::as_u64).and_then(|n| u32::try_from(n).ok());
        let price = entry.get("price").and_then(Value::as_u64);
        if price.is_some_and(|p| p > 0) && id.is_none() {
            return Err(format!("{key}: an item with a price needs an id to be owned under"));
        }
        if items.insert(key.clone(), Item { kind, slot, looks, id, price }).is_some() {
            return Err(format!("{key}: two items have this key"));
        }
    }
    Ok(items)
}

/// `GET /v1/catalog/models`: the manifest, or nothing at all for a client that has this version.
pub async fn get_manifest(State(app): State<Shared>, headers: HeaderMap) -> Result<Response, ApiError> {
    if app.models.is_empty() {
        return Err(ApiError(StatusCode::NOT_FOUND, "no model catalog".into()));
    }
    let etag = format!("\"{}\"", app.models.version);
    if matches_etag(&headers, &etag) {
        return Ok(StatusCode::NOT_MODIFIED.into_response());
    }
    Ok((
        StatusCode::OK,
        [(header::CONTENT_TYPE, "application/json".to_string()), (header::ETAG, etag), (header::CACHE_CONTROL, "no-cache".to_string())],
        Json(app.models.manifest.clone()),
    )
        .into_response())
}

/// `GET /v1/catalog/models/{version}`: the archive, by the name its manifest gives it.
pub async fn get_archive(State(app): State<Shared>, AxumPath(version): AxumPath<String>) -> Result<Response, ApiError> {
    if app.models.is_empty() {
        return Err(ApiError(StatusCode::NOT_FOUND, "no model catalog".into()));
    }
    if version != app.models.version {
        return Err(ApiError(StatusCode::NOT_FOUND, "no such model catalog version".into()));
    }
    Ok((
        StatusCode::OK,
        [
            (header::CONTENT_TYPE, "application/zip".to_string()),
            (header::CACHE_CONTROL, "public, max-age=31536000, immutable".to_string()),
            (header::ETAG, format!("\"{}\"", app.models.version)),
        ],
        Body::from(app.models.archive.clone().expect("is_empty checked above")),
    )
        .into_response())
}

fn matches_etag(headers: &HeaderMap, etag: &str) -> bool {
    headers
        .get(header::IF_NONE_MATCH)
        .and_then(|v| v.to_str().ok())
        .is_some_and(|asked| asked.split(',').any(|candidate| candidate.trim() == etag))
}

impl ModelCatalog {
    /// Checks the `models` of a loadout about to be saved: a slot wears one cosmetic of that
    /// slot, a look is one the cosmetic has, and an item with a price is owned.
    pub(crate) fn check_loadout(&self, models: &Value, owned: &BTreeSet<u32>) -> Result<(), ApiError> {
        let refused = |what: &str| bad(format!("loadout.models {what}"));
        let entries = models.as_object().ok_or_else(|| refused("must be an object"))?;
        if entries.len() > MAX_MODEL_ENTRIES {
            return Err(refused("has too many entries"));
        }
        for (entry, value) in entries {
            let value = value.as_str().ok_or_else(|| refused("names items by their key"))?;
            if entry.len() > 80 || value.len() > 80 {
                return Err(refused("has a name that is too long"));
            }
            if self.is_empty() {
                // nothing to check against; a server without DUSK_MODELS accepts any key of the right shape
                continue;
            }
            let key = value.to_uppercase();
            if let Some(of) = entry.strip_prefix(LOOK_PREFIX) {
                let item = self.items.get(&of.to_uppercase()).ok_or_else(|| refused("names a look of an item that is not in the catalog"))?;
                if !item.looks.iter().any(|look| look == value) {
                    return Err(refused("names a look the item does not have"));
                }
                continue;
            }
            let item = self.items.get(&key).ok_or_else(|| refused("names an item that is not in the catalog"))?;
            if item.kind != Kind::Cosmetic || item.slot.as_deref() != Some(entry.to_uppercase().as_str()) {
                return Err(refused("wears an item outside its slot"));
            }
            if let (Some(id), Some(price)) = (item.id, item.price) {
                if price > 0 && !owned.contains(&id) {
                    return Err(ApiError(StatusCode::FORBIDDEN, format!("you don't own {}", value.to_uppercase())));
                }
            }
        }
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn an_empty_catalog_still_checks_the_shape() {
        let none = ModelCatalog::none();
        let owned = BTreeSet::new();
        assert!(none.check_loadout(&json!({ "hat": "COWBOY_HAT", "variant:COWBOY_HAT": "Black" }), &owned).is_ok());
        assert!(none.check_loadout(&json!({ "hat": 5 }), &owned).is_err());
        assert!(none.check_loadout(&json!([]), &owned).is_err());
        assert!(none.check_loadout(&json!({ "hat": "x".repeat(81) }), &owned).is_err());
    }
}

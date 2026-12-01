#!/usr/bin/env bash
# Publish the draft release the workflow opened for a tag — after checking
# it carries an installer, an updater bundle and a signature for every
# platform, plus latest.json. Fills the notes from the commits since the
# previous tag when the draft still has the placeholder body. Then points
# the Homebrew tap (ryz3nplayz/homebrew-tap, Casks/dusklauncher.rb) at the
# new DMGs so `brew install --cask` and `brew upgrade` follow.
#
#   scripts/publish.sh v0.2.1
#   scripts/publish.sh v0.2.1 --check   # verify only, leave it a draft
#   scripts/publish.sh v0.2.1 --skip-gametest   # publish although client gametests failed
set -euo pipefail

TAP_REPO="ryz3nplayz/homebrew-tap"
REPO="ryz3nplayz/dusklauncher"

cd "$(dirname "$0")/.."
tag="${1:-}"
check_only=0
skip_gametest=0
for arg in "${@:2}"; do
  case "$arg" in
    --check) check_only=1 ;;
    --skip-gametest) skip_gametest=1 ;;
    *) echo "unknown option: $arg" >&2; exit 2 ;;
  esac
done
if [[ ! "$tag" =~ ^v[0-9] ]]; then
  echo "usage: scripts/publish.sh vX.Y.Z [--check] [--skip-gametest]" >&2
  exit 2
fi

json="$(gh release view "$tag" --json isDraft,body,assets,url)"
assets="$(printf '%s' "$json" | python3 -c 'import json,sys; print("\n".join(a["name"] for a in json.load(sys.stdin)["assets"]))')"

# what every platform must have shipped: the thing a person downloads, the
# thing the updater downloads, and the minisign signature it verifies with
need=(
  latest.json
  '_aarch64.dmg$'  'aarch64.app.tar.gz$'  'aarch64.app.tar.gz.sig$'
  '_x64.dmg$'      'x64.app.tar.gz$'      'x64.app.tar.gz.sig$'
  '-setup.exe$'    '-setup.exe.sig$'
  '_amd64.deb$'    '\.AppImage$'          '\.AppImage.sig$'
  # Dusk+, which the launcher downloads per game version
  '^duskplus-1\.8\.9\.jar$'
  '^duskplus-1\.21\.1\.jar$'  '^duskplus-1\.21\.4\.jar$'  '^duskplus-1\.21\.5\.jar$'
  '^duskplus-1\.21\.8\.jar$'  '^duskplus-1\.21\.10\.jar$' '^duskplus-1\.21\.11\.jar$'
  '^duskplus-26\.1\.jar$'      '^duskplus-26\.2\.jar$'      '^duskplus-26\.3\.jar$'
)
missing=0
for pat in "${need[@]}"; do
  if ! printf '%s\n' "$assets" | grep -qE "$pat"; then
    echo "missing: $pat" >&2
    missing=1
  fi
done
if [ "$missing" = 1 ]; then
  echo "assets on $tag:" >&2
  printf '  %s\n' $assets >&2
  echo "the release workflow hasn't finished (or a target failed) — not publishing" >&2
  exit 1
fi

# latest.json must name every updater target, and its version must be the tag's
tmp="$(mktemp)"
gh release download "$tag" --pattern latest.json --output "$tmp" --clobber
python3 - "$tmp" "$tag" <<'PY'
import json, sys
doc = json.load(open(sys.argv[1]))
want = sys.argv[2].lstrip("v")
assert doc["version"].lstrip("v") == want, f"latest.json says {doc['version']}, tag is {want}"
for p in ("darwin-aarch64", "darwin-x86_64", "windows-x86_64", "linux-x86_64"):
    assert p in doc["platforms"], f"latest.json lacks {p}"
    assert doc["platforms"][p].get("signature"), f"{p} has no signature"
print("latest.json ok:", doc["version"], ", ".join(sorted(doc["platforms"])))
PY
rm -f "$tmp"

# the client gametests boot every Dusk client jar; a failure there means the
# mod crashes in-game even though every installer built fine
run_id="$(gh run list --repo "$REPO" --workflow release.yml --branch "$tag" --limit 1 --json databaseId -q '.[0].databaseId' 2>/dev/null || true)"
if [ -z "$run_id" ]; then
  echo "warning: no release workflow run found for $tag; client gametests unchecked" >&2
else
  failed="$(gh run view "$run_id" --repo "$REPO" --json jobs \
    -q '.jobs[] | select(.name | startswith("client-gametest")) | select(.conclusion != "success") | "\(.name): \(if .conclusion == "" then .status else .conclusion end)"')"
  if [ -n "$failed" ]; then
    echo "client gametests did not pass (https://github.com/$REPO/actions/runs/$run_id):" >&2
    printf '  %s\n' "$failed" >&2
    if [ "$skip_gametest" = 1 ]; then
      echo "continuing anyway (--skip-gametest)" >&2
    else
      echo "not publishing; fix the client or rerun with --skip-gametest" >&2
      exit 1
    fi
  else
    echo "client gametests ok (run $run_id)"
  fi
fi

if [ "$check_only" = 1 ]; then
  echo "draft $tag checks out — not publishing (--check)"
  exit 0
fi
if [ "$(printf '%s' "$json" | python3 -c 'import json,sys; print(json.load(sys.stdin)["isDraft"])')" != "True" ]; then
  echo "$tag is already published" >&2
  exit 0
fi

# release notes: the commit subjects since the last published release (a tag
# whose run was cancelled never reached anyone), unless someone already wrote
# proper notes into the draft
prev="$(gh release list --repo "$REPO" --exclude-drafts --limit 1 --json tagName -q '.[0].tagName' 2>/dev/null || true)"
git rev-parse -q --verify "refs/tags/$prev" >/dev/null 2>&1 || prev="$(git describe --tags --abbrev=0 "$tag^" 2>/dev/null || true)"
body="$(printf '%s' "$json" | python3 -c 'import json,sys; print(json.load(sys.stdin)["body"])')"
if [[ "$body" == Draft* || -z "$body" ]]; then
  if [ -n "$prev" ]; then
    notes="$(git log --no-merges --format='- %s' "$prev..$tag" | grep -v '^- Release v' || true)"
    header="Changes since $prev"
  else
    notes="$(git log --no-merges --format='- %s' -n 30 "$tag" | grep -v '^- Release v' || true)"
    header="First release"
  fi
  body="$(printf '## %s\n\n%s\n' "$header" "$notes")"
  printf '%s\n' "$body" | gh release edit "$tag" --notes-file - >/dev/null
fi

# the launcher's update prompt shows latest.json's notes, which CI wrote as a
# Draft placeholder: put the release notes there too (the signatures cover
# the binaries, not this file, so re-uploading it is safe)
tmp="$(mktemp -d)"
gh release download "$tag" -p latest.json -D "$tmp"
NOTES="$body" python3 -c 'import json,os,sys; p=sys.argv[1]; d=json.load(open(p)); d["notes"]=os.environ["NOTES"]; json.dump(d,open(p,"w"),indent=2)' "$tmp/latest.json"
gh release upload "$tag" "$tmp/latest.json" --clobber >/dev/null
rm -rf "$tmp"

gh release edit "$tag" --draft=false --latest >/dev/null
echo "published $tag — launchers polling latest.json will offer it now"
gh release view "$tag" --json url -q .url

# Homebrew: rewrite the cask with this version + the DMG checksums and push
# the tap. sha256 over the published assets, so the cask can't drift from
# what the release actually carries.
version="${tag#v}"
dl="https://github.com/$REPO/releases/download/$tag"
# -f: a missing DMG must stop here, not hash GitHub's error page into the cask
sha_arm="$(curl -fsSL "$dl/DuskLauncher_${version}_aarch64.dmg" | shasum -a 256 | cut -d' ' -f1)"
sha_x64="$(curl -fsSL "$dl/DuskLauncher_${version}_x64.dmg" | shasum -a 256 | cut -d' ' -f1)"
work="$(mktemp -d)"
gh repo clone "$TAP_REPO" "$work/tap" -- -q --depth 1
mkdir -p "$work/tap/Casks"
cat > "$work/tap/Casks/dusklauncher.rb" <<RB
cask "dusklauncher" do
  arch arm: "aarch64", intel: "x64"

  version "$version"
  sha256 arm:   "$sha_arm",
         intel: "$sha_x64"

  url "https://github.com/$REPO/releases/download/v#{version}/DuskLauncher_#{version}_#{arch}.dmg"
  name "DuskLauncher"
  desc "Minecraft launcher with the Dusk client built in"
  homepage "https://github.com/$REPO"

  livecheck do
    url :url
    strategy :github_latest
  end

  # The launcher updates itself (Tauri updater against latest.json), so
  # \`brew upgrade\` leaves it alone unless run with --greedy.
  auto_updates true
  depends_on macos: :big_sur

  app "DuskLauncher.app"

  # Not Apple-notarized (yet), so drop the quarantine flag Homebrew puts on
  # the download — otherwise Gatekeeper refuses the first launch. Homebrew
  # removed --no-quarantine in 7.0, so the cask has to do it.
  postflight_steps do
    run "/usr/bin/xattr", args: ["-dr", "com.apple.quarantine", "{{appdir}}/DuskLauncher.app"],
                          writable_paths: ["DuskLauncher.app"], writable_base: :appdir
  end

  zap trash: [
    # app data dir (dirs::data_dir()/FasterLauncher — see appstate.rs), not
    # the bundle id; Caches/WebKit below ARE keyed by the bundle id.
    "~/Library/Application Support/FasterLauncher",
    "~/Library/Caches/app.tryzwork.dusklauncher",
    "~/Library/WebKit/app.tryzwork.dusklauncher",
  ]
end
RB
(
  cd "$work/tap"
  git add Casks/dusklauncher.rb
  if git diff --cached --quiet; then
    echo "homebrew tap already at $version"
  else
    git commit -q -m "dusklauncher $version"
    git push -q origin HEAD
    echo "homebrew tap → $version (brew upgrade --cask dusklauncher)"
  fi
)
rm -rf "$work"

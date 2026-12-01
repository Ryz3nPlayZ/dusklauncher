#!/usr/bin/env bash
# Attach the Dusk+ jars a release run built to its draft release, whichever
# lines made it. A line without a jar is named in an error and the job
# fails, so the run shows red and publish.sh (which wants every line's jar)
# won't publish; "Re-run failed jobs" builds that line again and lands here
# once more (--clobber, so the jars already up are just replaced).
#
# Usage: tools/ci/duskplus-upload.sh <dir holding duskplus-<mc>.jar files>
# Env: VERSIONS (the lines duskplus.yml built, a JSON list), GITHUB_REF_NAME
# (the tag), GITHUB_REPOSITORY, GH_TOKEN.
set -euo pipefail
dir=${1:?usage: duskplus-upload.sh <dir>}
tag=${GITHUB_REF_NAME:?}
repo=${GITHUB_REPOSITORY:?}
summary=${GITHUB_STEP_SUMMARY:-/dev/null}

shopt -s nullglob
jars=("$dir"/duskplus-*.jar)
ls -la "${jars[@]}" 2>/dev/null || echo "no Dusk+ jars in $dir"

want=()
if [ -n "${VERSIONS:-}" ]; then
  mapfile -t want < <(jq -r '.[]' <<<"$VERSIONS")
fi
missing=()
for mc in "${want[@]}"; do
  [ -f "$dir/duskplus-$mc.jar" ] || missing+=("$mc")
done

if ! gh release view "$tag" --repo "$repo" --json isDraft >/dev/null; then
  echo "::error::no release $tag to attach Dusk+ to: the launcher build jobs make the draft, and none of them got that far"
  exit 1
fi
if [ ${#jars[@]} -gt 0 ]; then
  gh release upload "$tag" "${jars[@]}" --clobber --repo "$repo"
fi

{
  echo "### Dusk+ on $tag"
  if [ ${#want[@]} -gt 0 ]; then echo "Attached ${#jars[@]} of ${#want[@]} jars."; else echo "Attached ${#jars[@]} jars."; fi
  [ ${#missing[@]} -eq 0 ] || echo "No jar for: ${missing[*]}. Re-run the failed jobs to add them; publish.sh won't publish without them."
} >> "$summary"

if [ ${#want[@]} -eq 0 ]; then
  echo "::error::duskplus.yml gave no list of game lines, so the draft can't be checked for missing Dusk+ jars; attached ${#jars[@]}"
  exit 1
fi
if [ ${#missing[@]} -gt 0 ]; then
  echo "::error::no Dusk+ jar for ${missing[*]} after two tries; the other ${#jars[@]} are on the draft. Re-run the failed jobs to add the rest."
  exit 1
fi
echo "attached all ${#want[@]} Dusk+ jars to $tag"

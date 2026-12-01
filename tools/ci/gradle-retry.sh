#!/usr/bin/env bash
# Run a Gradle command, retrying when dependency resolution fails.
#
# Release CI starts ~19 jobs at once on empty Gradle caches (tag runs get a
# read-only cache), and all of them pull loom's and the plugins' libraries
# from Maven Central at the same moment. Maven Central answers some of them
# with 429 Too Many Requests, or plugins.gradle.org's redirect to it comes
# back "not found", and the job dies at "Could not resolve all artifacts for
# configuration 'classpath'" before the game ever starts. That is how the
# 26.2 gametest failed on v0.7.38 and v0.7.40 and passed on a rerun.
#
# A plugin Gradle can't fetch comes back as "was not found in any of the
# following sources" whatever the real answer was (404, 403, 429, a
# timeout), so for that one the script asks each listed repository itself and
# prints what it said. Dusk+ lost a line that way on v0.7.38, v0.7.49 and
# v0.7.52: dev.kikugie.loom-back-compat, which only maven.kikugie.dev has,
# failed on all four tries on one runner while other runners got it.
#
# The Gradle wrapper's own download (services.gradle.org) is retried too: a
# 502 there failed a Dusk+ line's first try in the Dec 1 test run.
#
# Usage: tools/ci/gradle-retry.sh <gradle command and args...>
# Use it for a cheap configuring task (help, dependencies); a failure that
# isn't about resolving dependencies is not retried.
set -uo pipefail
attempts=4
log=$(mktemp)

# what each repository answers for the plugin's marker POM
probe_plugin() {
  local coords g a v path repos repo code
  coords=$(grep -oE "could not resolve plugin artifact '[^']+'" "$log" | head -1 | cut -d"'" -f2)
  [ -n "$coords" ] || return 0
  IFS=: read -r g a v <<<"$coords"
  path="${g//.//}/$a/$v/$a-$v.pom"
  repos=$(grep -oE '\(https?://[^)]+\)' "$log" | tr -d '()' | sort -u)
  grep -q "Gradle Central Plugin Repository" "$log" && repos="https://plugins.gradle.org/m2/"$'\n'"$repos"
  while read -r repo; do
    [ -n "$repo" ] || continue
    # -L: the plugin portal answers with a redirect to Maven Central
    code=$(curl -sS -L -o /dev/null -w '%{http_code} %header{server} at %{url_effective}' --max-time 15 "${repo%/}/$path" 2>&1)
    echo "gradle-retry: $coords from ${repo%/}/ -> HTTP ${code//$'\n'/ }"
  done <<<"$repos"
}
for i in $(seq 1 "$attempts"); do
  extra=()
  # a "not found" from the first try can sit in Gradle's cache: look again
  [ "$i" -gt 1 ] && extra=(--refresh-dependencies)
  "$@" "${extra[@]}" 2>&1 | tee "$log"
  status=${PIPESTATUS[0]}
  [ "$status" -eq 0 ] && exit 0
  if ! grep -qE "Could not resolve|Could not find|Could not GET|Could not HEAD|Too Many Requests|Received status code (429|5[0-9][0-9])|Server returned HTTP response code: (429|5[0-9][0-9])|was not found in any of the following sources|Read timed out|Connection reset" "$log"; then
    echo "gradle-retry: failed for a reason other than resolving dependencies; not retrying"
    exit "$status"
  fi
  probe_plugin
  if [ "$i" -eq "$attempts" ]; then
    echo "::error::dependency resolution failed on all $attempts tries on this runner"
    break
  fi
  wait=$((20 + RANDOM % 20 + i * 30))
  echo "::warning::dependency resolution failed (try $i of $attempts); retrying in ${wait}s"
  sleep "$wait"
done
exit "$status"

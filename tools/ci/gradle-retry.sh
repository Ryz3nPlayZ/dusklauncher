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
# Usage: tools/ci/gradle-retry.sh <gradle command and args...>
# Use it for a cheap configuring task (help, dependencies); a failure that
# isn't about resolving dependencies is not retried.
set -uo pipefail
attempts=4
log=$(mktemp)
for i in $(seq 1 "$attempts"); do
  extra=()
  # a "not found" from the first try can sit in Gradle's cache: look again
  [ "$i" -gt 1 ] && extra=(--refresh-dependencies)
  "$@" "${extra[@]}" 2>&1 | tee "$log"
  status=${PIPESTATUS[0]}
  [ "$status" -eq 0 ] && exit 0
  if ! grep -qE "Could not resolve|Could not find|Could not GET|Could not HEAD|Too Many Requests|Received status code (429|5[0-9][0-9])|was not found in any of the following sources|Read timed out|Connection reset" "$log"; then
    echo "gradle-retry: failed for a reason other than resolving dependencies; not retrying"
    exit "$status"
  fi
  [ "$i" -eq "$attempts" ] && break
  wait=$((20 + RANDOM % 20 + i * 30))
  echo "::warning::dependency resolution failed (try $i of $attempts); retrying in ${wait}s"
  sleep "$wait"
done
exit "$status"

#!/usr/bin/env bash
set -euo pipefail
[[ $# -gt 0 ]] || exit 2
log=$(mktemp)
trap 'rm -f -- "$log"' EXIT
for attempt in 1 2; do
  if "$@" 2>&1 | tee "$log"; then
    exit 0
  else
    rc=${PIPESTATUS[0]}
    (( rc != 0 )) || exit 1
  fi
  if (( attempt == 2 )) || ! grep -Eq "https://repo\.maven\.apache\.org/maven2/.*Received status code 429" "$log"; then
    exit "$rc"
  fi
  echo 'MAVEN_429: único reintento de Gradle en 60 segundos'
  sleep 60
done

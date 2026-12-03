#!/usr/bin/env bash
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted && "${RUNNER_OS:-}" == Linux ]] || {
  echo "::error::Limpieza permitida solo en runner Linux efimero de GitHub"
  exit 1
}
phase="${1:?prebuild o prelaunch}"
case "$phase" in
  prebuild) min_gib=20 ;;
  prelaunch) min_gib=10 ;;
  *) exit 2 ;;
esac
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"
check_dir="$RUNNER_TEMP"
test -d "$check_dir"
free_kib() { df -Pk "$check_dir" | awk 'NR==2 {print $4}'; }
enough() { (( $(free_kib) >= min_gib * 1024 * 1024 )); }
echo "FASE: espacio $phase; minimo ${min_gib} GiB"
df -h "$check_dir" "$sdk" .
for dir in /usr/share/dotnet /opt/ghc /usr/local/.ghcup /opt/hostedtoolcache/CodeQL /usr/share/swift /usr/local/share/powershell; do
  if enough; then break; fi
  if [[ -d "$dir" && ! -L "$dir" ]]; then
    echo "Liberando toolchain no utilizada: $dir"
    sudo du -sh "$dir" || true
    sudo rm -rf -- "$dir"
    df -h "$check_dir"
  fi
done
if [[ "$phase" == prelaunch ]] && ! enough; then
  if [[ "$(realpath "$sdk")" == /usr/local/lib/android/sdk && -d "$sdk/ndk" && ! -L "$sdk/ndk" ]]; then
    echo "Liberando NDK preinstalado; compilacion ya finalizada"
    sudo du -sh "$sdk/ndk" || true
    sudo rm -rf -- "$sdk/ndk"
  fi
fi
df -h "$check_dir" "$sdk" .
if ! enough; then
  echo "::error::BLOCKED_STORAGE: $phase tiene $(free_kib) KiB libres; se requieren ${min_gib} GiB"
  exit 1
fi
echo "STORAGE_OK: $phase $(free_kib) KiB libres"

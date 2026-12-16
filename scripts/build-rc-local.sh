#!/usr/bin/env bash
# Explicit local action. Never run with a production keystore in CI.
set -euo pipefail
umask 077
# P0 release freeze: the old AAR is not approved for distribution.
# Keep this explicit until a separately reviewed native candidate and its hash replace the old dependency.
echo 'BLOCKED_NATIVE_LICENSE_REVIEW: firma RC suspendida; usar solo builds debug de laboratorio hasta revisar la variante nativa.' >&2
exit 2
[[ $# == 5 ]] || { echo 'Uso: bash scripts/build-rc-local.sh KEYSTORE ALIAS CERT_SHA256 VERSION_CODE VERSION_NAME' >&2; exit 2; }
[[ -z "${CI:-}" && -z "${GITHUB_ACTIONS:-}" && -t 0 ]] || { echo 'Requiere terminal privada interactiva, no CI' >&2; exit 2; }
cd "$(git rev-parse --show-toplevel)"
root="$(pwd -P)"
keystore="$(realpath "$1")"
alias="$2"
cert="$3"
code="$4"
version="$5"
[[ -f "$keystore" && "$keystore" != "$root/"* && "$cert" =~ ^[a-f0-9]{64}$ && "$code" =~ ^[1-9][0-9]{0,9}$ && "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+-rc[1-9][0-9]*$ ]] || { echo 'Parametros RC invalidos; clave fuera del repositorio' >&2; exit 2; }
[[ -z "$(git status --porcelain --untracked-files=normal)" ]] || { echo 'El checkout debe estar limpio' >&2; exit 2; }
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
test -n "$sdk"
tools="$sdk/build-tools/36.0.0"
for tool in apksigner zipalign aapt2; do test -x "$tools/$tool"; done
sha256sum -c <<'HASHES'
0012d9a28f15bd6fb966b62b70a75da3990512fdccce28b83098248ce4be1698  app/libs/sherpa-onnx-1.13.6.aar
5f9e77e3bb2a540413815921b3bdb061e260ab33507cfe7723ada07a42e3fa82  app/src/main/assets/models/parakeet_ultra/encoder.int8.onnx
6459be92577be074cf99e6636232331561e15f9b4939fa0e0b3a30c3339d9a39  app/src/main/assets/models/parakeet_ultra/decoder.int8.onnx
3f043b74924f86c5826fe6d873207cc8bda4a95981ce9b8d2dad8032f701bcaf  app/src/main/assets/models/parakeet_ultra/joiner.int8.onnx
d58544679ea4bc6ac563d1f545eb7d474bd6cfa467f0a6e2c1dc1c7d37e3c35d  app/src/main/assets/models/parakeet_ultra/tokens.txt
HASHES
commit="$(git rev-parse HEAD)"
java -classpath gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:assembleRelease --no-daemon --stacktrace -PrcVersionCode="$code" -PrcVersionName="$version"
test "$(git rev-parse HEAD)" = "$commit"
git diff --exit-code HEAD -- app/src/main app/build.gradle.kts build.gradle.kts settings.gradle.kts gradle/wrapper
out="$(mktemp -d "$HOME/conversor-rc.XXXXXXXX")"
unsigned=app/build/outputs/apk/release/app-release-unsigned.apk
test -s "$unsigned"
"$tools/zipalign" -P 16 -f 4 "$unsigned" "$out/aligned-unsigned.apk"
"$tools/apksigner" sign --ks "$keystore" --ks-key-alias "$alias" --out "$out/conversor-rc.apk" "$out/aligned-unsigned.apk"
"$tools/zipalign" -c -P 16 4 "$out/conversor-rc.apk"
python3 scripts/release_manifest.py "$out/conversor-rc.apk" "$tools" "$cert" "$code" "$version" "$commit" "$out/build.json"
rm -- "$out/aligned-unsigned.apk"
printf 'RC privada, NO autorizada para publicar: %s\n' "$out"

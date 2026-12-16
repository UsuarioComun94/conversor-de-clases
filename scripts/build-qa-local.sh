#!/usr/bin/env bash
# Private debug QA build. No installation, release signing or upload.
set -euo pipefail
umask 077
[[ $# == 1 ]] || { echo 'Uso: bash scripts/build-qa-local.sh DIRECTORIO_PRIVADO_NUEVO' >&2; exit 2; }
[[ "$(uname -s)" == Linux && "$(uname -m)" == x86_64 && -z "${CI:-}" && -z "${GITHUB_ACTIONS:-}" ]] || { echo 'BLOCKED: requiere Linux x86_64 local, fuera de CI' >&2; exit 2; }
for tool in git python3 java curl sha256sum cmake make unzip readelf tar realpath; do command -v "$tool" >/dev/null || { echo "BLOCKED_TOOL: $tool" >&2; exit 2; }; done
python3 -c 'import sys; assert sys.version_info >= (3,11)'
repo=$(git rev-parse --show-toplevel)
cd "$repo"
repo=$(pwd -P)
commit=$(git rev-parse HEAD)
base=c94f866a9328a97f64ab8b95ad95c25b88174e88
git cat-file -e "$base^{commit}"
git diff --exit-code "$base" HEAD -- app/src/main app/src/test app/build.gradle.kts build.gradle.kts settings.gradle.kts gradle.properties gradle/wrapper scripts/build-native-no-tts.sh scripts/repack_native_aar.py scripts/audit_apk_native.py
git diff --exit-code HEAD -- app/src/main app/src/test app/build.gradle.kts build.gradle.kts settings.gradle.kts gradle.properties gradle/wrapper scripts
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
[[ -n "$sdk" ]] || { echo 'BLOCKED_SDK: configurar ANDROID_HOME' >&2; exit 2; }
sdk=$(realpath "$sdk")
ndk="$sdk/ndk/27.2.12479018"
for f in "$sdk/platforms/android-36/android.jar" "$ndk/source.properties" "$ndk/build/cmake/android.toolchain.cmake"; do [[ -s "$f" ]] || { echo "BLOCKED_SDK: falta $f" >&2; exit 2; }; done
for f in "$sdk/cmake/3.22.1/bin/cmake" "$sdk/build-tools/36.0.0/apksigner" "$sdk/build-tools/36.0.0/aapt2"; do [[ -x "$f" ]] || { echo "BLOCKED_SDK: falta $f" >&2; exit 2; }; done
out=$(realpath -m "$1")
[[ ! -e "$out" && ! -L "$out" && "$out" != "$repo" && "$out" != "$repo/"* && -d "$(dirname "$out")" ]] || { echo 'BLOCKED_OUTPUT: directorio nuevo fuera del repositorio, padre existente' >&2; exit 2; }
free=$(df -Pk "$(dirname "$out")" | awk 'NR==2 {print $4}')
[[ "$free" =~ ^[0-9]+$ ]] && (( free >= 25 * 1024 * 1024 )) || { echo 'BLOCKED_STORAGE: minimo 25 GiB libres' >&2; exit 2; }
mkdir -m 700 "$out"
export ANDROID_HOME="$sdk" ANDROID_SDK_ROOT="$sdk"
export ANDROID_USER_HOME="$out/android-home" GRADLE_USER_HOME="$out/gradle-home"
export PATH="$sdk/cmake/3.22.1/bin:$PATH"
mkdir "$ANDROID_USER_HOME" "$GRADLE_USER_HOME" "$out/project" "$out/evidence"
printf '%s\n' "$commit" > "$out/evidence/source-commit.txt"
git archive "$commit" | tar -x -C "$out/project"
cd "$out/project"
git clone --depth 1 --branch v1.13.6 https://github.com/k2-fsa/sherpa-onnx.git "$out/sherpa"
[[ "$(git -C "$out/sherpa" rev-parse HEAD)" == 1cb484af5e69d3c7803c1eb0b3b5ab8041e0e911 ]]
curl -fL --retry 2 --connect-timeout 20 --max-time 300 https://github.com/csukuangfj/onnxruntime-libs/releases/download/v1.27.1/onnxruntime-android-1.27.1.zip -o "$out/ort.zip"
curl -fL --retry 2 --connect-timeout 20 --max-time 300 https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.13.6/sherpa-onnx-1.13.6.aar -o "$out/original.aar"
bash scripts/build-native-no-tts.sh "$out/sherpa" "$out/ort.zip" "$ndk" "$out/native-build"
mkdir -p app/libs app/src/main/assets/models/parakeet_ultra
[[ ! -e app/libs/sherpa-onnx-1.13.6.aar ]]
python3 scripts/repack_native_aar.py "$out/original.aar" "$out/native-build" app/libs/sherpa-onnx-1.13.6.aar > "$out/evidence/candidate.json"
python3 - "$out/evidence/candidate.json" <<'PY'
import json, sys
from pathlib import Path
expected = {'libonnxruntime.so':'dc5e4c172b1be9e530c6a62ad8f1be3e0a911cabdee6195abf28dab72477e194',
'libsherpa-onnx-c-api.so':'f7923f14aa85ccf511ccd809f31555b72e602189d61f8666cf32d5e0e6912632',
'libsherpa-onnx-cxx-api.so':'0e0d9cc5909f61fc4461987e0d04020e8c02949a5c284e09d5831ccbb5eb0f37',
'libsherpa-onnx-jni.so':'1460df00896e23faba0289f7e2abf5eef591bea29ee8e35f14605104eb0c7b46'}
r = json.loads(Path(sys.argv[1]).read_text())
if r['native_sha256'] != expected or r['tts_configured_off'] is not True:
    raise SystemExit('BLOCKED_NATIVE_HASH: no usar variante diferente para QA fisica')
PY
python3 scripts/native_build_evidence.py "$out/sherpa/build-android-arm64-v8a" "$out/evidence/dependencies"
models=app/src/main/assets/models/parakeet_ultra
url=https://huggingface.co/PiterQ/parakeet-ultra-sherpa-onnx-int8/resolve/ee62c20c48abbd58972e9c7852acb04c30209d06
while read -r hash name; do
  [[ ! -e "$models/$name" ]]
  curl -fL --retry 2 --connect-timeout 20 --max-time 600 "$url/$name" -o "$models/$name"
  echo "$hash  $models/$name" | sha256sum -c -
done <<'HASHES'
5f9e77e3bb2a540413815921b3bdb061e260ab33507cfe7723ada07a42e3fa82 encoder.int8.onnx
6459be92577be074cf99e6636232331561e15f9b4939fa0e0b3a30c3339d9a39 decoder.int8.onnx
3f043b74924f86c5826fe6d873207cc8bda4a95981ce9b8d2dad8032f701bcaf joiner.int8.onnx
d58544679ea4bc6ac563d1f545eb7d474bd6cfa467f0a6e2c1dc1c7d37e3c35d tokens.txt
HASHES
java -classpath gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:assembleDebug :app:lintDebug :app:testDebugUnitTest --no-daemon --stacktrace
apk=app/build/outputs/apk/debug/app-debug.apk
"$sdk/build-tools/36.0.0/apksigner" verify --print-certs "$apk" > "$out/evidence/debug-cert.txt"
"$sdk/build-tools/36.0.0/aapt2" dump badging "$apk" > "$out/evidence/badging.txt"
python3 - "$out" <<'PY'
import hashlib, json, sys, zipfile
from pathlib import Path
from xml.etree import ElementTree as ET
sys.path.insert(0, 'scripts')
from audit_apk_native import audit
out = Path(sys.argv[1]); ev = out/'evidence'; apk = Path('app/build/outputs/apk/debug/app-debug.apk')
c = json.loads((ev/'candidate.json').read_text())
r = audit(apk, Path('app/libs/sherpa-onnx-1.13.6.aar'), Path('app/src/main/assets/licenses'), expected_aar=c['candidate_aar_sha256'])
assert r['all_native_exact_aar'] and {k:v['sha256'] for k,v in r['libraries'].items()} == c['native_sha256']
with zipfile.ZipFile(apk) as z:
    for f in Path('app/src/main/assets/models/parakeet_ultra').iterdir():
        with f.open('rb') as a, z.open('assets/models/parakeet_ultra/'+f.name) as b:
            assert hashlib.file_digest(a,'sha256').hexdigest() == hashlib.file_digest(b,'sha256').hexdigest()
badging = (ev/'badging.txt').read_text()
assert "package: name='com.conversor.clases.parakeet.qa'" in badging and 'application-debuggable' in badging
counts = dict(tests=0,failures=0,errors=0,skipped=0)
for p in Path('app/build/test-results/testDebugUnitTest').glob('TEST-*.xml'):
    suite = ET.parse(p).getroot()
    for k in counts: counts[k] += int(suite.get(k,'0'))
assert counts['tests'] >= 57 and not any(counts[k] for k in ('failures','errors','skipped'))
r.update(status='PRIVATE_DEBUG_BUILD_ONLY', source_commit=(ev/'source-commit.txt').read_text().strip(), junit=counts, runtime_verified=False, licenses_approved=False, publication_authorized=False)
(ev/'build.json').write_text(json.dumps(r,indent=2)+'\n')
PY
cp "$apk" "$out/conversor-qa.apk"
sha256sum "$out/conversor-qa.apk" | tee "$out/evidence/apk.sha256"
printf 'PRIVATE_DEBUG_BUILD_ONLY: %s\nNo instalado; no firmado para release; no autorizado para publicar.\n' "$out/conversor-qa.apk"

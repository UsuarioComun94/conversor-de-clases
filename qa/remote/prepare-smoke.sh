#!/usr/bin/env bash
set -euo pipefail
mode="${1:-smoke}"
[[ "$mode" == smoke || "$mode" == pipeline ]] || exit 2
git diff --exit-code e2641a3f55df04dc117e5ed8c32c447b5c51f600 HEAD -- app/src/main app/build.gradle.kts build.gradle.kts settings.gradle.kts gradle.properties gradle/wrapper ':(exclude)app/src/main/java/com/conversor/clases/AntialiasDownsampler.kt' ':(exclude)app/src/main/java/com/conversor/clases/StreamingPcmDecoder.kt' ':(exclude)app/src/main/java/com/conversor/clases/RecognitionText.kt' ':(exclude)app/src/main/java/com/conversor/clases/TranscriptionService.kt' ':(exclude)app/src/main/java/com/conversor/clases/AdaptiveBoundary.kt'
test "$(git hash-object "app/src/main/java/com/conversor/clases/AntialiasDownsampler.kt")" = "0c0ec7ae83c79b9f73b9cd5a76c8d109795eb48f"
test "$(git hash-object "app/src/main/java/com/conversor/clases/StreamingPcmDecoder.kt")" = "2b474f26d28b5afa48bb241cc7cbf190f81fdf3d"
test "$(git hash-object "app/src/main/java/com/conversor/clases/RecognitionText.kt")" = "cdf13e1108a71db6e3b46ec9971bfb1ba9743c2d"
test "$(git hash-object "app/src/main/java/com/conversor/clases/TranscriptionService.kt")" = "4cfff6ebf2cef1b9021c3ce9f72fdff75efa0f55"
test "$(git hash-object "app/src/main/java/com/conversor/clases/AdaptiveBoundary.kt")" = "27291e3ea8ff5dcf8181dc89402e9698c3503471"
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"
export ANDROID_HOME="$sdk" ANDROID_SDK_ROOT="$sdk"
manager=$(command -v sdkmanager || true)
if [[ -z "$manager" ]]; then
  manager=$(find "$sdk/cmdline-tools" -type f -name sdkmanager -print -quit)
fi
test -x "$manager"
"$manager" --sdk_root="$sdk" 'platforms;android-36' 'build-tools;36.0.0'
if ! command -v espeak-ng >/dev/null || ! command -v ffmpeg >/dev/null; then
  sudo apt-get update -qq
  sudo apt-get install -y -qq espeak-ng ffmpeg
fi
mkdir -p app/libs app/src/main/assets/models/parakeet_ultra
if [[ "$mode" == smoke ]]; then
mkdir -p app/src/androidTest/java/com/conversor/clases/qa app/src/androidTest/assets
cp qa/remote/ParakeetSmokeRunner.java app/src/androidTest/java/com/conversor/clases/qa/
espeak-ng --version
ffmpeg -version | sed -n '1p'
espeak-ng -v es -s 135 -w "$RUNNER_TEMP/qa_voice.wav" 'Esta es una prueba de transcripción de audio.'
ffmpeg -nostdin -v error -y -i "$RUNNER_TEMP/qa_voice.wav" -ac 1 -ar 16000 -f s16le app/src/androidTest/assets/qa_voice.pcm
sha256sum app/src/androidTest/assets/qa_voice.pcm
python3 - <<'PY'
from pathlib import Path
p = Path("app/build.gradle.kts")
s = p.read_text()
needle = "defaultConfig {"
assert s.count(needle) == 1 and "testInstrumentationRunner" not in s
p.write_text(s.replace(needle, needle + '\n        testInstrumentationRunner = "com.conversor.clases.qa.ParakeetSmokeRunner"', 1))
PY
fi
curl -fL --retry 2 --connect-timeout 20 --max-time 180 'https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.13.6/sherpa-onnx-1.13.6.aar' -o app/libs/sherpa-onnx-1.13.6.aar
echo '0012d9a28f15bd6fb966b62b70a75da3990512fdccce28b83098248ce4be1698  app/libs/sherpa-onnx-1.13.6.aar' | sha256sum -c -
dir=app/src/main/assets/models/parakeet_ultra
base=https://huggingface.co/PiterQ/parakeet-ultra-sherpa-onnx-int8/resolve/ee62c20c48abbd58972e9c7852acb04c30209d06
while read -r hash name; do
  curl -fL --retry 2 --connect-timeout 20 --max-time 300 "$base/$name" -o "$dir/$name"
  echo "$hash  $dir/$name" | sha256sum -c -
done <<'HASHES'
5f9e77e3bb2a540413815921b3bdb061e260ab33507cfe7723ada07a42e3fa82 encoder.int8.onnx
6459be92577be074cf99e6636232331561e15f9b4939fa0e0b3a30c3339d9a39 decoder.int8.onnx
3f043b74924f86c5826fe6d873207cc8bda4a95981ce9b8d2dad8032f701bcaf joiner.int8.onnx
d58544679ea4bc6ac563d1f545eb7d474bd6cfa467f0a6e2c1dc1c7d37e3c35d tokens.txt
HASHES
tasks=(:app:assembleDebug)
if [[ "$mode" == smoke ]]; then tasks+=(:app:assembleDebugAndroidTest); fi
if [[ "$mode" == pipeline ]]; then
  bash qa/remote/gradle-retry.sh java -classpath gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain "${tasks[@]}" --no-daemon --stacktrace
else
  java -classpath gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain "${tasks[@]}" --no-daemon --stacktrace
fi
apk=app/build/outputs/apk/debug/app-debug.apk
test_apk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
test -s "$apk"
sha256sum "$apk"
if [[ "$mode" == smoke ]]; then
  test -s "$test_apk"
  sha256sum "$test_apk"
fi
python3 - <<'PY'
import hashlib, pathlib, zipfile
def digest(stream):
    h = hashlib.sha256()
    for data in iter(lambda: stream.read(1024 * 1024), b""):
        h.update(data)
    return h.hexdigest()
with zipfile.ZipFile("app/build/outputs/apk/debug/app-debug.apk") as z:
    abis = {n.split("/")[1] for n in z.namelist() if n.startswith("lib/") and n.endswith(".so")}
    assert abis == {"arm64-v8a"}, abis
    for f in pathlib.Path("app/src/main/assets/models/parakeet_ultra").iterdir():
        with f.open("rb") as local, z.open("assets/models/parakeet_ultra/" + f.name) as packed:
            assert digest(local) == digest(packed), f.name
            print("APK asset verified:", f.name)
PY

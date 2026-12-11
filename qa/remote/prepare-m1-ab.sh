#!/usr/bin/env bash
set -euo pipefail
fixtures="${1:?fixture directory}"
out="${2:?APK directory}"
mkdir -p "$out"/{baseline,candidate}
git diff --exit-code e2641a3f55df04dc117e5ed8c32c447b5c51f600 HEAD -- app/src/main app/build.gradle.kts build.gradle.kts settings.gradle.kts gradle.properties gradle/wrapper
bash qa/remote/prepare-smoke.sh pipeline
mkdir -p app/src/androidTest/java/com/conversor/clases/qa app/src/androidTest/assets
cp qa/remote/M1AbRunner.java app/src/androidTest/java/com/conversor/clases/qa/
cp "$fixtures"/{cases.json,*.mp4} app/src/androidTest/assets/
python3 - <<'PY'
from pathlib import Path
p=Path('app/build.gradle.kts')
s=p.read_text()
assert s.count('defaultConfig {') == 1 and 'testInstrumentationRunner' not in s
p.write_text(s.replace('defaultConfig {', 'defaultConfig {\n        testInstrumentationRunner = "com.conversor.clases.qa.M1AbRunner"', 1))
PY
build() {
  bash qa/remote/gradle-retry.sh java -classpath gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:assembleDebug :app:assembleDebugAndroidTest --no-daemon --stacktrace
  cp app/build/outputs/apk/debug/app-debug.apk "$out/$1/app.apk"
  cp app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk "$out/$1/test.apk"
}
build baseline
base=app/src/main/java/com/conversor/clases
test "$(git hash-object "$base/StreamingPcmDecoder.kt")" = d1d0e6d3dd5f3f18a90917145e386aae9ebdc877
test "$(git hash-object "$base/TranscriptionService.kt")" = 4426503fd76de49b9b14eb3ab074e2ffbe9ab1eb
take() {
  git show "$1:$base/$2" > "$base/$2"
  test "$(git hash-object "$base/$2")" = "$3"
}
take 86ff8845653391c60184d19b264ec3f3f795b8e4 AntialiasDownsampler.kt 0c0ec7ae83c79b9f73b9cd5a76c8d109795eb48f
take 86ff8845653391c60184d19b264ec3f3f795b8e4 StreamingPcmDecoder.kt 04e1da088e3ed5415ccac0d439615a712ddaf524
take be8ffe741a5c4d851a9f94762a7326182714cc5f RecognitionText.kt cdf13e1108a71db6e3b46ec9971bfb1ba9743c2d
take be8ffe741a5c4d851a9f94762a7326182714cc5f TranscriptionService.kt 4cfff6ebf2cef1b9021c3ce9f72fdff75efa0f55
build candidate
python3 - "$out" <<'PY'
import hashlib, sys, zipfile
from pathlib import Path
root=Path(sys.argv[1])
expected={
'encoder.int8.onnx':'5f9e77e3bb2a540413815921b3bdb061e260ab33507cfe7723ada07a42e3fa82',
'decoder.int8.onnx':'6459be92577be074cf99e6636232331561e15f9b4939fa0e0b3a30c3339d9a39',
'joiner.int8.onnx':'3f043b74924f86c5826fe6d873207cc8bda4a95981ce9b8d2dad8032f701bcaf',
'tokens.txt':'d58544679ea4bc6ac563d1f545eb7d474bd6cfa467f0a6e2c1dc1c7d37e3c35d'}
for variant in ('baseline','candidate'):
    with zipfile.ZipFile(root/variant/'app.apk') as z:
        assert {n.split('/')[1] for n in z.namelist() if n.startswith('lib/') and n.endswith('.so')} == {'arm64-v8a'}
        for name, digest in expected.items():
            with z.open('assets/models/parakeet_ultra/'+name) as f:
                assert hashlib.file_digest(f,'sha256').hexdigest()==digest, (variant,name)
print('BOTH_APK_MODELS_VERIFIED')
PY
sha256sum "$out"/{baseline,candidate}/{app,test}.apk > "$out/apk-hashes.txt"
git hash-object "$base"/{StreamingPcmDecoder,AntialiasDownsampler,RecognitionText,TranscriptionService}.kt > "$out/candidate-blobs.txt"

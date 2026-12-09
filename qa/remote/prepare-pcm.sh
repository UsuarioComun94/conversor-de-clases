#!/usr/bin/env bash
set -euo pipefail
fixture="${1:?frozen FLEURS MP4 required}"
echo "5b058349f59087f3643ab79215858944003bd7866c7c733281f4aa4795f963a3  $fixture" | sha256sum -c -
git diff --exit-code e2641a3f55df04dc117e5ed8c32c447b5c51f600 HEAD -- app/src/main app/build.gradle.kts build.gradle.kts settings.gradle.kts gradle.properties gradle/wrapper
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"
export ANDROID_HOME="$sdk" ANDROID_SDK_ROOT="$sdk"
manager=$(command -v sdkmanager || true)
if [[ -z "$manager" ]]; then manager=$(find "$sdk/cmdline-tools" -type f -name sdkmanager -print -quit); fi
test -x "$manager"
"$manager" --sdk_root="$sdk" 'platforms;android-36' 'build-tools;36.0.0'
mkdir -p app/libs app/src/androidTest/java/com/conversor/clases/qa app/src/androidTest/assets
cp qa/remote/PcmAuditRunner.java app/src/androidTest/java/com/conversor/clases/qa/
cp "$fixture" app/src/androidTest/assets/fleurs.mp4
python3 - <<'PY'
from pathlib import Path
p = Path('app/build.gradle.kts')
s = p.read_text()
needle = 'defaultConfig {'
assert s.count(needle) == 1 and 'testInstrumentationRunner' not in s
p.write_text(s.replace(needle, needle + '\n        testInstrumentationRunner = "com.conversor.clases.qa.PcmAuditRunner"', 1))
PY
curl -fL --retry 2 --connect-timeout 20 --max-time 180 'https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.13.6/sherpa-onnx-1.13.6.aar' -o app/libs/sherpa-onnx-1.13.6.aar
echo '0012d9a28f15bd6fb966b62b70a75da3990512fdccce28b83098248ce4be1698  app/libs/sherpa-onnx-1.13.6.aar' | sha256sum -c -
# Decoder-only diagnostic: deliberately no model download, no ASR, no release APK.
bash qa/remote/gradle-retry.sh java -classpath gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:assembleDebug :app:assembleDebugAndroidTest --no-daemon --stacktrace
sha256sum app/build/outputs/apk/debug/app-debug.apk app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk

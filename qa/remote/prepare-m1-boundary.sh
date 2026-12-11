#!/usr/bin/env bash
set -euo pipefail
fixtures="$1"
bash qa/remote/prepare-smoke.sh pipeline
mkdir -p app/src/androidTest/java/com/conversor/clases/qa app/src/androidTest/assets
cp qa/remote/M1BoundaryRunner.java app/src/androidTest/java/com/conversor/clases/qa/
cp "$fixtures"/cases.json "$fixtures"/*.mp4 app/src/androidTest/assets/
python3 - <<'PY'
from pathlib import Path
p=Path('app/build.gradle.kts')
s=p.read_text()
assert s.count('defaultConfig {') == 1 and 'testInstrumentationRunner' not in s
p.write_text(s.replace('defaultConfig {', 'defaultConfig {\n        testInstrumentationRunner = "com.conversor.clases.qa.M1BoundaryRunner"', 1))
PY
bash qa/remote/gradle-retry.sh java -classpath gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:assembleDebug :app:assembleDebugAndroidTest --no-daemon --stacktrace

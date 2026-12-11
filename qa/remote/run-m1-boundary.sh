#!/usr/bin/env bash
set -Eeuo pipefail
adb="$1"
fixtures="$2"
evidence="$3"
pkg=com.conversor.clases.parakeet.qa
mkdir -p "$evidence"
cp "$fixtures"/{cases.json,manifest.json} "$evidence/"
app=app/build/outputs/apk/debug/app-debug.apk
testapk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
sha256sum "$app" "$testapk" > "$evidence/apk-hashes.txt"
"$adb" install "$app"
"$adb" install "$testapk"
for suffix in app test; do
    package="$pkg"; file="$app"
    if [[ "$suffix" == test ]]; then package="$pkg.test"; file="$testapk"; fi
    installed=$("$adb" shell pm path "$package" | tr -d '\r' | sed -n 's/^package://p')
    test -n "$installed"
    test "$("$adb" shell sha256sum "$installed" | awk '{print $1}')" = "$(sha256sum "$file" | awk '{print $1}')"
done
"$adb" shell svc wifi disable
"$adb" shell svc data disable
timeout 1200 "$adb" shell am instrument -w -r -e variant baseline "$pkg.test/com.conversor.clases.qa.M1BoundaryRunner" | tee "$evidence/instrumentation.txt"
grep -Fx 'INSTRUMENTATION_RESULT: m1_ab=PASS_CAPTURE_ONLY' "$evidence/instrumentation.txt"
grep -Fx 'INSTRUMENTATION_CODE: -1' "$evidence/instrumentation.txt"
remote=files/qa-m1-ab-baseline
"$adb" exec-out run-as "$pkg" cat "$remote/results.json" > "$evidence/results.json"
python3 - "$evidence/results.json" <<'PY' > "$RUNNER_TEMP/boundary-hashes.txt"
import json, re, sys
from pathlib import Path
for row in json.loads(Path(sys.argv[1]).read_text()):
    name=row['name']; digest=row['pcm_sha256']
    assert re.fullmatch(r'(boundary|noise|silence|repetition)(26|28)',name)
    assert re.fullmatch(r'[a-f0-9]{64}',digest)
    print(name,digest)
PY
while read -r name digest; do
    test "$("$adb" exec-out run-as "$pkg" cat "$remote/$name.f32le" | sha256sum | awk '{print $1}')" = "$digest"
done < "$RUNNER_TEMP/boundary-hashes.txt"
python3 qa/local/boundary_gate.py evaluate "$evidence/results.json" | tee "$evidence/comparison.json"

#!/usr/bin/env bash
set -Eeuo pipefail
adb="${1:?adb path}"
apks="${2:?APK directory}"
fixtures="${3:?fixtures}"
evidence="${4:?evidence directory}"
raw="${5:?temporary PCM directory}"
pkg=com.conversor.clases.parakeet.qa
mkdir -p "$evidence" "$raw"/{baseline,candidate}
cp "$apks"/{apk-hashes.txt,candidate-blobs.txt} "$evidence/"
cp "$fixtures/cases.json" "$evidence/"
cp "$fixtures/original/manifest.json" "$evidence/generator.json"
"$adb" shell svc wifi disable
"$adb" shell svc data disable
for variant in baseline candidate; do
    "$adb" install -r "$apks/$variant/app.apk"
    "$adb" install -r "$apks/$variant/test.apk"
    for suffix in app test; do
        package="$pkg"
        [[ "$suffix" == test ]] && package="$pkg.test"
        installed=$("$adb" shell pm path "$package" | tr -d '\r' | sed -n 's/^package://p')
        test -n "$installed"
        test "$("$adb" shell sha256sum "$installed" | awk '{print $1}')" = "$(sha256sum "$apks/$variant/$suffix.apk" | awk '{print $1}')"
    done
    timeout 1200 "$adb" shell am instrument -w -r -e variant "$variant" "$pkg.test/com.conversor.clases.qa.M1AbRunner" | tee "$evidence/$variant-instrumentation.txt"
    grep -Fx 'INSTRUMENTATION_RESULT: m1_ab=PASS_CAPTURE_ONLY' "$evidence/$variant-instrumentation.txt"
    grep -Fx 'INSTRUMENTATION_CODE: -1' "$evidence/$variant-instrumentation.txt"
    if [[ "$variant" == candidate ]]; then
        grep -Fx 'INSTRUMENTATION_RESULT: qa05_policy_probe=PASS_INJECTED_MARKERS_ONLY' "$evidence/$variant-instrumentation.txt"
    fi
    remote="files/qa-m1-ab-$variant"
    "$adb" exec-out run-as "$pkg" cat "$remote/results.json" > "$raw/$variant/results.json"
    cp "$raw/$variant/results.json" "$evidence/$variant-results.json"
    python3 - "$raw/$variant/results.json" <<'PY' > "$raw/$variant/names"
import json, re, sys
from pathlib import Path
for row in json.loads(Path(sys.argv[1]).read_text()):
    name=row['name']
    assert re.fullmatch(r'(tone|speech)(44100|48000)|silence|noise|boundary|repetition',name)
    print(name)
PY
    while IFS= read -r name; do
        "$adb" exec-out run-as "$pkg" cat "$remote/$name.f32le" > "$raw/$variant/$name.f32le"
    done < "$raw/$variant/names"
done
python3 qa/local/m1_ab.py evaluate "$fixtures/cases.json" "$raw/baseline" "$raw/candidate" | tee "$evidence/comparison.json"

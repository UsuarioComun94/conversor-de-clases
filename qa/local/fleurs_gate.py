#!/usr/bin/env python3
"""QA01: benchmark frozen public FLEURS input through the real Android route."""
import argparse
import json
from pathlib import Path

import benchmark
import media_gate

MP4_SHA = "5b058349f59087f3643ab79215858944003bd7866c7c733281f4aa4795f963a3"
REF_SHA = "835fb93a4f75e79c45f7b988ca7b33b2b7f0a8eb91e1d275663117e810215f95"
WAV_SHA = "4503cf978109d3263c48147f614e0a94d5d24a49a985bc3208d8dcb4d700df12"


def evaluate(fixture, reference, out, serial, apk):
    sha, require = media_gate.sha, media_gate.require
    require(sha(fixture) == MP4_SHA, "MP4 ajeno al corpus congelado")
    require(sha(reference) == REF_SHA, "Referencia ajena al corpus congelado")
    expected = reference.read_text(encoding="utf-8")
    require(len(benchmark.tokens(expected)) == 449, "Referencia incompatible")
    apk_sha = sha(apk)
    pipeline = media_gate.run_adb(serial, fixture, out, benchmark_mode=True)
    require(pipeline["case"] == "QA01" and pipeline["inputSha256"] == MP4_SHA, "Pipeline incorrecto")
    require(pipeline["apkSha256"] == apk_sha, "APK instalada no coincide")
    hypothesis = out / "transcription_partial.txt"
    require(sha(hypothesis) == pipeline["outputs"]["txt"], "TXT alterado")
    data = benchmark.score("QA01", expected, hypothesis.read_text(encoding="utf-8"))
    data.update({"input_sha256": MP4_SHA, "reference_sha256": REF_SHA,
                 "apk_sha256": apk_sha, "hypothesis_sha256": sha(hypothesis),
                 "scorer_sha256": sha(Path(benchmark.__file__)),
                 "normalization": "casefold-NFC-unicode-alphanumeric; no replacements",
                 "baseline_variant": "FLEURS_DEV_CI_48202312490",
                 "pipeline": pipeline, "data_source": "Google FLEURS es_419 dev, CC BY 4.0",
                 "source_url": "https://huggingface.co/datasets/google/fleurs",
                 "status": "NUMERIC_PASS_PENDING_HUMAN_REVIEW" if data["numeric_thresholds_pass"] else "NUMERIC_FAIL"})
    (out / "qa01-score.json").write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(data, ensure_ascii=False, indent=2))
    return 0 if data["numeric_thresholds_pass"] else 2


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("fixture", type=Path)
    parser.add_argument("reference", type=Path)
    parser.add_argument("evidence", type=Path)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--apk", required=True, type=Path)
    args = parser.parse_args()
    raise SystemExit(evaluate(args.fixture, args.reference, args.evidence, args.serial, args.apk))


if __name__ == "__main__":
    main()

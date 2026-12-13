"""Compare the pinned Android ONNX Runtime distribution with the pinned sherpa AAR."""
import argparse
import hashlib
import json
from pathlib import Path
import zipfile

AAR_SHA = "0012d9a28f15bd6fb966b62b70a75da3990512fdccce28b83098248ce4be1698"
ORT_SHA = "defade26209f72cf4fa9769b18052c842833d6bef12924595d26f03b995548ca"
MEMBER = "jni/arm64-v8a/libonnxruntime.so"


def digest(stream):
    h = hashlib.sha256()
    for chunk in iter(lambda: stream.read(1024 * 1024), b""):
        h.update(chunk)
    return h.hexdigest()


def file_digest(path):
    with path.open("rb") as stream:
        return digest(stream)


def inspect(path, expected):
    actual = file_digest(path)
    if actual != expected:
        raise ValueError("Archive SHA256 mismatch: " + path.name)
    with zipfile.ZipFile(path) as z:
        names = z.namelist()
        if len(names) != len(set(names)) or MEMBER not in names:
            raise ValueError("Duplicate entries or missing ARM64 ONNX Runtime")
        with z.open(MEMBER) as stream:
            if stream.read(4) != b"\x7fELF":
                raise ValueError("Not an ELF binary")
        with z.open(MEMBER) as stream:
            native_sha = digest(stream)
        return {"archive_sha256": actual, "native_sha256": native_sha,
                "native_bytes": z.getinfo(MEMBER).file_size,
                "native_members": sorted(n for n in names if n.startswith("jni/arm64-v8a/") and n.endswith(".so")),
                "notice_members": sorted(n for n in names if any(k in n.lower() for k in ("license", "notice", "copyright")))}


def compare(aar, ort):
    left, right = inspect(aar, AAR_SHA), inspect(ort, ORT_SHA)
    matches = left["native_sha256"] == right["native_sha256"]
    return {"status": "EXACT_NATIVE_MATCH" if matches else "NATIVE_MATCH_UNPROVEN",
            "aar": left, "onnxruntime_zip": right, "licenses_approved": False,
            "publication_authorized": False}


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("aar", type=Path)
    p.add_argument("onnxruntime_zip", type=Path)
    args = p.parse_args()
    report = compare(args.aar, args.onnxruntime_zip)
    print(json.dumps(report, indent=2))
    return 0 if report["status"] == "EXACT_NATIVE_MATCH" else 2


if __name__ == "__main__":
    raise SystemExit(main())

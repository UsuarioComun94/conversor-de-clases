"""Create local RC evidence from an APK; never publish or approve a release."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import zipfile

ASSETS = {
    "encoder.int8.onnx": "5f9e77e3bb2a540413815921b3bdb061e260ab33507cfe7723ada07a42e3fa82",
    "decoder.int8.onnx": "6459be92577be074cf99e6636232331561e15f9b4939fa0e0b3a30c3339d9a39",
    "joiner.int8.onnx": "3f043b74924f86c5826fe6d873207cc8bda4a95981ce9b8d2dad8032f701bcaf",
    "tokens.txt": "d58544679ea4bc6ac563d1f545eb7d474bd6cfa467f0a6e2c1dc1c7d37e3c35d",
}

def digest(stream):
    h = hashlib.sha256()
    for block in iter(lambda: stream.read(1024 * 1024), b""):
        h.update(block)
    return h.hexdigest()

def require(ok, message):
    if not ok:
        raise ValueError(message)

def inspect(apk, sdk_tools, expected_cert, version_code, version_name, commit):
    require(re.fullmatch(r"[a-f0-9]{64}", expected_cert), "Invalid certificate fingerprint")
    require(re.fullmatch(r"[a-f0-9]{40}", commit), "Invalid source commit")
    cert = subprocess.check_output([str(sdk_tools / "apksigner"), "verify", "--print-certs", str(apk)], text=True)
    signers = re.findall(r"Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]+)", cert)
    require([s.lower() for s in signers] == [expected_cert], "Unexpected signing certificate")
    badging = subprocess.check_output([str(sdk_tools / "aapt2"), "dump", "badging", str(apk)], text=True)
    package = re.search(r"^package: name='([^']+)' versionCode='([^']+)' versionName='([^']+)'", badging, re.M)
    require(package and package.groups() == ("com.conversor.clases.parakeet", str(version_code), version_name), "Wrong package or version")
    require("application-debuggable" not in badging, "Debuggable APK rejected")
    require("sdkVersion:'26'" in badging and "targetSdkVersion:'35'" in badging, "SDK mismatch")
    with zipfile.ZipFile(apk) as z:
        names = z.namelist()
        require(len(names) == len(set(names)), "Duplicate ZIP entries")
        abis = sorted({n.split("/")[1] for n in names if n.startswith("lib/") and n.endswith(".so")})
        require(abis == ["arm64-v8a"], "Unexpected ABI")
        for name, expected in ASSETS.items():
            with z.open("assets/models/parakeet_ultra/" + name) as stream:
                require(digest(stream) == expected, "Model hash mismatch: " + name)
        for name in ("NOTICE.txt", "SHERPA-APACHE-2.0.txt", "ONNXRUNTIME-MIT.txt", "ONNXRUNTIME-THIRD-PARTY.txt"):
            require(z.getinfo("assets/licenses/" + name).file_size > 0, "License asset missing")
        native = sorted(n for n in names if n.startswith("lib/") and n.endswith(".so"))
    with apk.open("rb") as stream:
        apk_sha = digest(stream)
    return dict(status="LOCAL_SIGNED_RC_NOT_APPROVED", source_commit=commit,
        package="com.conversor.clases.parakeet", version_code=version_code, version_name=version_name,
        apk_sha256=apk_sha, apk_bytes=apk.stat().st_size, certificate_sha256=expected_cert,
        assets_sha256=ASSETS, native_libraries=native, abis=abis,
        licenses_approved=False, qa_approved=False, publication_authorized=False)

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("apk", type=Path)
    p.add_argument("tools", type=Path)
    p.add_argument("expected_cert")
    p.add_argument("version_code", type=int)
    p.add_argument("version_name")
    p.add_argument("commit")
    p.add_argument("output", type=Path)
    a = p.parse_args()
    result = inspect(a.apk, a.tools, a.expected_cert, a.version_code, a.version_name, a.commit)
    with a.output.open("x", encoding="utf-8") as out:
        json.dump(result, out, indent=2)
        out.write("\n")
    print("LOCAL_SIGNED_RC_NOT_APPROVED:", result["apk_sha256"])

if __name__ == "__main__":
    main()

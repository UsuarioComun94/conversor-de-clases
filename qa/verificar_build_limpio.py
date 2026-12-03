r"""M0: reproducir la compilación desde un clon remoto, sin modificar D:\CU.
Python 3.10+, Windows, GitHub CLI autenticado, JDK 17 y Android SDK 36.
No instala la APK ni publica archivos. Detenerse si una dependencia no coincide.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import urllib.request
import zipfile

REPO = "UsuarioComun94/conversor-de-clases"
REV = "ee62c20c48abbd58972e9c7852acb04c30209d06"
MODEL = Path("app/src/main/assets/models/parakeet_ultra")
AAR = Path("app/libs/sherpa-onnx-1.13.6.aar")
PINNED = {
    MODEL / "encoder.int8.onnx": (881596722, "5f9e77e3bb2a540413815921b3bdb061e260ab33507cfe7723ada07a42e3fa82"),
    MODEL / "decoder.int8.onnx": (47233744, "6459be92577be074cf99e6636232331561e15f9b4939fa0e0b3a30c3339d9a39"),
    MODEL / "joiner.int8.onnx": (25286331, "3f043b74924f86c5826fe6d873207cc8bda4a95981ce9b8d2dad8032f701bcaf"),
    AAR: (None, "0012d9a28f15bd6fb966b62b70a75da3990512fdccce28b83098248ce4be1698"),
}
TOKEN_URL = "https://huggingface.co/PiterQ/parakeet-ultra-sherpa-onnx-int8/resolve/" + REV + "/tokens.txt"

def digest(stream):
    h = hashlib.sha256()
    for chunk in iter(lambda: stream.read(1024 * 1024), b""):
        h.update(chunk)
    return h.hexdigest()

def file_hash(path):
    with path.open("rb") as f:
        return digest(f)

def run(args, cwd=None, env=None):
    subprocess.run(args, cwd=cwd, env=env, check=True)

def capture(args, cwd):
    return subprocess.check_output(args, cwd=cwd, text=True).strip()

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--source", type=Path, default=Path(r"D:\CU"))
    p.add_argument("--destination", type=Path, default=Path(r"D:\CC-Clean"))
    a = p.parse_args()
    src, dst = a.source.resolve(), a.destination.resolve()
    if os.name != "nt":
        raise RuntimeError("Este procedimiento requiere Windows.")
    if dst.exists() or src == dst or src in dst.parents:
        raise RuntimeError("Destino debe ser nuevo y estar fuera del proyecto original.")
    if not src.is_dir():
        raise RuntimeError("Proyecto original no encontrado.")
    sdk = Path(os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or str(Path(os.environ["LOCALAPPDATA"]) / "Android/Sdk"))
    jdk = Path(os.environ.get("JAVA_HOME") or r"C:\Program Files\Microsoft\jdk-17.0.20.101-hotspot")
    java = jdk / "bin/java.exe"
    if not java.is_file() or not (sdk / "platforms/android-36/android.jar").is_file():
        raise RuntimeError("Falta JDK o Android SDK 36; configurar JAVA_HOME y ANDROID_HOME.")
    if not (sdk / "build-tools/36.0.0").is_dir():
        raise RuntimeError("Falta Android Build Tools 36.0.0.")
    if shutil.disk_usage(dst.parent).free < 5 * 1024**3:
        raise RuntimeError("Se requieren al menos 5 GiB libres en el destino.")
    verified = {}
    for rel, (size, sha) in PINNED.items():
        f = src / rel
        if not f.is_file() or (size is not None and f.stat().st_size != size) or file_hash(f) != sha:
            raise RuntimeError(f"Dependencia ausente o incorrecta: {rel}")
        verified[rel.as_posix()] = sha
        print(f"OK: {rel}", flush=True)
    tokens = src / MODEL / "tokens.txt"
    if not tokens.is_file():
        raise RuntimeError("Falta tokens.txt")
    with urllib.request.urlopen(TOKEN_URL, timeout=60) as response:
        canonical = response.read(200001)
    if not 90000 <= len(canonical) <= 100000 or tokens.read_bytes() != canonical:
        raise RuntimeError("tokens.txt no coincide con la revisión fijada.")
    verified[(MODEL / "tokens.txt").as_posix()] = hashlib.sha256(canonical).hexdigest()
    print("OK: tokens.txt coincide con revisión publicada", flush=True)
    run(["gh", "repo", "clone", REPO, str(dst), "--", "--single-branch", "--branch", "main"])
    for rel, sha in verified.items():
        target = dst / rel
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(src / rel, target)
        if file_hash(target) != sha:
            raise RuntimeError(f"Error de copia: {rel}")
    commit = capture(["git", "rev-parse", "HEAD"], dst)
    env = dict(os.environ, JAVA_HOME=str(jdk), ANDROID_HOME=str(sdk), ANDROID_SDK_ROOT=str(sdk))
    env["PATH"] = str(jdk / "bin") + os.pathsep + env.get("PATH", "")
    log = dst / "compilacion_limpia.log"
    print("Compilando desde clon remoto; log:", log, flush=True)
    with log.open("wb") as f:
        result = subprocess.run([str(java), "-classpath", "gradle/wrapper/gradle-wrapper.jar", "org.gradle.wrapper.GradleWrapperMain", ":app:assembleDebug", "--no-daemon", "--stacktrace"], cwd=dst, env=env, stdout=f, stderr=subprocess.STDOUT)
    if result.returncode:
        print(log.read_text(encoding="utf-8", errors="replace")[-12000:])
        raise RuntimeError(f"Gradle devolvió {result.returncode}")
    apk = dst / "app/build/outputs/apk/debug/app-debug.apk"
    if not apk.is_file():
        raise RuntimeError("Gradle terminó sin APK.")
    with zipfile.ZipFile(apk) as z:
        for rel, sha in verified.items():
            if not rel.startswith(MODEL.as_posix() + "/"):
                continue
            asset = "assets/" + rel.split("/assets/", 1)[1]
            with z.open(asset) as f:
                if digest(f) != sha:
                    raise RuntimeError(f"Asset de APK incorrecto: {asset}")
    report = {"status": "BUILD_VERIFIED", "commit": commit, "apk": str(apk), "apk_sha256": file_hash(apk), "apk_bytes": apk.stat().st_size, "dependencies": verified, "model_revision": REV}
    data = json.dumps(report, indent=2)
    (dst / "m0_resultado.json").write_text(data + "\n", encoding="utf-8")
    print(data)

if __name__ == "__main__":
    try:
        main()
    except Exception as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        sys.exit(1)

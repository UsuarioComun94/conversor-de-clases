#!/usr/bin/env python3
"""Conversor M1.1 offline local media test; never launches Actions or modifies users' data."""
import argparse
import hashlib
import json
import math
import re
import subprocess
import tempfile
import time
import unicodedata
import xml.etree.ElementTree as ET
from pathlib import Path

from uri_gate import persisted_read_records, selected_fixture
from result_gate import scan_result_cards, result_swipe

PKG = "com.conversor.clases.parakeet.qa"
NAME = "Conversor_QA_M11.mp4"
PHRASE = "Esta es una prueba de transcripción de audio."
FIXTURE = (("voice", NAME), ("no_audio", "SinAudio_QA.mp4"), ("non_aac", "NoAAC_QA.mkv"), ("corrupt", "Corrupto_QA.mp4"))

def call(*args, timeout=45):
    return subprocess.run([str(a) for a in args], check=True, capture_output=True, timeout=timeout).stdout

def media(path):
    data = json.loads(call("ffprobe", "-v", "error", "-show_streams", "-show_format", "-of", "json", path))
    audio = [s for s in data["streams"] if s["codec_type"] == "audio"]
    video = [s for s in data["streams"] if s["codec_type"] == "video"]
    return audio, video, data["format"]

def sha(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()

def require(condition, message):
    if not condition:
        raise ValueError(message)

def make_fixtures(folder, wav=None):
    folder.mkdir(parents=True, exist_ok=True)
    paths = {kind: folder / name for kind, name in FIXTURE}
    require(not any(p.exists() for p in paths.values()), "Usá un directorio sin fixtures previas")
    with tempfile.TemporaryDirectory() as d:
        if not wav:
            wav = Path(d) / "voice.wav"
            call("espeak-ng", "-v", "es", "-s", "135", "-w", wav, PHRASE)
        base = ["ffmpeg", "-nostdin", "-v", "error", "-n", "-f", "lavfi", "-i", "color=c=black:s=320x240:r=25"]
        call(*base, "-i", wav, "-map", "0:v:0", "-map", "1:a:0", "-c:v", "mpeg4", "-ac", 2, "-ar", 44100,
             "-c:a", "aac", "-shortest", paths["voice"])
        call(*base, "-t", "1", "-c:v", "mpeg4", "-an", paths["no_audio"])
        call(*base, "-f", "lavfi", "-i", "sine=frequency=440:sample_rate=44100:duration=2",
             "-map", "0:v:0", "-map", "1:a:0", "-c:v", "mpeg4", "-c:a", "pcm_s16le", "-shortest", paths["non_aac"])
    with paths["corrupt"].open("xb") as out:
        out.write(b"not a valid MP4; synthetic QA fixture\n")
    audio, video, _ = media(paths["voice"])
    require(len(video) == len(audio) == 1 and audio[0]["codec_name"] == "aac", "Fixture principal no es MP4 audiovisual AAC")
    require(audio[0]["sample_rate"] == "44100" and audio[0]["channels"] == 2, "Fixture no exige remuestreo y downmix")
    audio, video, _ = media(paths["no_audio"])
    require(not audio and len(video) == 1, "Caso sin audio incorrecto")
    audio, video, _ = media(paths["non_aac"])
    require(len(video) == len(audio) == 1 and audio[0]["codec_name"] == "pcm_s16le", "Caso no AAC incorrecto")
    try:
        media(paths["corrupt"])
    except subprocess.CalledProcessError:
        pass
    else:
        raise ValueError("ffprobe aceptó la fixture corrupta")
    manifest = {"files": {k: {"file": p.name, "sha256": sha(p)} for k, p in paths.items()}}
    print(json.dumps(manifest, ensure_ascii=False, indent=2))
    return paths["voice"]

def normalize(s):
    n = unicodedata.normalize("NFD", s.casefold())
    s = "".join(c for c in n if not unicodedata.combining(c))
    return re.findall(r"[a-z0-9]+", s)

def duration(audio, container):
    s = float(audio.get("duration") or container["duration"])
    require(math.isfinite(s) and s > 0, "Duración inválida")
    return s

def verify(fixture, out, *, synthetic=True):
    source, video, sf = media(fixture)
    require(len(source) == len(video) == 1 and source[0]["codec_name"] == "aac", "Entrada no es el MP4 AAC esperado")
    files = {"txt": out / "transcription_partial.txt", "m4a": out / "audio_result.m4a", "segments": out / "qa_segmentos.jsonl"}
    transcript = files["txt"].read_text(encoding="utf-8")
    if synthetic:
        require("\ufffd" not in transcript and not re.search(r"(?:<[^<>\n]+>|\[unk(?:nown)?\])", transcript, re.I), "TXT contiene caracteres reemplazados o tokens internos")
        require(normalize(transcript) == normalize(PHRASE), "El TXT no coincide con la referencia sintética normalizada")
    audio, output_video, of = media(files["m4a"])
    require(len(audio) == 1 and not output_video and audio[0]["codec_name"] == "aac" and "m4a" in of["format_name"].split(","), "La salida no es M4A AAC de solo audio")
    require(audio[0]["sample_rate"] == source[0]["sample_rate"] and audio[0]["channels"] == source[0]["channels"], "La pista extraída cambió tasa o canales")
    expected = duration(source[0], sf)
    actual = duration(audio[0], of)
    require(abs(expected - actual) <= .15, f"Diferencia de duración superior a 150 ms: {expected} vs {actual}")
    call("ffmpeg", "-nostdin", "-v", "error", "-xerror", "-i", files["m4a"], "-f", "null", "-")
    rows = [json.loads(line) for line in files["segments"].read_text(encoding="utf-8").splitlines()]
    require(bool(rows), "No se registraron bloques del servicio")
    previous = 0
    for i, row in enumerate(rows, 1):
        end = row["endMs"]
        require(row["block"] == i and row["startMs"] == previous and isinstance(end, int) and end > previous,
                f"Bloque no contiguo: {i}")
        require(row["timestampSource"] == "chunk_bounds_not_word_timestamps", "Origen de timestamps inesperado")
        require(isinstance(row["text"], str), "Bloque sin texto válido")
        previous = end
    require(abs(previous / 1000 - expected) <= .15, "La cobertura de bloques no coincide con la pista de audio")
    if synthetic:
        compare = normalize
    else:
        from benchmark import tokens as compare
    require(compare(" ".join(r["text"] for r in rows)) == compare(transcript), "No coincide el TXT con los bloques")
    return {"inputSha256": sha(fixture), "outputs": {k: sha(p) for k, p in files.items()}, "blocks": len(rows),
            "sourceAudioSeconds": expected, "outputAudioSeconds": actual, "transcript": transcript.strip()}

def by_text(xml, match):
    root = ET.fromstring(xml)
    for node in root.iter("node"):
        if node.get("enabled") != "true" or not match(node.get("text") or "", node.get("content-desc") or ""):
            continue
        coords = tuple(map(int, re.findall(r"\d+", node.get("bounds") or "")))
        if len(coords) == 4 and coords[2] > coords[0] and coords[3] > coords[1]:
            return (coords[0] + coords[2]) // 2, (coords[1] + coords[3]) // 2
    return None

def poll(step, seconds, description, interval=.8):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        value = step()
        if value:
            return value
        time.sleep(interval)
    raise TimeoutError(description)

def persistent_read_grant(dump):
    records = persisted_read_records(dump, PKG)
    return records[0] if records else None

def run_adb(serial, fixture, out, *, benchmark_mode=False):
    out.mkdir(parents=True, exist_ok=False)
    name = "Conversor_QA_FLEURS.mp4" if benchmark_mode else NAME
    require(fixture.is_file() and fixture.name == name, f"Se requiere {name}")
    def adb(*args, timeout=30):
        return call("adb", "-s", serial, *args, timeout=timeout)
    def shell(*args):
        return adb("shell", *args).decode("utf-8", errors="replace")
    def capture(relative):
        return adb("exec-out", "run-as", PKG, "cat", relative)
    def dump():
        shell("uiautomator", "dump", "/sdcard/conversor-qa-m11-ui.xml")
        xml = shell("cat", "/sdcard/conversor-qa-m11-ui.xml")
        (out / "last-ui.xml").write_text(xml, encoding="utf-8")
        return xml
    def tap(match, seconds=15):
        xy = poll(lambda: by_text(dump(), match), seconds, "No se encontró control de interfaz")
        shell("input", "tap", *xy)

    require(adb("get-state").strip() == b"device", "Dispositivo desconectado")
    require(shell("getprop", "ro.kernel.qemu").strip() == "1", "Solo se admite un emulador QA nuevo")
    require(shell("getprop", "ro.build.version.sdk").strip() == "35", "Usá el perfil remoto aprobado API 35")
    require("arm64-v8a" in shell("getprop", "ro.product.cpu.abilist").strip().split(","), "Sin compatibilidad ARM64")
    require(shell("run-as", PKG, "id").startswith("uid="), "Instalá el APK depurable QA con pesos")
    for relative in ("transcription_partial.txt", "audio_result.m4a", "qa_segmentos.jsonl", "transcription_previous.txt"):
        status = shell("run-as", PKG, "sh", "-c", "'if [ -e files/" + relative + " ]; then echo present; fi'")
        require(status.strip() != "present", "El APK ya contiene resultados; usá un emulador desechable limpio")
    def read_grants(phase):
        raw = shell("dumpsys", "activity", "permissions")
        (out / f"uri-grants-{phase}.txt").write_text(raw, encoding="utf-8")
        require("ACTIVITY MANAGER URI PERMISSIONS" in raw, "No se obtuvo el volcado de ActivityManager")
        return persisted_read_records(raw, PKG)

    require(not read_grants("before"), "El APK ya tiene permisos persistidos; usá un emulador limpio")
    pkg_path = [p.split("package:", 1)[1] for p in shell("pm", "path", PKG).splitlines() if p.startswith("package:")]
    require(len(pkg_path) == 1 and pkg_path[0].endswith("/base.apk"), "Se requiere la APK QA monolítica")
    apk_sha = shell("sha256sum", pkg_path[0]).split()[0]
    require(bool(re.fullmatch("[a-f0-9]{64}", apk_sha)), "No fue posible verificar el hash de la APK")
    shell("pm", "grant", PKG, "android.permission.POST_NOTIFICATIONS")
    remote = "/sdcard/Download/" + name
    require(name not in shell("ls", "/sdcard/Download"), "Ya existe la fixture remota")
    adb("push", fixture, remote)
    require(shell("sha256sum", remote).split()[0] == sha(fixture), "La fixture remota no coincide con el origen")
    shell("am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE", "-d", "file://" + remote)
    shell("am", "start", "-W", "-n", PKG + "/com.conversor.clases.MainActivity")
    tap(lambda t, d: "Elegir video" in t)
    # Algunos perfiles abren en Recientes: primero intentar archivo visible;
    # si no está, navegar al proveedor Descargas desde el menú de DocumentsUI.
    match = lambda t, d: t == name or d == name
    if by_text(dump(), match) is None:
        tap(lambda t, d: d in {"Show roots", "Mostrar raíces", "Abrir desde", "Open from"} or t in {"Recientes", "Recent"})
        tap(lambda t, d: t in {"Downloads", "Descargas"} or d in {"Downloads", "Descargas"})
    tap(match, seconds=25)
    poll(lambda: selected_fixture(dump(), PKG, name), 20, "No aparece la selección en MainActivity")
    try:
        records = poll(lambda: read_grants("after"), 15, "No se acreditó permiso URI persistido de lectura")
        require(len(records) == 1, "Permisos persistentes ambiguos en instalación nueva")
        (out / "uri_grant.txt").write_text(records[0] + "\n", encoding="utf-8")
    except (TimeoutError, ValueError, subprocess.SubprocessError):
        try:
            (out / "uri-grant-diagnostic.log").write_bytes(adb("logcat", "-d", "-t", "400"))
        except (subprocess.SubprocessError, OSError):
            pass
        raise
    tap(lambda t, d: t in {"Ambos", "✓ Ambos"})
    process_match = lambda t, d: "Procesar clase" in t
    if by_text(dump(), process_match) is None:
        sizes = re.findall(r"(\d+)x(\d+)", shell("wm", "size"))
        require(bool(sizes), "No se pudo medir pantalla para desplazar la UI")
        width, height = map(int, sizes[-1])
        for _ in range(4):
            if by_text(dump(), process_match) is not None:
                break
            shell("input", "swipe", str(width // 2), str(height * 4 // 5), str(width // 2), str(height // 4), "400")
            time.sleep(.6)
    tap(process_match)
    seen = set()
    swipes = 0

    def ready():
        nonlocal swipes
        xml = dump()
        (out / "last-ui.xml").write_text(xml, encoding="utf-8")
        if "No se pudo iniciar:" in xml or 'text="Error: ' in xml:
            raise RuntimeError("La actividad informó un error; consultar last-ui.xml")
        visible = scan_result_cards(xml, PKG)
        for kind in visible - seen:
            (out / f"result-{kind.lower()}-ui.xml").write_text(xml, encoding="utf-8")
        seen.update(visible)
        if seen == {"TXT", "M4A"}:
            return True
        gesture = result_swipe(xml, PKG, seen)
        if gesture and swipes < 6:
            shell("input", "swipe", *gesture)
            swipes += 1
            time.sleep(.6)
        return False
    try:
        poll(ready, 1200 if benchmark_mode else 270, "No aparecieron ambas salidas", interval=4 if benchmark_mode else .8)
    finally:
        try:
            (out / "service.log").write_bytes(adb("logcat", "-d", "-s", "ConversorClases:I"))
        except (subprocess.SubprocessError, OSError):
            pass
    for name in ("transcription_partial.txt", "audio_result.m4a", "qa_segmentos.jsonl"):
        (out / name).write_bytes(capture("files/" + name))
    require("TRANSCRIPCION_FIN" in (out / "service.log").read_text(encoding="utf-8"), "Falta cierre del servicio en log")
    result = verify(fixture, out, synthetic=not benchmark_mode)
    result.update({"case": "QA01" if benchmark_mode else "M1.1", "deviceSerial": serial, "api": 35, "apkSha256": apk_sha, "route": "DocumentsUI → MainActivity → M4A + TranscriptionService → TXT"})
    if benchmark_mode:
        result.pop("transcript")
    (out / ("qa01-pipeline.json" if benchmark_mode else "m11-pass.json")).write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print("QA01_PIPELINE_COLLECTED" if benchmark_mode else "M11_PIPELINE_PASS")
    return result

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="command", required=True)
    fixtures = sub.add_parser("fixtures")
    fixtures.add_argument("directory", type=Path)
    fixtures.add_argument("--wav", type=Path, help="WAV de esta frase. Si falta se usa eSpeak NG en español.")
    for name in ("verify", "android"):
        subp = sub.add_parser(name)
        subp.add_argument("fixture", type=Path)
        subp.add_argument("evidence", type=Path)
        if name == "android":
            subp.add_argument("--serial", required=True)
    args = parser.parse_args()
    if args.command == "fixtures":
        make_fixtures(args.directory, args.wav)
    elif args.command == "verify":
        print(json.dumps(verify(args.fixture, args.evidence), ensure_ascii=False, indent=2))
    else:
        run_adb(args.serial, args.fixture, args.evidence)

if __name__ == "__main__":
    main()

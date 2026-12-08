#!/usr/bin/env python3
"""Reconstruct frozen FLEURS from local official archives; no network or ASR."""
import argparse
import hashlib
import json
import re
import subprocess
import tarfile
import tempfile
import unicodedata
import wave
from decimal import Decimal
from pathlib import Path, PurePosixPath
from float_patch import decode_wav

MANIFEST_SHA = '1fc58dc70016dcac9079580f57aaa47507698ed50efc16271bfd6d8afae91c65'
REFERENCE_SHA = '835fb93a4f75e79c45f7b988ca7b33b2b7f0a8eb91e1d275663117e810215f95'
HISTORICAL_MP4_SHA = '2fefe385ea06e9e8785d0cf8793fb82373f84d2391008f9f449b4f4bd692a88c'
RATE = 16000
GAP = 2880


def sha(path):
    with path.open('rb') as f:
        return hashlib.file_digest(f, 'sha256').hexdigest()


def require(ok, message):
    if not ok:
        raise ValueError(message)


def load_manifest(manifest, reference):
    require(sha(manifest) == MANIFEST_SHA, 'Manifiesto no coincide con el original')
    require(sha(reference) == REFERENCE_SHA, 'Referencia no coincide con el original')
    rows = json.loads(manifest.read_text(encoding='utf-8'))['segmentos']
    text = reference.read_text(encoding='utf-8')
    words = re.findall(r'[^\W_]+', unicodedata.normalize('NFC', text.casefold()))
    require(len(rows) == len({r['name'] for r in rows}) == len({r['id'] for r in rows}) == 20, 'Segmentos invalidos')
    require(len(words) == 449 and text.splitlines() == [r['text'] for r in rows], 'Referencia incompatible')
    position = 0
    for r in rows:
        require(re.fullmatch(r'\d+\.wav', r['name']), 'Nombre WAV invalido')
        require(Decimal(str(r['desde_s'])) * RATE == position, 'Inicio incompatible')
        position += r['samples']
        require(Decimal(str(r['hasta_s'])) * RATE == position, 'Fin incompatible')
        position += GAP
    require(position - GAP == 3449280, 'Duracion incompatible')
    return rows


def collect(rows, archives):
    wanted = {r['name']: r for r in rows}
    found = {}
    for archive in archives:
        with tarfile.open(archive, 'r|*') as tar:
            for member in tar:
                name = PurePosixPath(member.name).name
                if name not in wanted:
                    continue
                require(member.isfile() and name not in found, f'WAV ambiguo o no regular: {name}')
                require(0 < member.size <= 4 * wanted[name]['samples'] + 65536, f'Tamano WAV inesperado: {name}')
                raw = tar.extractfile(member).read()
                require(len(raw) == member.size, f'WAV truncado: {name}')
                pcm, codec = decode_wav(raw, wanted[name]['samples'], name)
                require(len(pcm) == 2 * wanted[name]['samples'], f'PCM truncado: {name}')
                found[name] = (pcm, hashlib.sha256(raw).hexdigest(), archive.name, codec)
    require(set(found) == set(wanted), 'Faltan WAV: ' + ', '.join(sorted(set(wanted) - set(found))))
    return found


def rebuild(manifest, reference, archives, output):
    rows = load_manifest(manifest, reference)
    require(not output.exists(), 'Directorio de salida ya existe')
    require(len({a.resolve() for a in archives}) == len(archives), 'Archivos duplicados')
    found = collect(rows, archives)
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=output.parent) as tmp:
        stage = Path(tmp) / 'result'
        stage.mkdir()
        wav = stage / 'fleurs.wav'
        mp4 = stage / 'fleurs.mp4'
        with wave.open(str(wav), 'wb') as w:
            w.setparams((1, 2, RATE, 0, 'NONE', 'not compressed'))
            for i, r in enumerate(rows):
                if i:
                    w.writeframes(b'\0' * (2 * GAP))
                w.writeframes(found[r['name']][0])
        subprocess.run(['ffmpeg', '-nostdin', '-v', 'error', '-n', '-f', 'lavfi', '-i', 'color=c=black:s=320x240:r=25', '-i', str(wav), '-map', '0:v:0', '-map', '1:a:0', '-c:v', 'mpeg4', '-c:a', 'aac', '-ar', str(RATE), '-ac', '1', '-shortest', str(mp4)], check=True)
        report = {'status': 'RECONSTRUCTED_NOT_ANDROID_VERIFIED', 'manifest_sha256': MANIFEST_SHA, 'reference_sha256': REFERENCE_SHA, 'archives': [{'name': a.name, 'sha256': sha(a)} for a in archives], 'segments': [{'name': r['name'], 'sha256': found[r['name']][1], 'archive': found[r['name']][2], 'source_codec': found[r['name']][3]} for r in rows], 'pcm_policy': 'Float32 finite [-1,1] to PCM16 round(x*32768), saturate +1; PCM16 unchanged; no resampling', 'wav_sha256': sha(wav), 'mp4_sha256': sha(mp4), 'ffmpeg': subprocess.check_output(['ffmpeg', '-version'], text=True).splitlines()[0]}
        report['matches_historical_reconstruction'] = report['mp4_sha256'] == HISTORICAL_MP4_SHA
        (stage / 'manifest.json').write_text(json.dumps(report, indent=2) + '\n', encoding='utf-8')
        stage.rename(output)
    return report


if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('manifest', type=Path)
    p.add_argument('reference', type=Path)
    p.add_argument('output', type=Path)
    p.add_argument('archives', nargs='+', type=Path)
    a = p.parse_args()
    print(json.dumps(rebuild(a.manifest, a.reference, a.archives, a.output), indent=2))

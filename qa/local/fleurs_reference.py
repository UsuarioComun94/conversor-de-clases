#!/usr/bin/env python3
"""Recover the original manifest and reference from official FLEURS es_419 dev.tsv."""
import argparse
import csv
import hashlib
import json
from pathlib import Path

MANIFEST_SHA = '1fc58dc70016dcac9079580f57aaa47507698ed50efc16271bfd6d8afae91c65'
REFERENCE_SHA = '835fb93a4f75e79c45f7b988ca7b33b2b7f0a8eb91e1d275663117e810215f95'
ORDER = (
    ('1635', '12716912110208003007.wav', 271680),
    ('1551', '809628312584936889.wav', 116160),
    ('1569', '9132359738133842351.wav', 154560),
    ('1565', '6301772384907442579.wav', 237120),
    ('1570', '12309249212943067327.wav', 152640),
    ('1562', '7617330369291194520.wav', 138240),
    ('1573', '15269603754875748715.wav', 223680),
    ('1633', '139282854823872998.wav', 163200),
    ('1595', '1724246153888262069.wav', 187200),
    ('1653', '2698432360255509236.wav', 260160),
    ('1571', '4262758442093652329.wav', 134400),
    ('1590', '9035598705266738316.wav', 172800),
    ('1627', '8780837405502012584.wav', 174720),
    ('1587', '563233278035086965.wav', 123840),
    ('1578', '4154247550451398216.wav', 142080),
    ('1652', '12832763676170496221.wav', 117120),
    ('1613', '14444456949745319932.wav', 224640),
    ('1515', '10576560181272987628.wav', 88320),
    ('1552', '15713060686889135136.wav', 108480),
    ('1564', '2691040502038487312.wav', 203520),
)


def digest(data):
    return hashlib.sha256(data).hexdigest()


def recover(tsv):
    expected = {name: (ident, samples) for ident, name, samples in ORDER}
    found = {}
    with tsv.open(encoding='utf-8', newline='') as stream:
        for row in csv.reader(stream, delimiter='\t', quoting=csv.QUOTE_NONE):
            if len(row) < 2 or row[1] not in expected:
                continue
            ident, name, samples = row[0], row[1], expected[row[1]][1]
            if len(row) != 7 or name in found or ident != expected[name][0] or row[5] != str(samples):
                raise ValueError(f'Fila TSV incompatible o duplicada: {name}')
            found[name] = row[2]
    if set(found) != set(expected):
        raise ValueError(f'Faltan filas TSV: {sorted(set(expected) - set(found))}')
    position = 0
    segments = []
    for ident, name, samples in ORDER:
        start = position
        position += samples
        segments.append({'id': ident, 'name': name, 'text': found[name], 'samples': samples,
                         'desde_s': start / 16000, 'hasta_s': position / 16000})
        position += 2880
    manifest = {'fuente': 'https://huggingface.co/datasets/google/fleurs/resolve/main/data/es_419/',
                'idioma': 'es_419', 'duracion_audio_segundos': (position - 2880) / 16000,
                'cantidad_voces': len(segments), 'segmentos': segments}
    manifest_bytes = json.dumps(manifest, ensure_ascii=False, indent=2).replace('\n', '\r\n').encode('utf-8')
    reference_bytes = ('\r\n'.join(s['text'] for s in segments) + '\r\n').encode('utf-8')
    if digest(manifest_bytes) != MANIFEST_SHA or digest(reference_bytes) != REFERENCE_SHA:
        raise ValueError('Los hashes de manifiesto/referencia no coinciden; no se cambia la referencia')
    return manifest_bytes, reference_bytes


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('tsv', type=Path)
    parser.add_argument('output', type=Path)
    args = parser.parse_args()
    manifest, reference = recover(args.tsv)
    args.output.mkdir(parents=True, exist_ok=False)
    (args.output / 'segmentos_fleurs.json').write_bytes(manifest)
    (args.output / 'referencia_es.txt').write_bytes(reference)
    print(json.dumps({'status': 'REFERENCE_MATCH', 'manifest_sha256': digest(manifest),
                      'reference_sha256': digest(reference), 'segments': len(ORDER)}, indent=2))


if __name__ == '__main__':
    main()

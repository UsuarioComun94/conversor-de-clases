"""Reproduce the isolated FIR and Chunker checks; no Android SDK or ASR required."""
import argparse
import hashlib
import json
import subprocess
import tempfile
from pathlib import Path

BASE = 'e665d0202fdff3fcf6d18f1e680be34278eb910cefc93a96976306cf76ab1c3c'
CANDIDATE = 'e8b8707c2e00b812791e74a1d79ecb563a6d59388eca0b553cd0c215ca3cbaa5'


def extract(path, name, expected):
    source = path.read_text(encoding='utf-8')
    marker = '    internal class Chunker('
    rate = '    private const val OUTPUT_RATE = 16_000'
    if source.count(marker) != 1 or source.count(rate) != 1:
        raise ValueError('Unexpected decoder layout')
    chunk = source[source.index(marker):source.rindex('\n}')]
    if hashlib.sha256(chunk.encode()).hexdigest() != expected:
        raise ValueError('Chunker SHA mismatch')
    return f'package com.conversor.clases\n\nobject {name} {{\n{rate}\n{chunk}\n}}\n'


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('baseline', type=Path)
    p.add_argument('candidate', type=Path)
    p.add_argument('filter', type=Path)
    a = p.parse_args()
    here = Path(__file__).resolve().parent
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        baseline = root / 'BaselineDecoder.kt'
        candidate = root / 'StreamingPcmDecoder.kt'
        baseline.write_text(extract(a.baseline, 'BaselineDecoder', BASE), encoding='utf-8')
        candidate.write_text(extract(a.candidate, 'StreamingPcmDecoder', CANDIDATE), encoding='utf-8')
        results = {}
        for label, sources in [('filter', [a.filter, here / 'AntialiasHostCheck.kt']),
                               ('integration', [a.filter, baseline, candidate, here / 'AntialiasIntegrationCheck.kt'])]:
            jar = root / f'{label}.jar'
            subprocess.run(['kotlinc', *map(str, sources), '-include-runtime', '-d', str(jar)], check=True, timeout=120)
            result = subprocess.run(['java', '-jar', str(jar)], capture_output=True, text=True, check=True, timeout=60)
            results[label] = json.loads(result.stdout)
    print(json.dumps(results, indent=2, allow_nan=False))


if __name__ == '__main__':
    main()

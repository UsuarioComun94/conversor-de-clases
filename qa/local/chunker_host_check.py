"""Compile and exercise the original pure Kotlin Chunker without Android or ASR."""
import argparse
import hashlib
import json
import subprocess
import tempfile
from pathlib import Path


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('source', type=Path)
    p.add_argument('--expected-chunker-sha', required=True)
    a = p.parse_args()
    raw = a.source.read_bytes()
    source = raw.decode('utf-8')
    marker = '    internal class Chunker('
    rate = '    private const val OUTPUT_RATE = 16_000'
    if source.count(marker) != 1 or source.count(rate) != 1 or not source.rstrip().endswith('\n    }\n}'):
        raise ValueError('Unexpected decoder layout; review extraction')
    chunk = source[source.index(marker):source.rindex('\n}')]
    digest = hashlib.sha256(chunk.encode()).hexdigest()
    if digest != a.expected_chunker_sha:
        raise ValueError('Chunker SHA mismatch')
    harness = Path(__file__).with_name('ChunkerHostCheck.kt')
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        kt = root / 'StreamingPcmDecoder.kt'
        kt.write_text('object StreamingPcmDecoder {\n' + rate + '\n' + chunk + '\n}\n', encoding='utf-8')
        jar = root / 'check.jar'
        subprocess.run(['kotlinc', str(kt), str(harness), '-include-runtime', '-d', str(jar)], check=True, timeout=120)
        result = subprocess.run(['java', '-jar', str(jar)], capture_output=True, text=True, timeout=30)
        if result.returncode:
            raise RuntimeError(result.stderr or result.stdout)
        result.check_returncode()
        report = json.loads(result.stdout)
    report.update(chunker_sha256=digest, source_file_sha256=hashlib.sha256(raw).hexdigest(),
                  harness_sha256=hashlib.sha256(harness.read_bytes()).hexdigest(),
                  scope='Pure Kotlin class only; no MediaCodec, channel mixing, service, ASR or physical Android')
    print(json.dumps(report, indent=2))


if __name__ == '__main__':
    main()

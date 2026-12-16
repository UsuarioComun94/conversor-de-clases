"""Verify and preserve native build notices without authorizing distribution."""
import argparse
import hashlib
import io
import json
import os
from pathlib import Path, PurePosixPath
import tempfile
import zipfile

PREFIX = 'no-tts-evidence/dependencies/'
EXPECTED = {'asio', 'eigen', 'hclust_cpp', 'json', 'kaldi_decoder', 'kaldi_native_fbank',
            'kaldifst', 'kissfft', 'openfst', 'simple-sentencepiece', 'websocketpp'}
TARGETS = {'sherpa-onnx-core', 'sherpa-onnx-c-api', 'sherpa-onnx-cxx-api', 'sherpa-onnx-jni'}


def require(ok, message):
    if not ok:
        raise ValueError(message)


def sha(raw):
    return hashlib.sha256(raw).hexdigest()


def archive(source, expected, output):
    require(not output.exists() and not output.is_symlink(), 'Output exists')
    require(source.stat().st_size <= 32 * 1024 * 1024, 'Unexpected archive size')
    raw = source.read_bytes()
    require(sha(raw) == expected, 'Evidence ZIP hash mismatch')
    items = {}
    with zipfile.ZipFile(io.BytesIO(raw)) as z:
        names = z.namelist()
        require(len(names) == len(set(names)), 'Duplicate ZIP member')
        def read(name):
            require(z.getinfo(name).file_size <= 2 * 1024 * 1024, 'Oversized member')
            return z.read(name)
        inventory = json.loads(read(PREFIX + 'inventory.json'))
        require(inventory['status'] == 'BUILD_DEPENDENCY_EVIDENCE_ONLY' and inventory['licenses_approved'] is False and inventory['tts_configured_off'] is True, 'Unexpected inventory state')
        require(set(inventory['dependencies']) == EXPECTED and set(inventory['link_commands']) == TARGETS, 'Unexpected dependency set')
        for dep, notices in inventory['dependencies'].items():
            require(notices, 'Empty notices: ' + dep)
            for row in notices:
                rel = row['path']
                require(isinstance(rel, str) and rel and '\\' not in rel and not PurePosixPath(rel).is_absolute() and all(p not in ('', '.', '..') for p in rel.split('/')), 'Unsafe notice path')
                name = 'notices/' + dep + '/' + rel
                require(name not in items, 'Duplicate notice path')
                data = read(PREFIX + name)
                require(len(data) == row['bytes'] and sha(data) == row['sha256'], 'Notice hash mismatch: ' + name)
                items[name] = data
        for target, row in inventory['link_commands'].items():
            require(sha(read(PREFIX + 'links/' + target + '.txt')) == row['sha256'], 'Link command hash mismatch: ' + target)
        require({n.removeprefix(PREFIX) for n in names if n.startswith(PREFIX + 'notices/')} == set(items), 'Uninventoried notice files')
    report = {'status': 'NATIVE_NOTICE_ARCHIVE_ONLY', 'source_zip_sha256': expected, 'dependencies': sorted(EXPECTED),
              'notices': {name: sha(data) for name, data in sorted(items.items())}, 'verified_link_commands': sorted(TARGETS),
              'licenses_approved': False, 'publication_authorized': False,
              'limits': 'Preserves collected texts; not an exhaustive SBOM, legal conclusion, or evidence of APK packaging.'}
    items['inventory.json'] = (json.dumps(report, indent=2, sort_keys=True)+'\n').encode()
    require(output.parent.is_dir(), 'Output parent missing')
    fd, tmp = tempfile.mkstemp(dir=output.parent, prefix='.notice-', suffix='.zip')
    os.close(fd)
    try:
        with zipfile.ZipFile(tmp, 'w', compression=zipfile.ZIP_DEFLATED, compresslevel=9) as z:
            for name, data in sorted(items.items()):
                entry = zipfile.ZipInfo(name, date_time=(1980, 1, 1, 0, 0, 0))
                entry.compress_type = zipfile.ZIP_DEFLATED
                entry.external_attr = 0o100644 << 16
                z.writestr(entry, data)
        os.link(tmp, output)
    finally:
        Path(tmp).unlink(missing_ok=True)
    return report


if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('artifact', type=Path)
    p.add_argument('sha256')
    p.add_argument('output', type=Path)
    a = p.parse_args()
    print(json.dumps(archive(a.artifact, a.sha256, a.output), indent=2))

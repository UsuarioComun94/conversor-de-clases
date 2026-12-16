"""Collect build-time dependency notices and link commands; no license approval."""
import argparse
import hashlib
import json
import re
from pathlib import Path

EXPECTED = {'asio', 'eigen', 'hclust_cpp', 'json', 'kaldifst', 'kaldi_decoder',
            'kaldi_native_fbank', 'kissfft', 'openfst', 'simple-sentencepiece', 'websocketpp'}
TARGETS = {'sherpa-onnx-core', 'sherpa-onnx-c-api', 'sherpa-onnx-cxx-api', 'sherpa-onnx-jni'}
NOTICE = re.compile(r'^(?:license|licence|copying|copyright|notice)(?:[._-].*)?$', re.I)


def require(ok, message):
    if not ok:
        raise ValueError(message)


def collect(build, out):
    build = build.resolve(strict=True)
    require(not out.exists() and not out.is_symlink(), 'Evidence output already exists')
    require('SHERPA_ONNX_ENABLE_TTS:BOOL=OFF' in (build / 'CMakeCache.txt').read_text().splitlines(), 'TTS not disabled')
    deps = build / '_deps'
    require(deps.is_dir() and not deps.is_symlink(), 'Missing dependencies')
    roots = {p.name[:-4]: p for p in deps.glob('*-src')}
    require(set(roots) == EXPECTED, 'Dependency set differs: ' + str(sorted(set(roots) ^ EXPECTED)))
    files = {}
    inventory = {}
    for name, root in sorted(roots.items()):
        require(root.is_dir() and not root.is_symlink(), 'Invalid dependency root')
        candidates = [p for p in root.iterdir() if NOTICE.fullmatch(p.name) and p.is_file()]
        if name == 'asio' and (root / 'asio').is_dir() and not (root / 'asio').is_symlink():
            candidates.extend(p for p in (root / 'asio').iterdir() if NOTICE.fullmatch(p.name) and p.is_file())
        for sub in ('LICENSES', 'licenses'):
            directory = root / sub
            if directory.is_dir() and not directory.is_symlink():
                candidates.extend(p for p in directory.iterdir() if p.is_file())
        require(candidates, 'No root notices for ' + name)
        notices = []
        for path in sorted(set(candidates)):
            require(not path.is_symlink() and path.stat().st_size <= 2*1024*1024, 'Invalid notice file')
            raw = path.read_bytes()
            require(raw and b'\x00' not in raw, 'Invalid notice contents')
            relative = path.relative_to(root).as_posix()
            files['notices/' + name + '/' + relative] = raw
            notices.append({'path': relative, 'sha256': hashlib.sha256(raw).hexdigest(), 'bytes': len(raw)})
        inventory[name] = notices
    links = {}
    for path in sorted(build.rglob('link.txt')):
        if path.parent.name not in {t + '.dir' for t in TARGETS}:
            continue
        require(not path.is_symlink() and path.stat().st_size <= 2*1024*1024, 'Invalid link command')
        target = path.parent.name[:-4]
        require(target not in links, 'Duplicate target link command')
        raw = path.read_bytes()
        require(raw and b'\x00' not in raw, 'Invalid link command')
        links[target] = {'path': path.relative_to(build).as_posix(), 'sha256': hashlib.sha256(raw).hexdigest()}
        files['links/' + target + '.txt'] = raw
    require(set(links) == TARGETS, 'Missing core/native link commands')
    out.mkdir(parents=True, exist_ok=False)
    for relative, raw in files.items():
        p = out / relative
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_bytes(raw)
    report = {'status': 'BUILD_DEPENDENCY_EVIDENCE_ONLY', 'tts_configured_off': True,
              'dependencies': inventory, 'link_commands': links, 'licenses_approved': False,
              'limits': 'Configured source roots and link commands, not an exhaustive SBOM or proof of linked object inclusion. Header and transitive obligations still require review.'}
    (out / 'inventory.json').write_text(json.dumps(report, indent=2)+'\n')
    return report


if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('build', type=Path)
    p.add_argument('output', type=Path)
    a = p.parse_args()
    print(json.dumps(collect(a.build, a.output), indent=2))

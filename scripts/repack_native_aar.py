"""Produce an experimental ARM64 AAR; never overwrite the approved input."""
import argparse
import hashlib
import json
import os
import tempfile
import zipfile
from pathlib import Path

AAR_SHA = '0012d9a28f15bd6fb966b62b70a75da3990512fdccce28b83098248ce4be1698'
ORT_SHA = 'dc5e4c172b1be9e530c6a62ad8f1be3e0a911cabdee6195abf28dab72477e194'
SOURCE = '1cb484af5e69d3c7803c1eb0b3b5ab8041e0e911'
LIBS = ('libonnxruntime.so', 'libsherpa-onnx-c-api.so', 'libsherpa-onnx-cxx-api.so', 'libsherpa-onnx-jni.so')


def require(ok, message):
    if not ok:
        raise ValueError(message)


def sha(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def repack(original, build, output, expected_aar=AAR_SHA, expected_ort=ORT_SHA):
    require(not output.exists() and not output.is_symlink(), 'Output already exists')
    require(sha(original) == expected_aar, 'Original AAR hash mismatch')
    require((build / 'source-commit.txt').read_text().strip() == SOURCE, 'Wrong native source')
    cache = (build / 'CMakeCache.txt').read_text().splitlines()
    require('SHERPA_ONNX_ENABLE_TTS:BOOL=OFF' in cache, 'TTS not disabled')
    native = build / 'native'
    require({p.name for p in native.iterdir()} == set(LIBS), 'Unexpected native files')
    hashes = {}
    for name in LIBS:
        path = native / name
        require(path.is_file() and not path.is_symlink(), 'Invalid library path')
        require(64 <= path.stat().st_size <= 200 * 1024 * 1024, 'Invalid library size')
        with path.open('rb') as stream:
            h = stream.read(64)
        require(h[:6] == b'\x7fELF\x02\x01' and h[18:20] == b'\xb7\x00' and h[16:18] == b'\x03\x00', 'Expected ARM64 shared ELF')
        hashes[name] = sha(path)
    require(hashes[LIBS[0]] == expected_ort, 'ORT binary mismatch')
    manifest = (build / 'native.sha256').read_text().splitlines()
    require(sorted(manifest) == sorted(f'{h}  {n}' for n, h in hashes.items()), 'Native manifest mismatch')
    output.parent.mkdir(parents=True, exist_ok=True)
    fd, tmp = tempfile.mkstemp(prefix='.native-', suffix='.aar', dir=output.parent)
    os.close(fd)
    try:
        with zipfile.ZipFile(original) as src, zipfile.ZipFile(tmp, 'w', compression=zipfile.ZIP_DEFLATED) as dst:
            names = src.namelist()
            require(len(names) == len(set(names)), 'Duplicate AAR members')
            require({'classes.jar', 'AndroidManifest.xml'} <= set(names), 'Incomplete AAR')
            require({n for n in names if n.startswith('jni/arm64-v8a/') and n.endswith('.so')} == {f'jni/arm64-v8a/{n}' for n in LIBS}, 'Unexpected original ARM64 libraries')
            for item in src.infolist():
                if item.filename.startswith('jni/'):
                    continue
                require(not item.filename.endswith('.so'), 'Unexpected native library outside JNI')
                require(item.file_size <= 200 * 1024 * 1024, 'Unexpected AAR member size')
                dst.writestr(item, src.read(item))
            for name in LIBS:
                dst.write(native / name, f'jni/arm64-v8a/{name}')
        with zipfile.ZipFile(original) as src, zipfile.ZipFile(tmp) as dst:
            retained = {n for n in src.namelist() if not n.startswith('jni/')}
            require(set(dst.namelist()) == retained | {f'jni/arm64-v8a/{n}' for n in LIBS}, 'Unexpected output members')
            for name in retained:
                require(src.read(name) == dst.read(name), 'Non-native member changed')
            for name, expected in hashes.items():
                with dst.open(f'jni/arm64-v8a/{name}') as stream:
                    require(hashlib.file_digest(stream, 'sha256').hexdigest() == expected, 'Output library mismatch')
        result = {'status': 'EXPERIMENTAL_AAR_ONLY', 'source_commit': SOURCE,
                  'original_aar_sha256': expected_aar, 'candidate_aar_sha256': sha(Path(tmp)),
                  'native_sha256': hashes, 'abis': ['arm64-v8a'], 'tts_configured_off': True,
                  'runtime_verified': False, 'licenses_approved': False, 'publication_authorized': False}
        os.link(tmp, output)
        return result
    finally:
        Path(tmp).unlink(missing_ok=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ('original', 'build', 'output'):
        parser.add_argument(name, type=Path)
    args = parser.parse_args()
    print(json.dumps(repack(args.original, args.build, args.output), indent=2))


if __name__ == '__main__':
    main()

"""Inventory actual APK native dependencies and license bytes; never approve release."""
import argparse
import hashlib
import json
import re
import subprocess
import tempfile
import zipfile
from pathlib import Path

AAR_SHA = '0012d9a28f15bd6fb966b62b70a75da3990512fdccce28b83098248ce4be1698'
NOTICES = ('NOTICE.txt', 'SHERPA-APACHE-2.0.txt', 'ONNXRUNTIME-MIT.txt', 'ONNXRUNTIME-THIRD-PARTY.txt')


def require(ok, message):
    if not ok:
        raise ValueError(message)


def digest(stream):
    return hashlib.file_digest(stream, 'sha256').hexdigest()


def file_sha(path):
    with path.open('rb') as stream:
        return digest(stream)


def members(z, prefix):
    names = z.namelist()
    require(len(names) == len(set(names)), 'Duplicate archive entries')
    result = {n[len(prefix):]: n for n in names if n.startswith(prefix) and n.endswith('.so')}
    require(result and all(re.fullmatch(r'[A-Za-z0-9_.+-]+\.so', n) for n in result), 'Invalid native entries')
    return result


def elf(z, member, readelf):
    size = z.getinfo(member).file_size
    require(64 <= size <= 200 * 1024 * 1024, 'Unexpected native size')
    with tempfile.TemporaryDirectory() as d:
        p = Path(d) / 'native.so'
        with z.open(member) as src, p.open('wb') as out:
            header = src.read(64)
            require(header[:6] == b'\x7fELF\x02\x01' and int.from_bytes(header[18:20], 'little') == 183, 'Not ARM64 ELF')
            out.write(header)
            for data in iter(lambda: src.read(1024 * 1024), b''):
                out.write(data)
        output = subprocess.check_output([readelf, '-d', str(p)], text=True, timeout=30)
        needed = sorted(set(re.findall(r'\(NEEDED\).*?\[([^\]]+)\]', output)))
        return {'sha256': file_sha(p), 'bytes': size, 'dt_needed': needed}


def audit(apk, aar, notices, readelf='readelf', expected_aar=AAR_SHA):
    require(file_sha(aar) == expected_aar, 'AAR SHA mismatch')
    with zipfile.ZipFile(apk) as za, zipfile.ZipFile(aar) as zr:
        apk_members = members(za, 'lib/arm64-v8a/')
        aar_members = members(zr, 'jni/arm64-v8a/')
        require(all(n.startswith('lib/arm64-v8a/') for n in za.namelist() if n.startswith('lib/') and n.endswith('.so')), 'Unexpected APK ABI')
        require(set(aar_members) <= set(apk_members), 'Missing AAR library in APK')
        native = {}
        for name, member in sorted(apk_members.items()):
            item = elf(za, member, readelf)
            if name in aar_members:
                original = elf(zr, aar_members[name], readelf)
                item['aar_sha256'] = original['sha256']
                item['provenance'] = 'EXACT_AAR_MEMBER' if item['sha256'] == original['sha256'] else 'DIFFERENT_BYTES_REVIEW_REQUIRED'
            else:
                item['provenance'] = 'ADDITIONAL_APK_LIBRARY_REVIEW_REQUIRED'
            item['external_dt_needed'] = sorted(set(item['dt_needed']) - set(apk_members))
            native[name] = item
        licenses = {}
        for name in NOTICES:
            path = notices / name
            require(path.is_file() and path.stat().st_size > 0, 'Local notice missing')
            with za.open('assets/licenses/' + name) as stream:
                actual = digest(stream)
            require(actual == file_sha(path), 'Notice bytes differ: ' + name)
            licenses[name] = actual
    return {'status': 'NATIVE_INVENTORY_ONLY', 'apk_sha256': file_sha(apk), 'aar_sha256': expected_aar,
            'libraries': native, 'notice_sha256': licenses,
            'all_native_exact_aar': all(n['provenance'] == 'EXACT_AAR_MEMBER' for n in native.values()),
            'licenses_approved': False, 'publication_authorized': False,
            'limitations': 'DT_NEEDED does not enumerate static dependencies. Nonidentical binaries require review; stripping may change hashes.'}


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('apk', type=Path); p.add_argument('aar', type=Path); p.add_argument('notices', type=Path)
    args = p.parse_args()
    print(json.dumps(audit(args.apk, args.aar, args.notices), indent=2))


if __name__ == '__main__':
    main()

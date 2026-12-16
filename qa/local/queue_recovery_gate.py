"""Read-only QA14 verification of captured queue/journal snapshots, not Android certification."""
import argparse
import hashlib
import json
import re
import struct
import subprocess
import uuid
from pathlib import Path

PKG = 'com.conversor.clases.parakeet.qa'
PIPELINE = 'parakeet-ultra-int8/1.13.6/pcm16k-28s-overlap0-adaptive-fir-render/queue-v2'


def require(ok, message):
    if not ok:
        raise ValueError(message)


def digest(data):
    return hashlib.sha256(data).hexdigest()


def file_sha(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


class Reader:
    def __init__(self, data, limit, magic):
        require(36 <= len(data) <= limit, 'Invalid record size')
        self.data, checksum = data[:-32], data[-32:]
        require(hashlib.sha256(self.data).digest() == checksum, 'Record checksum mismatch')
        self.pos = 0
        require(self.number('I') == magic, 'Record version mismatch')

    def take(self, size):
        require(0 <= size <= len(self.data) - self.pos, 'Truncated record')
        value = self.data[self.pos:self.pos+size]
        self.pos += size
        return value

    def number(self, kind):
        return struct.unpack('>' + kind, self.take(struct.calcsize(kind)))[0]

    def boolean(self):
        value = self.number('B')
        require(value in (0, 1), 'Invalid boolean')
        return bool(value)

    def utf(self):
        raw = self.take(self.number('H'))
        # Java DataOutputStream.writeUTF uses modified UTF-8, including surrogate pairs.
        require(b'\0' not in raw and not any(b >= 240 for b in raw), 'Invalid modified UTF-8')
        value = raw.replace(b'\xc0\x80', b'\0').decode('utf-8', 'surrogatepass')
        return value.encode('utf-16-be', 'surrogatepass').decode('utf-16-be')

    def end(self):
        require(self.pos == len(self.data), 'Trailing record data')


def canonical_id(value):
    require(str(uuid.UUID(value)) == value, 'Noncanonical UUID')
    return value


def queue(data):
    r = Reader(data, 16 * 1024 * 1024, 0x514a4231)
    count = r.number('i')
    require(0 <= count <= 1000, 'Invalid job count')
    jobs = {}
    for _ in range(count):
        ident, uri, title, mode, state = canonical_id(r.utf()), r.utf(), r.utf(), r.utf(), r.utf()
        journal = canonical_id(r.utf()) if r.boolean() else None
        r.utf()  # message is deliberately not emitted
        require(ident not in jobs and uri.startswith('content://') and title.strip(), 'Invalid job')
        require(mode in ('TEXT', 'AUDIO', 'BOTH') and state in ('QUEUED', 'RUNNING', 'INTERRUPTED', 'COMPLETED', 'FAILED', 'CANCELLED'), 'Invalid state or mode')
        jobs[ident] = (uri, title, mode, state, journal)
    r.end()
    require(sum(v[3] in ('RUNNING', 'INTERRUPTED') for v in jobs.values()) <= 1, 'Concurrent active jobs')
    journals = [v[4] for v in jobs.values() if v[4]]
    require(len(journals) == len(set(journals)), 'Duplicate journal')
    return jobs


def journal(data, expected_id):
    r = Reader(data, 8 * 1024 * 1024, 0x4a4f4231)
    require(str(uuid.UUID(bytes=r.take(16))) == expected_id, 'Journal UUID mismatch')
    identity = tuple(r.utf() for _ in range(5))
    complete, count = r.boolean(), r.number('i')
    require(0 <= count <= 4096 and (not complete or count > 0), 'Invalid block count')
    blocks = []
    for i in range(1, count+1):
        index, end, text = r.number('i'), r.number('q'), r.utf()
        require(index == i and end > (blocks[-1][1] if blocks else 0), 'Invalid block order')
        blocks.append((index, end, text))
    r.end()
    return identity, complete, blocks


def snapshot(root, job_id, state, source_sha):
    jobs = queue((root / 'queue.bin').read_bytes())
    require(job_id in jobs, 'Job missing')
    uri, title, mode, actual_state, journal_id = jobs[job_id]
    require(mode == 'BOTH' and actual_state == state and journal_id, 'Expected BOTH job and requested state')
    identity, complete, blocks = journal((root / 'journal.job').read_bytes(), journal_id)
    require(identity == (uri, title, mode, source_sha, PIPELINE), 'Journal identity changed')
    require(bool(blocks) and complete == (state == 'COMPLETED'), 'Expected confirmed blocks and matching completion')
    require((root / 'source.sha256').read_text() == source_sha, 'Source marker mismatch')
    audio = root / 'audio.m4a'
    audio_sha = file_sha(audio)
    require(audio.stat().st_size > 0, 'Empty audio')
    marker = f'audio-first-track-v1\n{source_sha}\n{audio.stat().st_size}\n{audio_sha}\n'
    require((root / 'audio.checkpoint').read_text() == marker, 'Audio checkpoint mismatch')
    text = ' '.join(block[2] for block in blocks if block[2].strip())
    require(text.strip() and (root / 'transcription.txt').read_text(encoding='utf-8') == text, 'TXT differs from journal')
    return jobs, journal_id, blocks, audio_sha, file_sha(root / 'transcription.txt')


def verify(paused, completed, job_id, source_sha):
    canonical_id(job_id)
    require(re.fullmatch(r'[a-f0-9]{64}', source_sha), 'Invalid source SHA')
    a = snapshot(paused, job_id, 'INTERRUPTED', source_sha)
    b = snapshot(completed, job_id, 'COMPLETED', source_sha)
    require(a[0].keys() == b[0].keys(), 'Queue jobs added or removed')
    require(all(a[0][k] == b[0][k] for k in a[0] if k != job_id), 'Other job changed')
    require(a[0][job_id][:3] == b[0][job_id][:3], 'Job source changed')
    require(a[1] == b[1], 'Journal replaced')
    require(len(b[2]) > len(a[2]) and b[2][:len(a[2])] == a[2], 'Confirmed blocks changed or no progress')
    require(a[3] == b[3], 'Confirmed M4A changed')
    return {'status': 'RECOVERY_SNAPSHOT_CONSISTENCY_ONLY', 'job_id': job_id, 'journal_id': a[1],
            'source_sha256': source_sha, 'paused_blocks': len(a[2]), 'completed_blocks': len(b[2]),
            'completed_frames': b[2][-1][1], 'audio_sha256': b[3], 'text_sha256': b[4],
            'limits': 'Snapshots prove consistency, not actual process death, absence of re-encoding, speech accuracy or physical performance.'}


def capture(serial, apk, root, job_id):
    canonical_id(job_id)
    def adb(*args):
        return subprocess.check_output(['adb', '-s', serial, *args], timeout=60)
    require(serial.startswith('emulator-') and adb('shell', 'getprop', 'ro.kernel.qemu').strip() == b'1', 'Only QA emulator allowed')
    require(adb('shell', 'getprop', 'ro.build.version.sdk').strip() == b'35', 'Expected API35')
    paths = adb('shell', 'pm', 'path', PKG).decode().strip().splitlines()
    require(len(paths) == 1 and paths[0].startswith('package:'), 'Expected one installed QA APK')
    require(adb('shell', 'sha256sum', paths[0][8:]).decode().split()[0] == file_sha(apk), 'Installed APK mismatch')
    def read(path):
        remote = 'files/' + path
        size = int(adb('shell', 'run-as', PKG, 'stat', '-c', '%s', remote))
        require(0 < size <= 64 * 1024 * 1024, 'Capture is limited to small synthetic QA files')
        data = adb('exec-out', 'run-as', PKG, 'cat', remote)
        require(len(data) == size, 'File size changed during capture')
        return data
    before = read('class-queue/queue.bin')
    jobs = queue(before)
    require(job_id in jobs and jobs[job_id][3] in ('INTERRUPTED', 'COMPLETED') and jobs[job_id][4], 'Capture only stable jobs')
    jid = jobs[job_id][4]
    data = {'queue.bin': before, 'journal.job': read('transcription-jobs/' + jid + '.job')}
    for name in ('source.sha256', 'audio.checkpoint', 'audio.m4a', 'transcription.txt'):
        data[name] = read('class-queue/results/' + job_id + '/' + name)
    require(before == read('class-queue/queue.bin'), 'Queue changed during capture')
    require(data['journal.job'] == read('transcription-jobs/' + jid + '.job'), 'Journal changed during capture')
    root.mkdir(parents=True, exist_ok=False)
    for name, value in data.items():
        (root / name).write_bytes(value)
    (root / 'capture.json').write_text(json.dumps({'apk_sha256': file_sha(apk), 'device': serial, 'job_id': job_id}, indent=2) + '\n')


def verify_exports(completed, txt, m4a):
    result = {}
    for name, exported in [('transcription.txt', txt), ('audio.m4a', m4a)]:
        local = completed / name
        require(not local.samefile(exported), 'Expected independent export file')
        require(local.stat().st_size == exported.stat().st_size > 0, 'Export size mismatch')
        result[name] = file_sha(local)
        require(result[name] == file_sha(exported), 'Export SHA mismatch')
    return {'status': 'EXPORTED_BYTES_MATCH_ONLY', 'sha256': result,
            'limits': 'File identity only; does not attest SAF route or cloud persistence.'}


def main():
    p = argparse.ArgumentParser(description=__doc__)
    sub = p.add_subparsers(dest='command', required=True)
    v = sub.add_parser('verify')
    v.add_argument('paused', type=Path); v.add_argument('completed', type=Path)
    v.add_argument('job_id'); v.add_argument('source_sha')
    e = sub.add_parser('exports')
    e.add_argument('completed', type=Path); e.add_argument('txt', type=Path); e.add_argument('m4a', type=Path)
    c = sub.add_parser('capture')
    c.add_argument('--serial', required=True); c.add_argument('--apk', required=True, type=Path)
    c.add_argument('root', type=Path); c.add_argument('job_id')
    a = p.parse_args()
    if a.command == 'capture':
        capture(a.serial, a.apk, a.root, a.job_id)
    elif a.command == 'exports':
        print(json.dumps(verify_exports(a.completed, a.txt, a.m4a), indent=2))
    else:
        print(json.dumps(verify(a.paused, a.completed, a.job_id, a.source_sha), indent=2))


if __name__ == '__main__':
    main()

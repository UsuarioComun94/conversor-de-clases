import hashlib
import shutil
import struct
import tempfile
import unittest
import uuid
from pathlib import Path

from queue_recovery_gate import PIPELINE, verify, verify_exports

JOB = str(uuid.UUID(int=1))
JOURNAL = str(uuid.UUID(int=2))
SOURCE = 'a' * 64
URI = 'content://synthetic/class'
TITLE = 'Clase á 🎓'


def utf(value):
    units = value.encode('utf-16-be')
    raw = b''.join(chr(int.from_bytes(units[i:i+2], 'big')).encode('utf-8', 'surrogatepass') for i in range(0, len(units), 2)).replace(b'\0', b'\xc0\x80')
    return struct.pack('>H', len(raw)) + raw


def checked(payload):
    return payload + hashlib.sha256(payload).digest()


def make(root, state, texts, title=TITLE, audio=b'synthetic audio bytes', journal_id=JOURNAL):
    root.mkdir(exist_ok=True)
    queue = struct.pack('>Ii', 0x514a4231, 1) + b''.join(map(utf, [JOB, URI, title, 'BOTH', state])) + b'\x01' + utf(journal_id) + utf('')
    journal = struct.pack('>I', 0x4a4f4231) + uuid.UUID(journal_id).bytes + b''.join(map(utf, [URI, title, 'BOTH', SOURCE, PIPELINE])) + struct.pack('>Bi', state == 'COMPLETED', len(texts))
    for i, text in enumerate(texts, 1):
        journal += struct.pack('>iq', i, i*448000) + utf(text)
    (root / 'queue.bin').write_bytes(checked(queue))
    (root / 'journal.job').write_bytes(checked(journal))
    (root / 'source.sha256').write_text(SOURCE)
    (root / 'audio.m4a').write_bytes(audio)
    (root / 'audio.checkpoint').write_text(f'audio-first-track-v1\n{SOURCE}\n{len(audio)}\n{hashlib.sha256(audio).hexdigest()}\n')
    (root / 'transcription.txt').write_text(' '.join(t for t in texts if t.strip()), encoding='utf-8')


class RecoveryTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.a, self.b = self.root / 'paused', self.root / 'complete'
        make(self.a, 'INTERRUPTED', ['Sí, árbol 🎓.'])
        make(self.b, 'COMPLETED', ['Sí, árbol 🎓.', 'Segunda parte.'])

    def check(self):
        return verify(self.a, self.b, JOB, SOURCE)

    def test_recovery(self):
        self.assertEqual(self.check()['completed_blocks'], 2)

    def test_checksum(self):
        p = self.b / 'journal.job'
        p.write_bytes(p.read_bytes()[:-1] + b'\0')
        with self.assertRaisesRegex(ValueError, 'checksum'):
            self.check()

    def test_prefix(self):
        make(self.b, 'COMPLETED', ['Changed', 'Segunda parte.'])
        with self.assertRaisesRegex(ValueError, 'blocks changed'):
            self.check()

    def test_source(self):
        make(self.b, 'COMPLETED', ['Sí, árbol 🎓.', 'Segunda parte.'], title='Otro')
        with self.assertRaisesRegex(ValueError, 'source changed'):
            self.check()

    def test_audio(self):
        make(self.b, 'COMPLETED', ['Sí, árbol 🎓.', 'Segunda parte.'], audio=b'other')
        with self.assertRaisesRegex(ValueError, 'M4A changed'):
            self.check()

    def test_marker(self):
        (self.b / 'audio.checkpoint').write_text('bad')
        with self.assertRaisesRegex(ValueError, 'checkpoint mismatch'):
            self.check()

    def test_state(self):
        make(self.b, 'INTERRUPTED', ['Sí, árbol 🎓.', 'Segunda parte.'])
        with self.assertRaisesRegex(ValueError, 'requested state'):
            self.check()

    def test_journal_replacement(self):
        make(self.b, 'COMPLETED', ['Sí, árbol 🎓.', 'Segunda parte.'], journal_id=str(uuid.UUID(int=3)))
        with self.assertRaisesRegex(ValueError, 'Journal replaced'):
            self.check()

    def test_export(self):
        txt, audio = self.root / 'export.txt', self.root / 'export.m4a'
        shutil.copyfile(self.b / 'transcription.txt', txt)
        shutil.copyfile(self.b / 'audio.m4a', audio)
        self.assertEqual(verify_exports(self.b, txt, audio)['status'], 'EXPORTED_BYTES_MATCH_ONLY')
        audio.write_bytes(b'x' * audio.stat().st_size)
        with self.assertRaisesRegex(ValueError, 'SHA mismatch'):
            verify_exports(self.b, txt, audio)


if __name__ == '__main__':
    unittest.main()

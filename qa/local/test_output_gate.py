import tempfile
import unittest
from pathlib import Path

from output_gate import call, digest, verify


class OutputGateTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory()
        cls.addClassCleanup(cls.tmp.cleanup)
        cls.root = Path(cls.tmp.name)
        for name, freq, codec in [('input.mp4', 440, 'aac'), ('other.mp4', 880, 'aac'), ('input.mkv', 440, 'pcm_s16le')]:
            call('ffmpeg', '-nostdin', '-v', 'error', '-f', 'lavfi', '-i', f'sine=frequency={freq}:sample_rate=44100:duration=2', '-c:a', codec, cls.root / name)
        cls.source = cls.root / 'input.mp4'
        cls.non_aac = cls.root / 'input.mkv'
        cls.reference = cls.root / 'reference.txt'
        cls.reference.write_text('Sí, árbol.', encoding='utf-8')

    def setUp(self):
        self.out = Path(tempfile.mkdtemp(dir=self.root))

    def text(self, value='¡Sí, árbol!'):
        (self.out / 'transcription_partial.txt').write_text(value, encoding='utf-8')

    def audio(self, source=None, transcode=False):
        args = ['-c:a', 'aac', '-ar', '16000', '-ac', '1'] if transcode else ['-c:a', 'copy']
        call('ffmpeg', '-nostdin', '-v', 'error', '-i', source or self.source, *args, self.out / 'audio_result.m4a')

    def check(self, mode, source=None):
        source = source or self.source
        return verify(mode, source, self.out, digest(source), self.reference, digest(self.reference))

    def test_text_only(self):
        self.text('SI\u0301 A\u0301RBOL')
        self.assertEqual(2, self.check('text')['text_words'])

    def test_audio_only(self):
        self.audio()
        self.assertEqual('AAC_PACKET_IDENTITY', self.check('audio')['audio_path'])

    def test_both(self):
        self.text()
        self.audio()
        self.assertEqual({'text', 'audio'}, set(self.check('both')['outputs']))

    def test_non_aac(self):
        self.audio(self.non_aac, transcode=True)
        self.assertEqual('NON_AAC_FORMAT_AND_DURATION_ONLY', self.check('audio', self.non_aac)['audio_path'])

    def test_same_duration_wrong_audio(self):
        self.audio(self.root / 'other.mp4')
        with self.assertRaisesRegex(ValueError, 'packet payload'):
            self.check('audio')

    def test_unexpected_output(self):
        self.text()
        self.audio()
        with self.assertRaisesRegex(ValueError, 'unexpected output'):
            self.check('text')

    def test_lost_accent(self):
        self.text('Si árbol')
        with self.assertRaisesRegex(ValueError, 'differs'):
            self.check('text')

    def test_bad_source_hash(self):
        self.text()
        with self.assertRaisesRegex(ValueError, 'Source hash'):
            verify('text', self.source, self.out, '0'*64, self.reference, digest(self.reference))

    def test_missing_audio(self):
        self.text()
        with self.assertRaisesRegex(ValueError, 'Missing'):
            self.check('both')


if __name__ == '__main__':
    unittest.main()

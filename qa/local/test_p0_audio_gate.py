import tempfile
import unittest
from pathlib import Path

from p0_audio_gate import CASES, call, fixtures, verify


class DirectedAudioTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory()
        cls.addClassCleanup(cls.tmp.cleanup)
        cls.root = Path(cls.tmp.name)
        cls.inputs = cls.root / 'fixtures'
        cls.hashes = fixtures(cls.inputs)
        for case in ('aac_first', 'opus_first'):
            for track in (0, 1):
                opts = ['-c:a', 'copy'] if case == 'aac_first' else ['-c:a', 'aac', '-ar', '16000', '-ac', '1']
                call('ffmpeg', '-nostdin', '-v', 'error', '-i', cls.inputs / CASES[case],
                     '-map', f'0:a:{track}', *opts, cls.root / f'{case}-{track}.m4a')

    def check(self, case, track, expected=None):
        return verify(case, self.inputs / CASES[case], self.root / f'{case}-{track}.m4a', expected or self.hashes[case])

    def test_aac_first(self):
        self.assertEqual('HOST_SYNTHETIC_AUDIO_CHECK_ONLY', self.check('aac_first', 0)['status'])

    def test_opus_first(self):
        self.assertEqual('HOST_SYNTHETIC_AUDIO_CHECK_ONLY', self.check('opus_first', 0)['status'])

    def test_wrong_aac_track(self):
        with self.assertRaisesRegex(ValueError, 'Wrong audio track'):
            self.check('aac_first', 1)

    def test_wrong_fallback_track(self):
        with self.assertRaisesRegex(ValueError, 'Wrong audio track'):
            self.check('opus_first', 1)

    def test_wrong_source_hash(self):
        with self.assertRaisesRegex(ValueError, 'Source SHA mismatch'):
            self.check('aac_first', 0, '0'*64)


if __name__ == '__main__':
    unittest.main()

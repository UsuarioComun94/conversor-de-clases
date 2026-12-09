import random
import tempfile
import unittest
from pathlib import Path

from pcm_compare import compare, read_pcm, stats


class PcmCompareTests(unittest.TestCase):
    def setUp(self):
        rng = random.Random(42)
        self.signal = [rng.uniform(-.7, .7) for _ in range(4096)]

    def test_identity(self):
        result = compare(self.signal, self.signal)
        self.assertEqual(0, result['delta_samples'])
        self.assertEqual(0, result['candidate_lag_samples'])
        self.assertEqual(0, result['zero_shift']['rmse'])

    def test_silence(self):
        result = compare([0]*64, [0]*64)
        self.assertIsNone(result['candidate_lag_correlation'])
        self.assertEqual(0, result['candidate_lag_error']['rmse'])

    def test_delay(self):
        result = compare(self.signal, [0]*31+self.signal+[0]*9, max_lag=64)
        self.assertEqual(40, result['delta_samples'])
        self.assertEqual(31, result['candidate_lag_samples'])
        self.assertEqual(0, result['candidate_lag_error']['rmse'])
        self.assertGreater(result['zero_shift']['rmse'], 0)

    def test_full_scale(self):
        self.assertEqual(2, stats([-1, .5, 1])['at_or_above_full_scale'])

    def test_nonfinite(self):
        with self.assertRaisesRegex(ValueError, 'Nonfinite'):
            compare([float('nan')], [0])

    def test_truncated_file(self):
        with tempfile.TemporaryDirectory() as tmp:
            p = Path(tmp)/'bad.pcm'
            p.write_bytes(b'abc')
            with self.assertRaisesRegex(ValueError, 'size'):
                read_pcm(p)


if __name__ == '__main__':
    unittest.main()

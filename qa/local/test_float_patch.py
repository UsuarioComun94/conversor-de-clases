import struct
import unittest
from float_patch import decode_wav


def float_wav(values, rate=16000, channels=1):
    data = struct.pack('<' + 'f' * len(values), *values)
    fmt = struct.pack('<HHIIHHH', 3, channels, rate, rate * channels * 4, channels * 4, 32, 0)
    body = b'WAVEfmt ' + struct.pack('<I', len(fmt)) + fmt + b'fact' + struct.pack('<II', 4, len(values) // channels) + b'data' + struct.pack('<I', len(data)) + data
    return b'RIFF' + struct.pack('<I', len(body)) + body


class FloatWavTests(unittest.TestCase):
    def test_float32_exact(self):
        values = [-1., -.5, -1/32768, 0., 1/32768, .5, 32767/32768, 1.]
        raw = float_wav(values)
        self.assertEqual(len(raw), 58 + 4 * len(values))
        pcm, codec = decode_wav(raw, len(values), 'fixture.wav')
        self.assertEqual(codec, 'pcm_f32le')
        self.assertEqual(struct.unpack('<8h', pcm), (-32768, -16384, -1, 0, 1, 16384, 32767, 32767))

    def test_reject_invalid(self):
        raw = float_wav([0., .5])
        cases = [(raw[:-1], 2), (raw, 3), (float_wav([0., .5], rate=8000), 2), (float_wav([0., .5], channels=2), 2), (float_wav([float('nan')]), 1), (float_wav([float('inf')]), 1), (float_wav([1.01]), 1)]
        for data, count in cases:
            with self.subTest(count=count, size=len(data)):
                with self.assertRaises(ValueError):
                    decode_wav(data, count, 'fixture.wav')

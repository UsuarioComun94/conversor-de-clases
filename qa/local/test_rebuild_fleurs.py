import io
import tarfile
import tempfile
import unittest
import wave
from pathlib import Path

import rebuild_fleurs as r


def wav_bytes(frames=160, rate=16000):
    data = io.BytesIO()
    with wave.open(data, 'wb') as w:
        w.setparams((1, 2, rate, 0, 'NONE', 'not compressed'))
        w.writeframes(b'\0\0' * frames)
    return data.getvalue()


def archive(path, entries):
    with tarfile.open(path, 'w:gz') as t:
        for name, data in entries:
            info = tarfile.TarInfo(name)
            info.size = len(data)
            t.addfile(info, io.BytesIO(data))


class RebuildTests(unittest.TestCase):
    def test_archive_collection(self):
        with tempfile.TemporaryDirectory() as d:
            path = Path(d) / 'test.tar.gz'
            rows = [{'name': '123.wav', 'samples': 160}]
            data = wav_bytes()
            archive(path, [('audio/123.wav', data)])
            self.assertEqual(320, len(r.collect(rows, [path])['123.wav'][0]))
            for entries in [[], [('123.wav', wav_bytes(rate=8000))], [('123.wav', wav_bytes(frames=159))], [('123.wav', data), ('other/123.wav', data)]]:
                with self.subTest(entries=len(entries)):
                    archive(path, entries)
                    with self.assertRaises(ValueError):
                        r.collect(rows, [path])

    def test_unfrozen_manifest_rejected(self):
        with tempfile.TemporaryDirectory() as d:
            p = Path(d) / 'not-original.json'
            p.write_text('{}')
            with self.assertRaisesRegex(ValueError, 'Manifiesto'):
                r.load_manifest(p, p)

import tempfile
import unittest
import zipfile
from pathlib import Path
from repack_native_aar import LIBS, SOURCE, repack, sha


class RepackTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.original = self.root / 'original.aar'
        with zipfile.ZipFile(self.original, 'w') as z:
            z.writestr('classes.jar', b'java bytecode placeholder')
            z.writestr('AndroidManifest.xml', b'manifest')
            for name in LIBS:
                z.writestr('jni/arm64-v8a/' + name, b'old')
                z.writestr('jni/x86_64/' + name, b'old')
        self.original_hash = sha(self.original)
        self.build = self.root / 'build'
        self.native = self.build / 'native'
        self.native.mkdir(parents=True)
        (self.build / 'source-commit.txt').write_text(SOURCE + '\n')
        (self.build / 'CMakeCache.txt').write_text('SHERPA_ONNX_ENABLE_TTS:BOOL=OFF\n')
        for i, name in enumerate(LIBS):
            h = bytearray(64)
            h[:6] = b'\x7fELF\x02\x01'
            h[16:20] = b'\x03\x00\xb7\x00'
            h[63] = i
            (self.native / name).write_bytes(h)
        (self.build / 'native.sha256').write_text('\n'.join(f'{sha(self.native / n)}  {n}' for n in LIBS) + '\n')
        self.ort_hash = sha(self.native / LIBS[0])
        self.out = self.root / 'candidate.aar'

    def run_repack(self, expected=None):
        return repack(self.original, self.build, self.out, expected or self.original_hash, self.ort_hash)

    def test_repack(self):
        result = self.run_repack()
        self.assertEqual(result['candidate_aar_sha256'], sha(self.out))
        self.assertEqual(sha(self.original), self.original_hash)
        self.assertFalse(result['licenses_approved'])
        with zipfile.ZipFile(self.out) as z:
            self.assertEqual(z.read('classes.jar'), b'java bytecode placeholder')
            self.assertEqual(set(z.namelist()), {'classes.jar', 'AndroidManifest.xml'} | {'jni/arm64-v8a/' + n for n in LIBS})

    def test_no_overwrite(self):
        self.out.write_bytes(b'existing')
        with self.assertRaisesRegex(ValueError, 'already exists'):
            self.run_repack()
        self.assertEqual(self.out.read_bytes(), b'existing')

    def test_wrong_original(self):
        with self.assertRaisesRegex(ValueError, 'Original AAR hash'):
            self.run_repack('0'*64)
        self.assertFalse(self.out.exists())

    def test_tts(self):
        (self.build / 'CMakeCache.txt').write_text('SHERPA_ONNX_ENABLE_TTS:BOOL=ON\n')
        with self.assertRaisesRegex(ValueError, 'TTS not disabled'):
            self.run_repack()

    def test_wrong_source(self):
        (self.build / 'source-commit.txt').write_text('other')
        with self.assertRaisesRegex(ValueError, 'Wrong native source'):
            self.run_repack()

    def test_extra(self):
        (self.native / 'extra.so').write_bytes(b'extra')
        with self.assertRaisesRegex(ValueError, 'Unexpected native files'):
            self.run_repack()

    def test_bad_elf(self):
        (self.native / LIBS[1]).write_bytes(b'x'*64)
        with self.assertRaisesRegex(ValueError, 'Expected ARM64'):
            self.run_repack()

    def test_bad_manifest(self):
        (self.build / 'native.sha256').write_text('wrong')
        with self.assertRaisesRegex(ValueError, 'Native manifest mismatch'):
            self.run_repack()

    def test_ort_mismatch(self):
        self.ort_hash = '0'*64
        with self.assertRaisesRegex(ValueError, 'ORT binary mismatch'):
            self.run_repack()


if __name__ == '__main__':
    unittest.main()

import tempfile
import unittest
from pathlib import Path
from native_build_evidence import EXPECTED, TARGETS, collect


class EvidenceTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.build = self.root / 'build'
        self.out = self.root / 'evidence'
        for name in EXPECTED:
            path = self.build / '_deps' / (name + '-src')
            path.mkdir(parents=True)
            (path / 'LICENSE').write_text(name + ' example license')
        for name in TARGETS:
            path = self.build / 'CMakeFiles' / (name + '.dir')
            path.mkdir(parents=True)
            (path / 'link.txt').write_text('clang -o ' + name)
        (self.build / 'CMakeCache.txt').write_text('SHERPA_ONNX_ENABLE_TTS:BOOL=OFF\n')

    def test_complete(self):
        report = collect(self.build, self.out)
        self.assertEqual(set(report['dependencies']), EXPECTED)
        self.assertEqual(set(report['link_commands']), TARGETS)
        self.assertFalse(report['licenses_approved'])
        self.assertEqual((self.out / 'notices/eigen/LICENSE').read_text(), 'eigen example license')

    def test_asio_nested(self):
        root = self.build / '_deps/asio-src'
        (root / 'LICENSE').unlink()
        (root / 'asio').mkdir()
        (root / 'asio/LICENSE_1_0.txt').write_text('example license')
        report = collect(self.build, self.out)
        self.assertEqual(report['dependencies']['asio'][0]['path'], 'asio/LICENSE_1_0.txt')

    def test_extra_dependency(self):
        (self.build / '_deps/espeak-src').mkdir()
        with self.assertRaisesRegex(ValueError, 'Dependency set'):
            collect(self.build, self.out)
        self.assertFalse(self.out.exists())

    def test_missing_notice(self):
        (self.build / '_deps/eigen-src/LICENSE').unlink()
        with self.assertRaisesRegex(ValueError, 'No root notices'):
            collect(self.build, self.out)

    def test_missing_link(self):
        (self.build / 'CMakeFiles/sherpa-onnx-jni.dir/link.txt').unlink()
        with self.assertRaisesRegex(ValueError, 'Missing core/native'):
            collect(self.build, self.out)

    def test_tts(self):
        (self.build / 'CMakeCache.txt').write_text('SHERPA_ONNX_ENABLE_TTS:BOOL=ON\n')
        with self.assertRaisesRegex(ValueError, 'TTS not disabled'):
            collect(self.build, self.out)

    def test_symlink(self):
        p = self.build / '_deps/eigen-src/LICENSE'
        p.unlink()
        p.symlink_to(self.build / 'CMakeCache.txt')
        with self.assertRaisesRegex(ValueError, 'Invalid notice'):
            collect(self.build, self.out)

    def test_no_overwrite(self):
        self.out.mkdir()
        with self.assertRaisesRegex(ValueError, 'already exists'):
            collect(self.build, self.out)


if __name__ == '__main__':
    unittest.main()

import json
import tempfile
import unittest
from pathlib import Path
from check_unpublished import check, APPROVALS, RELEASE_FIELDS


class GuardTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.data = {'status': 'NOT_PUBLISHED', **dict.fromkeys(APPROVALS, False), **dict.fromkeys(RELEASE_FIELDS)}
        self.write_json()
        (self.root / 'index.html').write_text('<a href="guia.html">Guide</a><a href="privacidad.html">Privacy</a><a href="release.json">Status</a><img src="logo.png">')
        for name in ('guia.html', 'privacidad.html'):
            (self.root / name).write_text('<a href="index.html">Home</a>')
        (self.root / 'docs.css').write_text('body{margin:0}')
        (self.root / 'logo.png').write_bytes(b'fixture')

    def write_json(self):
        (self.root / 'release.json').write_text(json.dumps(self.data))

    def append(self, value):
        p = self.root / 'index.html'
        p.write_text(p.read_text() + value)

    def test_valid(self):
        self.assertEqual(check(self.root)['status'], 'UNPUBLISHED_STATIC_GUARD_PASS')

    def test_approval(self):
        self.data['licenses_approved'] = True
        self.write_json()
        with self.assertRaisesRegex(ValueError, 'Approval flag'):
            check(self.root)

    def test_download(self):
        self.data['download_url'] = 'https://example.com/app.apk'
        self.write_json()
        with self.assertRaisesRegex(ValueError, 'Release field'):
            check(self.root)

    def test_apk_file(self):
        (self.root / 'app.apk').touch()
        with self.assertRaisesRegex(ValueError, 'site files'):
            check(self.root)

    def test_external_resource(self):
        self.append('<img src="https://example.com/track.png">')
        with self.assertRaisesRegex(ValueError, 'Unexpected URL'):
            check(self.root)

    def test_script(self):
        self.append('<script>alert(1)</script>')
        with self.assertRaisesRegex(ValueError, 'Active content'):
            check(self.root)

    def test_css(self):
        (self.root / 'docs.css').write_text('@import "https://example.com/style.css";')
        with self.assertRaisesRegex(ValueError, 'CSS resource'):
            check(self.root)

    def test_duplicate_json(self):
        (self.root / 'release.json').write_text('{"status":"PUBLISHED","status":"NOT_PUBLISHED"}')
        with self.assertRaisesRegex(ValueError, 'Duplicate JSON'):
            check(self.root)

    def test_missing_flag(self):
        del self.data['qa_approved']
        self.write_json()
        with self.assertRaisesRegex(ValueError, 'Approval flag'):
            check(self.root)

    def test_symlink(self):
        p = self.root / 'logo.png'
        p.unlink()
        p.symlink_to(self.root / 'index.html')
        with self.assertRaisesRegex(ValueError, 'Invalid site file'):
            check(self.root)


if __name__ == '__main__':
    unittest.main()

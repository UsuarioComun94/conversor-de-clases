import json
import tempfile
import unittest
import zipfile
from pathlib import Path

from pcm_audit import audit, sha


class PcmAuditTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.manifest = self.root / 'manifest.json'
        self.manifest.write_text(json.dumps({'duracion_audio_segundos': 2, 'segmentos': [{'id': '1', 'desde_s': 0, 'hasta_s': 2}]}))
        self.manifest_sha = sha(self.manifest.read_bytes())
        self.txt = b'hola'
        self.row = {'block': 1, 'startMs': 0, 'endMs': 2000, 'timestampSource': 'chunk_bounds_not_word_timestamps', 'text': 'hola'}
        self.log = ('TRANSCRIPCION_INICIO_SEGUNDO_PLANO motor=parakeet_ultra\n'
                    'BLOQUE_INICIO numero=1 muestras=32000 comienzo_audio_ms=0 fin_audio_ms=2000 motor=parakeet_ultra\n'
                    'BLOQUE_FIN numero=1 ms=1000 audio_segundos=2 caracteres=4\n'
                    'TRANSCRIPCION_FIN bloques=1\n')

    def fixture(self, *, rows=None, log=None, corrupt_txt=False):
        raw_rows = json.dumps(self.row if rows is None else rows).encode()
        pipeline = {'case': 'QA01', 'inputSha256': 'a'*64, 'apkSha256': 'b'*64, 'sourceAudioSeconds': 2,
                    'blocks': 1, 'outputs': {'txt': sha(self.txt), 'segments': sha(raw_rows)}}
        score = {'pipeline': pipeline, 'input_sha256': pipeline['inputSha256'], 'apk_sha256': pipeline['apkSha256'], 'hypothesis_sha256': sha(self.txt)}
        p = self.root / 'evidence.zip'
        with zipfile.ZipFile(p, 'w') as z:
            z.writestr('qa01-corpus-evidence/reconstruction.json', json.dumps({'manifest_sha256': self.manifest_sha, 'mp4_sha256': pipeline['inputSha256']}))
            for n, b in {'qa01-pipeline.json': json.dumps(pipeline), 'qa01-score.json': json.dumps(score),
                         'qa_segmentos.jsonl': raw_rows, 'transcription_partial.txt': b'changed' if corrupt_txt else self.txt,
                         'service.log': self.log if log is None else log}.items():
                z.writestr('qa01-evidence/' + n, b)
        return p, sha(p.read_bytes())

    def run_audit(self, **kwargs):
        p, digest = self.fixture(**kwargs)
        return audit(p, self.manifest, digest, self.manifest_sha)

    def test_valid_log(self):
        r = self.run_audit()
        self.assertEqual('LOG_SAMPLE_ACCOUNTING_ONLY', r['status'])
        self.assertEqual(32000, r['delivered_samples'])
        self.assertEqual(0, r['delta_samples'])

    def test_bad_zip_hash(self):
        p, _ = self.fixture()
        with self.assertRaisesRegex(ValueError, 'ZIP hash'):
            audit(p, self.manifest, '0'*64, self.manifest_sha)

    def test_bad_manifest_hash(self):
        p, digest = self.fixture()
        with self.assertRaisesRegex(ValueError, 'Manifest hash'):
            audit(p, self.manifest, digest, '0'*64)

    def test_altered_text(self):
        with self.assertRaisesRegex(ValueError, 'TXT hash'):
            self.run_audit(corrupt_txt=True)

    def test_sample_gap(self):
        with self.assertRaisesRegex(ValueError, 'Block end mismatch'):
            self.run_audit(log=self.log.replace('muestras=32000', 'muestras=31900'))

    def test_wrong_segment(self):
        with self.assertRaisesRegex(ValueError, 'Block start mismatch'):
            self.run_audit(rows=dict(self.row, startMs=2))

    def test_missing_end(self):
        with self.assertRaisesRegex(ValueError, 'Incomplete session'):
            self.run_audit(log=self.log.replace('BLOQUE_FIN numero=1 ms=1000 audio_segundos=2 caracteres=4\n', ''))

    def test_cancelled_session(self):
        with self.assertRaisesRegex(ValueError, 'cancelled'):
            self.run_audit(log=self.log + 'TRANSCRIPCION_CANCELADA bloques=1\n')


if __name__ == '__main__':
    unittest.main()

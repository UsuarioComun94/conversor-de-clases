import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import fleurs_gate as f
import media_gate as m


class FleursGateTests(unittest.TestCase):
    def test_reject_wrong_corpus_before_adb(self):
        with tempfile.TemporaryDirectory() as tmp:
            p = Path(tmp) / "bad.mp4"
            p.write_bytes(b"not the frozen corpus")
            with patch.object(m, "run_adb") as adb:
                with self.assertRaisesRegex(ValueError, "corpus congelado"):
                    f.evaluate(p, p, p, "fake", p)
                adb.assert_not_called()

    def test_scoring_and_numeric_fail_evidence(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            fixture, reference, apk = (root / n for n in ("fixture", "reference", "apk"))
            fixture.write_bytes(b"synthetic")
            reference.write_text(" ".join(f"palabra{i}" for i in range(449)))
            apk.write_bytes(b"fake apk")
            for count, rc in ((449, 0), (400, 2)):
                out = root / str(count)
                out.mkdir()
                txt = out / "transcription_partial.txt"
                txt.write_text(" ".join(f"palabra{i}" for i in range(count)))
                simulated = {"case": "QA01", "inputSha256": m.sha(fixture), "apkSha256": m.sha(apk),
                             "outputs": {"txt": m.sha(txt)}}
                with patch.object(f, "MP4_SHA", m.sha(fixture)), patch.object(f, "REF_SHA", m.sha(reference)), patch.object(m, "run_adb", return_value=simulated):
                    self.assertEqual(rc, f.evaluate(fixture, reference, out, "mock", apk))
                    score = json.loads((out / "qa01-score.json").read_text())
                    self.assertEqual(449 - count, score["D"])
                    self.assertEqual("PENDING_HUMAN_REVIEW", score["formal_QA"])

    def test_real_gate_does_not_require_synthetic_phrase(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            wav = root / "tone.wav"
            m.call("ffmpeg", "-nostdin", "-v", "error", "-f", "lavfi", "-i", "sine=frequency=440:duration=2", wav)
            fixture = m.make_fixtures(root / "fixtures", wav)
            out = root / "evidence"
            out.mkdir()
            m.call("ffmpeg", "-nostdin", "-v", "error", "-i", fixture, "-vn", "-c:a", "copy", out / "audio_result.m4a")
            txt = out / "transcription_partial.txt"
            txt.write_text("Otra frase con error <unk>", encoding="utf-8")
            rows = out / "qa_segmentos.jsonl"
            row = {"block": 1, "startMs": 0, "endMs": 2000, "timestampSource": "chunk_bounds_not_word_timestamps", "text": txt.read_text()}
            rows.write_text(json.dumps(row), encoding="utf-8")
            self.assertEqual(1, m.verify(fixture, out, synthetic=False)["blocks"])
            with self.assertRaises(ValueError):
                m.verify(fixture, out)
            row["text"] = "otra frase con errór <unk>"
            rows.write_text(json.dumps(row), encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "No coincide"):
                m.verify(fixture, out, synthetic=False)

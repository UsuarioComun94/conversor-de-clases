import itertools
import json
import subprocess
import tempfile
import unittest
from pathlib import Path

import benchmark
import media_gate as m

class GateTests(unittest.TestCase):
    def test_ui_matching(self):
        xml = '<hierarchy><node text="Ambos" content-desc="" enabled="false" bounds="[0,0][10,10]"/><node text="Ambos" content-desc="" enabled="true" bounds="[20,40][100,80]"/></hierarchy>'
        self.assertEqual((60, 60), m.by_text(xml, lambda t, d: t == "Ambos"))
        self.assertIsNone(m.by_text(xml, lambda t, d: t == "Texto"))

    def test_uri_read_parser(self):
        pkg = m.PKG
        fields = f" targetUserId=0 sourcePkg=com.android.providers.downloads targetPkg={pkg}\n"
        other = " UriPermission{123 other}\n targetUserId=0 sourcePkg=other targetPkg=some.other\n mode=0x1 persisted=0x1\n"
        for flags in (0, 1, 2, 3):
            dump = " Granted Uri Permissions:\n UriPermission{456 media}\n" + fields + f" mode=0x1 owned=0x1 persistable=0x1 persisted=0x{flags:x}\n" + other
            self.assertEqual(flags in (1, 3), m.persistent_read_grant(dump) is not None)

    def test_fixture_and_evidence_verifier_host_only(self):
        # This is deliberately NOT ASR: the sample is a tone and the test
        # prepares synthetic app evidence to exercise the verifier.
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            wav = root / "tone.wav"
            m.call("ffmpeg", "-nostdin", "-v", "error", "-f", "lavfi", "-i", "sine=frequency=441:duration=3", wav)
            fixture = m.make_fixtures(root / "fixtures", wav)
            out = root / "evidence"
            out.mkdir()
            m.call("ffmpeg", "-nostdin", "-v", "error", "-i", fixture, "-vn", "-c:a", "copy", out / "audio_result.m4a")
            txt = out / "transcription_partial.txt"
            logs = out / "qa_segmentos.jsonl"
            txt.write_text(m.PHRASE, encoding="utf-8")
            row = {"block": 1, "startMs": 0, "endMs": 3000, "timestampSource": "chunk_bounds_not_word_timestamps", "text": m.PHRASE}
            logs.write_text(json.dumps(row), encoding="utf-8")
            valid = m.verify(fixture, out)
            self.assertEqual(1, valid["blocks"])
            self.assertEqual(m.sha(fixture), valid["inputSha256"])
            txt.write_text(m.PHRASE + " <unk>", encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "tokens internos"):
                m.verify(fixture, out)
            txt.write_text(m.PHRASE, encoding="utf-8")
            logs.write_text(json.dumps(dict(row, startMs=1)), encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "no contiguo"):
                m.verify(fixture, out)
            logs.write_text(json.dumps(dict(row, endMs=1000)), encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "cobertura"):
                m.verify(fixture, out)
            logs.write_text(json.dumps(dict(row, text="Una frase distinta")), encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "No coincide"):
                m.verify(fixture, out)
            audio = out / "audio_result.m4a"
            audio.write_bytes(b"not a media file")
            with self.assertRaises(subprocess.CalledProcessError):
                m.verify(fixture, out)

class BenchmarkTests(unittest.TestCase):
    def test_single_operations(self):
        self.assertEqual((1, 0, 0, 1), benchmark.distance(["uno"], ["dos"]))
        self.assertEqual((1, 1, 0, 0), benchmark.distance(["uno", "dos"], ["dos"]))
        self.assertEqual((1, 0, 1, 0), benchmark.distance(["uno"], ["uno", "uno"]))
        self.assertEqual((0, 0, 0, 0), benchmark.distance([], []))

    def test_case_sensitive_frozen_diacritics_policy(self):
        self.assertEqual(["árbol", "sí"], benchmark.tokens("A\u0301RBOL. ¡Sí!"))
        self.assertNotEqual(benchmark.tokens("si"), benchmark.tokens("sí"))

    def test_fleurs_omissions_exact_threshold(self):
        words = [f"palabra{i}" for i in range(449)]
        self.assertTrue(benchmark.score("QA01", " ".join(words), " ".join(words[4:]))["numeric_thresholds_pass"])
        self.assertFalse(benchmark.score("QA01", " ".join(words), " ".join(words[5:]))["numeric_thresholds_pass"])
        with self.assertRaisesRegex(ValueError, "449"):
            benchmark.score("QA01", "una palabra", "una palabra")

    def test_character_distance_matches_reference(self):
        strings = ["".join(s) for n in range(5) for s in itertools.product("aá ", repeat=n)]
        for ref in strings:
            for hyp in strings:
                self.assertEqual(benchmark.distance(ref, hyp)[0], benchmark.character_distance(ref, hyp))

    def test_cer_and_rates(self):
        result = benchmark.score("QA02", "sí dos", "si dos dos")
        self.assertEqual((1, 0, 1), (result["S"], result["D"], result["I"]))
        self.assertEqual(50, result["insertion_pct"])
        self.assertEqual(5, result["character_edits"])
        self.assertEqual(100, benchmark.score("QA02", "voz", "")["cer_pct"])
        self.assertGreater(benchmark.score("QA02", "voz", "voz voz voz")["wer_pct"], 100)

    def test_numeric_pass_never_certifies_formal_qa(self):
        data = benchmark.score("QA02", "una clase breve", "Una clase breve.")
        self.assertTrue(data["numeric_thresholds_pass"])
        self.assertEqual("PENDING_HUMAN_REVIEW", data["formal_QA"])
        self.assertFalse(benchmark.score("QA03", "una clase breve " * 100, "una clase breve " * 100 + "<unk>")["numeric_thresholds_pass"])

if __name__ == "__main__":
    unittest.main()

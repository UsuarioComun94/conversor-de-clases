import unittest

from adaptive_gate import FROZEN, GUARD_ENDS, NAMES, evaluate


class AdaptiveGateTests(unittest.TestCase):
    def setUp(self):
        self.rows = []
        for name in NAMES:
            source, pcm, text = FROZEN[name]
            ends = [430400, 544768] if name == 'boundary' else GUARD_ENDS[name][:]
            self.rows.append(dict(name=name+'28', input_sha256=source, pcm_sha256=pcm,
                                  samples=544768, end_frames=ends, chunk_seconds=28,
                                  max_delivered=max(ends[0],ends[1]-ends[0]), raw=text, rendered=text,
                                  raw_parts=['',text], uncertainty_count=0))

    def test_pass(self): self.assertTrue(evaluate(self.rows)['diagnostic_pass'])
    def test_boundary_words(self):
        self.rows[0].update(raw='hola', rendered='hola', raw_parts=['','hola'])
        self.assertFalse(evaluate(self.rows)['diagnostic_pass'])
    def test_no_adaptation(self):
        self.rows[0]['end_frames'] = [448000,544768]
        self.assertFalse(evaluate(self.rows)['diagnostic_pass'])
    def test_guard_cut(self):
        self.rows[1]['end_frames'] = [430400,544768]
        self.assertFalse(evaluate(self.rows)['diagnostic_pass'])
    def test_guard_hallucination(self):
        self.rows[2].update(raw='hola', rendered='hola', raw_parts=['','hola'])
        self.assertFalse(evaluate(self.rows)['diagnostic_pass'])
    def test_pcm_change(self):
        self.rows[0]['pcm_sha256'] = '0'*64
        with self.assertRaisesRegex(ValueError,'PCM mismatch'): evaluate(self.rows)
    def test_missing_case(self):
        self.rows.pop()
        with self.assertRaisesRegex(ValueError,'Missing'): evaluate(self.rows)
    def test_policy_change(self):
        self.rows[0]['rendered'] = 'otro'
        with self.assertRaisesRegex(ValueError,'text rendering'): evaluate(self.rows)
    def test_gap(self):
        self.rows[0]['end_frames'][-1] -= 1
        with self.assertRaisesRegex(ValueError,'Frame accounting'): evaluate(self.rows)


if __name__ == '__main__': unittest.main()

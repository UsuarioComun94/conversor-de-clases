import unittest
from m1_regression_gate import FROZEN, check_score, check_blocks

class RegressionTests(unittest.TestCase):
    def setUp(self):
        self.score = dict(FROZEN, case='QA01', words=449, S=9, D=2, I=2, wer_pct=2.895323,
                          cer_pct=1.257622, numeric_thresholds_pass=True, visible_internal_tokens=0)
        ends = list(range(26000, 215616, 26000))+[215616]
        self.rows = [dict(block=i, startMs=a, endMs=b, rawText='sí', text='sí', uncertaintyCount=0)
                     for i,(a,b) in enumerate(zip([0]+ends,ends),1)]
    def test_baseline(self): self.assertTrue(check_score(self.score)['no_regression'])
    def test_more_errors(self):
        self.score.update(S=10,wer_pct=100*14/449)
        self.assertFalse(check_score(self.score)['no_regression'])
    def test_more_omissions(self):
        self.score.update(S=8,D=3)
        self.assertFalse(check_score(self.score)['no_regression'])
    def test_hash(self):
        self.score['scorer_sha256']='0'*64
        with self.assertRaisesRegex(ValueError,'mismatch'): check_score(self.score)
    def test_blocks(self): check_blocks(self.rows)
    def test_raw_change(self):
        self.rows[0]['rawText']='<unk>'
        with self.assertRaisesRegex(ValueError,'differs'): check_blocks(self.rows)
    def test_cut(self):
        self.rows[0]['endMs']=28000
        with self.assertRaisesRegex(ValueError,'boundaries'): check_blocks(self.rows)
    def test_coverage(self):
        self.rows[-1]['endMs']-=1
        with self.assertRaisesRegex(ValueError,'coverage'): check_blocks(self.rows)

if __name__=='__main__': unittest.main()

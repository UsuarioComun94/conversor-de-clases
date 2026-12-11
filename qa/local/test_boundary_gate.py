import copy
import unittest
from boundary_gate import specs, FROZEN, evaluate

class BoundaryTests(unittest.TestCase):
    def setUp(self):
        self.rows=[]
        for s in specs():
            source, pcm, text=FROZEN[s['asset']]
            if s['name']=='boundary28': text='Moving in. Muy bien, no, no, la acción continúa.'
            ends=[448000,544768] if s['chunk_seconds']==28 else [416000,544768]
            self.rows.append(dict(name=s['name'],input_sha256=source,pcm_sha256=pcm,samples=544768,end_frames=ends,
                                  chunk_seconds=s['chunk_seconds'],max_delivered=max(ends[0],ends[1]-ends[0]),raw=text,raw_parts=['',text]))
    def test_pass(self): self.assertTrue(evaluate(self.rows)['diagnostic_pass'])
    def test_unreproduced_control(self):
        self.rows[0]['raw']=self.rows[0]['raw_parts'][1]=FROZEN['boundary'][2]
        self.assertFalse(evaluate(self.rows)['diagnostic_pass'])
    def test_persistent_error(self):
        self.rows[1]['raw']=self.rows[1]['raw_parts'][1]=self.rows[0]['raw']
        self.assertFalse(evaluate(self.rows)['diagnostic_pass'])
    def test_noise(self):
        self.rows[2]['raw']=self.rows[2]['raw_parts'][1]='hola'
        self.assertFalse(evaluate(self.rows)['diagnostic_pass'])
    def test_pcm_change(self):
        self.rows[1]['pcm_sha256']='0'*64
        with self.assertRaisesRegex(ValueError,'PCM mismatch'): evaluate(self.rows)
    def test_bad_parts(self):
        self.rows[1]['raw_parts']=['hola']
        with self.assertRaisesRegex(ValueError,'Block text mismatch'): evaluate(self.rows)
    def test_wrong_cut(self):
        self.rows[1]['end_frames']=[448000,544768]
        with self.assertRaisesRegex(ValueError,'Frame accounting'): evaluate(self.rows)

if __name__=='__main__': unittest.main()

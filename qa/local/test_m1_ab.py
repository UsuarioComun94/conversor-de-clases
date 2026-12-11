import array
import json
import math
import tempfile
import unittest
from pathlib import Path
from m1_ab import CASES, PHRASE, RATE, evaluate, sha, tokens


class GateTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.manifest = self.root / 'cases.json'
        self.a, self.b = self.root / 'a', self.root / 'b'
        self.a.mkdir(); self.b.mkdir()
        self.cases = [dict(name=n, sha256='1'*64, rate=48000 if n.endswith('48000') else 44100 if n.endswith('44100') else 16000,
                           seconds=2, reference='' if n.startswith('tone') or n in ('silence','noise') else PHRASE,
                           asr=not n.startswith('tone'), baseline=i<4) for i,n in enumerate(CASES)]
        self.manifest.write_text(json.dumps(self.cases))
        for folder in (self.a, self.b):
            rows=[]
            for c in self.cases:
                if folder==self.a and not c['baseline']: continue
                n=c['name']; path=folder/(n+'.f32le')
                data=array.array('f',(.2*math.sin(2*math.pi*1000*i/RATE)+(.2 if folder==self.a else .001)*math.sin(2*math.pi*4000*i/RATE) for i in range(2*RATE)))
                path.write_bytes(data.tobytes())
                rows.append(dict(name=n,input_sha256=c['sha256'],pcm_sha256=sha(path),samples=2*RATE,end_frames=[2*RATE],max_delivered=2*RATE,elapsed_ms=1,raw=c['reference'],rendered=c['reference'],uncertainty_count=0))
            (folder/'results.json').write_text(json.dumps(rows))
    def report(self):
        return evaluate(self.manifest,self.a,self.b)
    def mutate(self, f):
        p=self.b/'results.json'; rows=json.loads(p.read_text()); f(rows); p.write_text(json.dumps(rows))
    def test_pass(self): self.assertTrue(self.report()['all_diagnostic_gates_pass'])
    def test_lost_case(self):
        self.mutate(lambda r:r.pop())
        with self.assertRaisesRegex(ValueError,'Missing'): self.report()
    def test_bad_hash(self):
        self.mutate(lambda r:r[0].update(pcm_sha256='0'*64))
        with self.assertRaisesRegex(ValueError,'digest'): self.report()
    def test_gap(self):
        self.mutate(lambda r:r[0].update(end_frames=[32001]))
        with self.assertRaisesRegex(ValueError,'continuity'): self.report()
    def test_hallucination(self):
        self.mutate(lambda r:r[4].update(raw='hola',rendered='hola'))
        self.assertFalse(self.report()['all_diagnostic_gates_pass'])
    def test_regression(self):
        self.mutate(lambda r:r[2].update(raw='hola',rendered='hola'))
        self.assertFalse(self.report()['all_diagnostic_gates_pass'])
    def test_alias(self):
        path=self.b/'tone44100.f32le'; path.write_bytes((self.a/path.name).read_bytes())
        self.mutate(lambda r:r[0].update(pcm_sha256=sha(path)))
        self.assertFalse(self.report()['all_diagnostic_gates_pass'])
    def test_accents(self): self.assertNotEqual(tokens('sí'),tokens('si'))


if __name__=='__main__': unittest.main()

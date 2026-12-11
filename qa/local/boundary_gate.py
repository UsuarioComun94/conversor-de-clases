"""Targeted QA04 cut-length diagnostic; no production change or formal QA pass."""
import argparse
import json
from pathlib import Path
from m1_ab import sha, edits, require

PHRASE = 'Muy bien. Muy bien. No, no. La acción continúa.'
# Frozen inputs and decoded PCM from run 48803297286.
FROZEN = {
    'boundary': ('22749905a5c9f0faf1061c9042eb611431137efa88e430bdb66e6c748275c25c', 'ec3874b4561d3ef6e1dd843b83e3e610f8d451e8d7ae27662384a5afd911be32', PHRASE),
    'noise': ('ca113d0ffea11bd42c28419ff91bbfe8fe75b848348671f321a321510711ec4d', '0d78eaa1bc3b745861827aeb9a826a090cf673ba137666bc148cf98b63e3ec13', ''),
    'silence': ('39f1ada99109877e554bb661c4d848736f9ef4b063f3df851dad88821f35c65c', '0b898f5ba61841ccfb704027181572f679d65dba9837e061aaac222ab5a7895f', ''),
    'repetition': ('5b6dad9671a2929155a4739c46dc3d1aacfcea5a07cf404dbf519c1c66279b51', 'af1f1b9f523dd11b8cae73590ce3d4ba26164891664167a8b2b279ff74edb937', PHRASE+' '+PHRASE),
}
PLAN = [('boundary', 28), ('boundary', 26), ('noise', 26), ('silence', 26), ('repetition', 26)]


def specs():
    return [dict(name=f'{asset}{seconds}', asset=asset, chunk_seconds=seconds,
                 sha256=FROZEN[asset][0], asr=True, baseline=True)
            for asset, seconds in PLAN]


def prepare(folder):
    from m1_fixtures import generate
    generate(folder)
    for name, (digest, _, _) in FROZEN.items():
        require(sha(folder/(name+'.mp4')) == digest, 'Frozen MP4 mismatch: '+name)
    (folder/'cases.json').write_text(json.dumps(specs(), indent=2), encoding='utf-8')


def evaluate(rows):
    require([r['name'] for r in rows] == [x['name'] for x in specs()], 'Missing or reordered case')
    output = []
    for row, spec in zip(rows, specs()):
        asset, seconds = spec['asset'], spec['chunk_seconds']
        source, pcm, reference = FROZEN[asset]
        require(row['input_sha256'] == source and row['pcm_sha256'] == pcm, 'Frozen input or PCM mismatch')
        ends = row['end_frames']
        require(row['samples'] == 544768 and ends and ends[-1] == 544768 and
                all(0 < b-a <= seconds*16000 for a,b in zip([0]+ends, ends)), 'Frame accounting mismatch')
        require(row['chunk_seconds'] == seconds and row['max_delivered'] <= seconds*16000, 'Chunk configuration mismatch')
        parts = row['raw_parts']
        require(len(parts) == len(ends) and ' '.join(x for x in parts if x.strip()) == row['raw'], 'Block text mismatch')
        count = edits(reference, row['raw'])
        output.append(dict(name=row['name'], edits=count, text=row['raw'], end_frames=ends, raw_parts=parts))
    control, candidate = output[:2]
    control_reproduced = control['edits'] == 2 and control['end_frames'] == [448000,544768]
    candidate_pass = candidate['edits'] == 0 and all(x['edits'] == 0 for x in output[2:])
    return dict(status='BOUNDARY_DIAGNOSTIC_ONLY', control_reproduced=control_reproduced,
                candidate_zero_errors=candidate_pass, diagnostic_pass=control_reproduced and candidate_pass,
                cases=output, limits=['One synthetic phrase with noise; no generalization to classes.',
                                      'No product change; no QA04 formal pass.'])


if __name__ == '__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('mode', choices=('prepare','evaluate'))
    p.add_argument('path', type=Path)
    a=p.parse_args()
    if a.mode=='prepare':
        prepare(a.path)
    else:
        r=evaluate(json.loads(a.path.read_text(encoding='utf-8')))
        print(json.dumps(r, ensure_ascii=False, indent=2))
        raise SystemExit(0 if r['diagnostic_pass'] else 2)

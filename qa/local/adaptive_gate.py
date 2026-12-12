"""Single-variable Android gate for adaptive hard-cut fallback."""
import argparse
import json
from pathlib import Path

from boundary_gate import FROZEN
from m1_ab import edits, require, sha

NAMES = ('boundary', 'noise', 'silence', 'repetition')
GUARD_ENDS = {'noise': [448000, 544768], 'silence': [446400, 544768], 'repetition': [446400, 544768]}


def specs():
    return [dict(name=name+'28', asset=name, chunk_seconds=28, sha256=FROZEN[name][0],
                 asr=True, baseline=True) for name in NAMES]


def prepare(folder):
    from m1_fixtures import generate
    generate(folder)
    for name in NAMES:
        require(sha(folder/(name+'.mp4')) == FROZEN[name][0], 'Frozen MP4 mismatch: '+name)
    (folder/'cases.json').write_text(json.dumps(specs(), indent=2), encoding='utf-8')


def evaluate(rows):
    require([r['name'] for r in rows] == [s['name'] for s in specs()], 'Missing or reordered case')
    cases = []
    for name, row in zip(NAMES, rows):
        source, pcm, reference = FROZEN[name]
        require(row['input_sha256'] == source and row['pcm_sha256'] == pcm, 'Frozen input or PCM mismatch')
        ends = row['end_frames']
        require(row['samples'] == 544768 and ends and ends[-1] == 544768 and
                all(0 < b-a <= 448000 for a,b in zip([0]+ends, ends)), 'Frame accounting mismatch')
        require(row['chunk_seconds'] == 28 and 0 < row['max_delivered'] <= 448000, 'Unexpected chunk configuration')
        require(len(row['raw_parts']) == len(ends) and ' '.join(x for x in row['raw_parts'] if x.strip()) == row['raw'], 'Block text mismatch')
        require(row['raw'] == row['rendered'] and row['uncertainty_count'] == 0, 'Unexpected text rendering')
        count = edits(reference, row['raw'])
        cut_ok = (23*16000 <= ends[0] < 27*16000) if name == 'boundary' else ends == GUARD_ENDS[name]
        cases.append(dict(name=name, edits=count, end_frames=ends, cut_ok=cut_ok,
                          raw_parts=row['raw_parts'], passed=count == 0 and cut_ok))
    return dict(status='ADAPTIVE_DIAGNOSTIC_ONLY', diagnostic_pass=all(c['passed'] for c in cases),
                cases=cases, baseline_runs=[48803297286, 48808404545],
                limits='Frozen synthetic cases, direct instrumentation only, not formal QA04 or FLEURS regression.')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('mode', choices=('prepare','evaluate'))
    parser.add_argument('path', type=Path)
    args = parser.parse_args()
    if args.mode == 'prepare':
        prepare(args.path)
    else:
        report = evaluate(json.loads(args.path.read_text(encoding='utf-8')))
        print(json.dumps(report, ensure_ascii=False, indent=2))
        raise SystemExit(0 if report['diagnostic_pass'] else 2)

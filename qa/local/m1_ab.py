"""Controlled M1 A/B fixtures and host evidence gate; no Android certification by itself."""
import argparse
import array
import hashlib
import json
import math
import re
import subprocess
import sys
import unicodedata
from pathlib import Path

RATE = 16000
PHRASE = 'Muy bien. Muy bien. No, no. La acción continúa.'
CASES = ('tone44100', 'tone48000', 'speech44100', 'speech48000', 'silence', 'noise', 'boundary', 'repetition')


def require(ok, msg):
    if not ok:
        raise ValueError(msg)


def sha(p):
    with p.open('rb') as f:
        return hashlib.file_digest(f, 'sha256').hexdigest()


def run(*args):
    return subprocess.run(list(map(str, args)), check=True, capture_output=True, timeout=90).stdout


def tokens(s):
    require('\ufffd' not in s and '\x00' not in s, 'Invalid text')
    return re.findall(r'[^\W_]+', unicodedata.normalize('NFC', s.casefold()))


def prepare(folder):
    from m1_fixtures import generate
    original = folder / 'original'
    folder.mkdir(parents=True)
    generated = generate(original)
    require(generated['speech_samples'] <= 7 * RATE, 'Speech would be truncated in stereo fixtures')
    cases = []
    for name in CASES:
        mp4 = folder / (name + '.mp4')
        if name.startswith(('tone', 'speech')):
            rate = int(name[-5:])
            if name.startswith('tone'):
                audio = ['-f', 'lavfi', '-i', f'aevalsrc=0.2*sin(2*PI*1000*t)+0.2*sin(2*PI*12000*t):s={rate}:d=2']
                seconds, reference = 2, ''
            else:
                audio = ['-i', original / 'repetition.wav']
                seconds, reference = 8, PHRASE
            run('ffmpeg', '-nostdin', '-v', 'error', '-f', 'lavfi', '-i', 'color=c=black:s=160x120:r=25',
                *audio, '-map', '0:v:0', '-map', '1:a:0', '-t', seconds, '-c:v', 'mpeg4', '-c:a', 'aac',
                '-b:a', '192k', '-ac', 2, '-ar', rate, mp4)
        else:
            mp4.write_bytes((original / mp4.name).read_bytes())
            rate, seconds = RATE, 34
            reference = PHRASE if name == 'boundary' else PHRASE + ' ' + PHRASE if name == 'repetition' else ''
        streams = json.loads(run('ffprobe', '-v', 'error', '-show_streams', '-of', 'json', mp4))['streams']
        a = [s for s in streams if s['codec_type'] == 'audio']
        require(len(streams) == 2 and len(a) == 1 and a[0]['codec_name'] == 'aac', 'Invalid fixture streams')
        require(int(a[0]['sample_rate']) == rate and a[0]['channels'] == (1 if rate == RATE else 2), 'Invalid fixture format')
        require(abs(float(a[0]['duration']) - seconds) <= .15, 'Fixture duration mismatch')
        run('ffmpeg', '-nostdin', '-v', 'error', '-xerror', '-i', mp4, '-f', 'null', '-')
        cases.append(dict(name=name, sha256=sha(mp4), rate=rate, seconds=seconds, reference=reference,
                          asr=not name.startswith('tone'), baseline=rate != RATE))
    (folder / 'cases.json').write_text(json.dumps(cases, ensure_ascii=False, indent=2), encoding='utf-8')
    return cases


def tone_amplitude(data, frequency):
    start, end = RATE // 4, len(data) - RATE // 4
    require(end - start >= RATE, 'Tone capture too short')
    # Trim AAC boundaries and use an integer number of 1 kHz cycles.
    end -= (end - start) % 16
    n = end - start
    s = math.fsum(data[i] * math.sin(2 * math.pi * frequency * (i-start) / RATE) for i in range(start, end))
    c = math.fsum(data[i] * math.cos(2 * math.pi * frequency * (i-start) / RATE) for i in range(start, end))
    return 2 * math.hypot(s, c) / n


def pcm(path, row):
    require(sha(path) == row['pcm_sha256'], 'PCM digest mismatch')
    data = array.array('f')
    data.frombytes(path.read_bytes())
    if sys.byteorder != 'little':
        data.byteswap()
    require(len(data) == row['samples'] > 0 and all(math.isfinite(x) for x in data), 'Invalid PCM')
    return data


def edits(ref, hyp):
    r, h = tokens(ref), tokens(hyp)
    prev = list(range(len(h) + 1))
    for i, word in enumerate(r, 1):
        cur = [i]
        for j, other in enumerate(h, 1):
            cur.append(min(prev[j]+1, cur[-1]+1, prev[j-1]+int(word != other)))
        prev = cur
    return prev[-1]


def evaluate(manifest, baseline, candidate):
    cases = json.loads(manifest.read_text(encoding='utf-8'))
    require([x['name'] for x in cases] == list(CASES), 'Unexpected manifest cases')
    records = {}
    for label, folder in [('baseline', baseline), ('candidate', candidate)]:
        rows = json.loads((folder / 'results.json').read_text(encoding='utf-8'))
        expected = [c['name'] for c in cases if label == 'candidate' or c['baseline']]
        require([r['name'] for r in rows] == expected, 'Missing or reordered Android case')
        for row in rows:
            case = next(x for x in cases if x['name'] == row['name'])
            require(row['input_sha256'] == case['sha256'], 'Input digest mismatch')
            data = pcm(folder / (row['name'] + '.f32le'), row)
            require(abs(len(data) / RATE - case['seconds']) <= .15, 'PCM duration mismatch')
            ends = row['end_frames']
            require(ends and ends[-1] == len(data) and all(b > a for a, b in zip([0]+ends, ends)), 'Block continuity mismatch')
            require(row['max_delivered'] <= 28 * RATE, 'Unexpected chunk size')
            info = dict(samples=len(data), pcm_sha256=row['pcm_sha256'], end_frames=ends,
                        peak=max(map(abs, data)), elapsed_ms=row['elapsed_ms'])
            if case['asr']:
                info.update(raw=row['raw'], rendered=row['rendered'], uncertainty_count=row['uncertainty_count'],
                            edits=edits(case['reference'], row['rendered']), raw_edits=edits(case['reference'], row['raw']))
            else:
                info.update(tone_1k=tone_amplitude(data, 1000), alias_4k=tone_amplitude(data, 4000))
            records[(label, row['name'])] = info
    results = []
    for c in cases:
        name = c['name']
        a, b = records.get(('baseline', name)), records[('candidate', name)]
        r = dict(name=name, baseline=a, candidate=b)
        if name.startswith('tone'):
            require(a['tone_1k'] > .01 and b['tone_1k'] > .01 and a['alias_4k'] > .005, 'Tone fixture not discriminating')
            drop = 20 * math.log10(max(b['alias_4k'], 1e-12) / a['alias_4k'])
            useful = 20 * math.log10(b['tone_1k'] / a['tone_1k'])
            r.update(alias_change_db=drop, useful_change_db=useful,
                     passed=a['samples'] == b['samples'] and drop <= -20 and abs(useful) <= 1)
        elif a is not None:
            r['passed'] = a['samples'] == b['samples'] and b['raw_edits'] <= a['raw_edits'] and b['edits'] <= a['edits']
        else:
            r['passed'] = b['edits'] == 0 and b['uncertainty_count'] == 0
        results.append(r)
    return dict(status='ANDROID_DIAGNOSTIC_GATES_ONLY', all_diagnostic_gates_pass=all(r['passed'] for r in results), cases=results,
                limits=['Synthetic fixtures only, no actual class or held-out corpus.', 'Direct decoder and recognizer instrumentation, not MainActivity or service/SAF.',
                        'Raw vs rendered text reported separately; no automatic formal QA pass.', 'Timing on translated emulator is not physical RTF.'])


def main():
    p = argparse.ArgumentParser(description=__doc__)
    sub = p.add_subparsers(dest='cmd', required=True)
    gen = sub.add_parser('prepare'); gen.add_argument('folder', type=Path)
    ev = sub.add_parser('evaluate'); ev.add_argument('manifest', type=Path); ev.add_argument('baseline', type=Path); ev.add_argument('candidate', type=Path)
    a = p.parse_args()
    if a.cmd == 'prepare':
        print(json.dumps(prepare(a.folder), ensure_ascii=False, indent=2))
    else:
        report = evaluate(a.manifest, a.baseline, a.candidate)
        print(json.dumps(report, ensure_ascii=False, indent=2, allow_nan=False))
        sys.exit(0 if report['all_diagnostic_gates_pass'] else 2)


if __name__ == '__main__':
    main()

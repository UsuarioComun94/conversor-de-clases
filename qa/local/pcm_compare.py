"""Compare little-endian float PCM from the Android decoder and FFmpeg."""
import argparse
import array
import json
import math
import sys
from pathlib import Path

from pcm_audit import require, sha

RATE = 16000


def read_pcm(path):
    raw = path.read_bytes()
    require(0 < len(raw) <= 64 * 1024 * 1024 and len(raw) % 4 == 0, 'Invalid float32 PCM size')
    data = array.array('f')
    data.frombytes(raw)
    if sys.byteorder != 'little':
        data.byteswap()
    require(all(math.isfinite(x) for x in data), 'Nonfinite PCM')
    return data, sha(raw)


def stats(data, start=0, end=None):
    part = data[start:end]
    require(bool(part), 'Empty PCM window')
    return {'samples': len(part), 'rms': math.sqrt(math.fsum(x*x for x in part)/len(part)),
            'peak': max(map(abs, part)), 'at_or_above_full_scale': sum(abs(x) >= 1 for x in part)}


def correlation(ref, android, lag, stride):
    lo, hi = max(0, -lag), min(len(ref), len(android)-lag)
    if hi <= lo:
        return -2.0
    xy = xx = yy = 0.0
    for i in range(lo, hi, stride):
        x, y = ref[i], android[i+lag]
        xy += x*y
        xx += x*x
        yy += y*y
    return xy/math.sqrt(xx*yy) if xx > 0 and yy > 0 else -2.0


def compare(ref, android, max_lag=2048):
    require(ref and android, 'Empty PCM')
    require(0 <= max_lag <= 4096, 'Lag search bound')
    require(all(math.isfinite(x) for x in ref) and all(math.isfinite(x) for x in android), 'Nonfinite PCM')
    max_lag = min(max_lag, min(len(ref), len(android))//8)
    stride = max(1, len(ref)//4000)
    lag = max(range(-max_lag, max_lag+1), key=lambda k: (correlation(ref, android, k, stride), -abs(k)))
    aligned_correlation = correlation(ref, android, lag, stride)
    if aligned_correlation <= -2:
        lag = 0
        aligned_correlation = None
    def error(offset):
        lo, hi = max(0, -offset), min(len(ref), len(android)-offset)
        n = hi-lo
        return {'paired_samples': n, 'rmse': math.sqrt(math.fsum((ref[i]-android[i+offset])**2 for i in range(lo, hi))/n),
                'max_abs_error': max(abs(ref[i]-android[i+offset]) for i in range(lo, hi))}
    tail = min(RATE*2, len(ref), len(android))
    return {'status': 'DIAGNOSTIC_ONLY', 'reference': stats(ref), 'android': stats(android),
            'delta_samples': len(android)-len(ref), 'delta_ms': (len(android)-len(ref))*1000/RATE,
            'zero_shift': error(0), 'candidate_lag_samples': lag, 'candidate_lag_correlation': aligned_correlation,
            'candidate_lag_error': error(lag), 'lag_sign': 'android index = reference index + lag',
            'last_two_seconds_or_shorter': {'reference': stats(ref, len(ref)-tail), 'android': stats(android, len(android)-tail)},
            'limitations': ['Lag is a diagnostic estimate, not a correction or proof of timing fidelity',
                            'Amplitude and counts do not identify spoken words or certify ASR',
                            'This mono 16 kHz fixture does not exercise resampling or channel mixing']}


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('reference', type=Path)
    p.add_argument('android', type=Path)
    p.add_argument('metadata', type=Path)
    p.add_argument('--input-sha', required=True)
    a = p.parse_args()
    r, rh = read_pcm(a.reference)
    d, dh = read_pcm(a.android)
    metadata = json.loads(a.metadata.read_text())
    require(metadata['input_sha256'] == a.input_sha and metadata['rate'] == RATE and metadata['overlap_seconds'] == 0, 'Unexpected decoder configuration')
    require(metadata['pcm_sha256'] == dh and metadata['delivered_samples'] == len(d), 'Android PCM mismatch')
    previous = 0
    for i, block in enumerate(metadata['blocks'], 1):
        require(block['block'] == i and block['samples'] > 0 and block['end_frame'] == previous+block['samples'], 'Block accounting mismatch or padded chunk')
        previous = block['end_frame']
    require(previous == len(d), 'Incomplete PCM coverage')
    report = compare(r, d)
    windows = []
    for block in metadata['blocks']:
        end = block['end_frame']
        start = end-block['samples']
        windows.append(dict(block, android=stats(d, start, end),
                            reference_same_indices=stats(r, start, min(end, len(r))) if start < len(r) else None))
    report.update(input_sha256=a.input_sha, reference_pcm_sha256=rh, android_pcm_sha256=dh, blocks=windows)
    print(json.dumps(report, indent=2, allow_nan=False))


if __name__ == '__main__':
    main()

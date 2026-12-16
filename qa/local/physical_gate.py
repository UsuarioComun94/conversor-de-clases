"""QA16 measurement evaluator; never treats an emulator or missing sample as a pass."""
import argparse
import json
import math
import re
from pathlib import Path

PROFILES = {'edge40': (8, 2.5 * 1024 * 1024, 1.0), 'arm64_4gb': (4, 1.8 * 1024 * 1024, None)}


def require(ok, message):
    if not ok:
        raise ValueError(message)


def number(value, label):
    require(type(value) in (int, float) and math.isfinite(value) and value >= 0, 'Invalid ' + label)
    return value


def evaluate(data):
    profile = data['profile']
    require(profile in PROFILES, 'Unknown profile')
    ram, pss_limit, rtf_limit = PROFILES[profile]
    device = data['device']
    require(device['qemu'] is False and device['native_bridge'] in ('', '0', 'none'), 'Emulated or translated Android')
    require(device['primary_abi'] == 'arm64-v8a', 'Not native ARM64')
    require(type(device['api']) is int and device['api'] >= 26, 'Unsupported Android')
    require(isinstance(device['model'], str) and device['model'].strip(), 'Missing device model')
    require(device['declared_ram_gib'] == ram, 'Wrong RAM profile')
    mem = number(device['mem_total_kib'], 'MemTotal') / (1024 * 1024)
    require(0.7 * ram <= mem <= ram * 1.05, 'MemTotal inconsistent with profile')
    if profile == 'edge40':
        require('edge 40' in device['model'].casefold() and not any(x in device['model'].casefold() for x in ('neo', 'pro')), 'Wrong Edge 40 model')
    for field in ('apk_sha256', 'fixture_sha256', 'txt_sha256', 'm4a_sha256'):
        require(isinstance(data[field], str) and re.fullmatch('[a-f0-9]{64}', data[field]), 'Invalid ' + field)
    require(data['completion_observed'] is True and data['output_verified'] is True, 'Output or completion not verified')
    require(data['anr_count'] == data['oom_count'] == 0, 'ANR or OOM observed')
    require(type(data['anr_count']) is int and type(data['oom_count']) is int, 'Invalid error counts')
    duration = number(data['source_seconds'], 'audio duration')
    elapsed = number(data['elapsed_seconds'], 'elapsed duration')
    require(duration > 0 and elapsed > 0, 'Empty duration')
    samples = data['samples']
    require(isinstance(samples, list) and len(samples) >= 2, 'Insufficient samples')
    previous = None
    values = []
    for sample in samples:
        t = number(sample['t_seconds'], 'sample time')
        pss = number(sample['pss_kib'], 'PSS')
        require(pss > 0, 'No process PSS')
        require(sample['airplane'] is True and sample['wifi'] is False and sample['mobile_data'] is False, 'Offline state not established')
        require(previous is None or 0 < t - previous <= 5, 'Missing or unordered samples')
        previous = t
        values.append(pss)
    require(samples[0]['t_seconds'] <= 5 and 0 <= elapsed - previous <= 5, 'Samples do not cover processing interval')
    peak = max(values)
    rtf = elapsed / duration
    passed = peak <= pss_limit and (rtf_limit is None or rtf <= rtf_limit)
    return {'status': 'QA16_MEASUREMENT_THRESHOLDS_PASS' if passed else 'QA16_MEASUREMENT_THRESHOLDS_FAIL',
            'profile': profile, 'apk_sha256': data['apk_sha256'], 'fixture_sha256': data['fixture_sha256'],
            'rtf_total': rtf, 'rtf_limit': rtf_limit, 'peak_sampled_pss_kib': peak,
            'pss_limit_kib': pss_limit, 'samples': len(samples),
            'limits': 'Evaluates supplied measurements only; sampled PSS is not absolute peak. Requires authentic capture and independent review; not proof of no network traffic or full QA16.'}


if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('measurements', type=Path)
    result = evaluate(json.loads(p.parse_args().measurements.read_text(encoding='utf-8')))
    print(json.dumps(result, indent=2))
    raise SystemExit(0 if result['status'].endswith('_PASS') else 2)

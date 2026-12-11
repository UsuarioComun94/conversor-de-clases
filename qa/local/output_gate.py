"""Host-only output checks for QA06–09; never certify Android UI or SAF."""
import argparse
import hashlib
import json
import math
import subprocess
import unicodedata
from pathlib import Path


FILES = {'text': 'transcription_partial.txt', 'audio': 'audio_result.m4a'}
MODES = {'text': {'text'}, 'audio': {'audio'}, 'both': {'text', 'audio'}}


def require(ok, message):
    if not ok:
        raise ValueError(message)


def digest(path):
    with path.open('rb') as f:
        return hashlib.file_digest(f, 'sha256').hexdigest()


def call(*args):
    return subprocess.run([str(a) for a in args], check=True, capture_output=True, timeout=60).stdout


def probe(path):
    data = json.loads(call('ffprobe', '-v', 'error', '-show_streams', '-show_format', '-of', 'json', path))
    audio = [s for s in data['streams'] if s['codec_type'] == 'audio']
    require(len(audio) == 1, 'Expected exactly one audio stream')
    s = audio[0]
    duration = float(s.get('duration') or data['format']['duration'])
    require(math.isfinite(duration) and duration > 0, 'Invalid audio duration')
    return s, data['streams'], data['format'], duration


def packets(path):
    data = json.loads(call('ffprobe', '-v', 'error', '-select_streams', 'a:0', '-show_packets',
                           '-show_data_hash', 'sha256', '-show_entries', 'packet=data_hash', '-of', 'json', path))
    result = [p['data_hash'] for p in data['packets']]
    require(bool(result), 'No audio packets')
    return result


def tokens(text):
    normalized = unicodedata.normalize('NFC', text.casefold())
    return ''.join(c if c.isalnum() or unicodedata.category(c).startswith('M') else ' ' for c in normalized).split()


def verify(mode, source, directory, expected_sha, reference=None, reference_sha=None):
    require(mode in MODES, 'Invalid mode')
    require(source.is_file() and digest(source) == expected_sha, 'Source hash mismatch')
    require(directory.is_dir(), 'Output directory missing')
    present = {k for k, name in FILES.items() if (directory / name).exists()}
    require(present == MODES[mode], 'Missing or unexpected output for mode')
    paths = {k: directory / FILES[k] for k in present}
    require(all(p.is_file() and not p.is_symlink() and not p.samefile(source) and p.stat().st_size > 0
                for p in paths.values()), 'Invalid output file')
    report = {'status': 'HOST_OUTPUT_CHECK_ONLY', 'mode': mode, 'input_sha256': expected_sha,
              'outputs': {k: digest(p) for k, p in sorted(paths.items())}}
    if 'text' in present:
        require(reference is not None and reference.is_file() and reference_sha is not None, 'Frozen reference required')
        require(digest(reference) == reference_sha and not paths['text'].samefile(reference), 'Invalid reference provenance')
        actual = paths['text'].read_text(encoding='utf-8')
        expected = reference.read_text(encoding='utf-8')
        require(bool(tokens(expected)) and tokens(actual) == tokens(expected), 'Text differs from controlled reference')
        require('\ufffd' not in actual and '\x00' not in actual, 'Invalid text characters')
        report['reference_sha256'] = reference_sha
        report['text_words'] = len(tokens(actual))
    if 'audio' in present:
        s, _, _, expected = probe(source)
        out = paths['audio']
        a, streams, fmt, actual = probe(out)
        require(len(streams) == 1 and a['codec_name'] == 'aac' and 'm4a' in fmt['format_name'].split(','), 'Expected audio-only M4A AAC')
        require(abs(actual - expected) <= .15, 'Audio duration differs by more than 150 ms')
        call('ffmpeg', '-nostdin', '-v', 'error', '-xerror', '-i', out, '-f', 'null', '-')
        if s['codec_name'] == 'aac':
            require(a['sample_rate'] == s['sample_rate'] and a['channels'] == s['channels'], 'AAC remux changed format')
            src_packets, dst_packets = packets(source), packets(out)
            require(src_packets == dst_packets, 'AAC packet payload differs from source')
            report['audio_path'] = 'AAC_PACKET_IDENTITY'
            report['audio_packets'] = len(src_packets)
        else:
            require(a['sample_rate'] == '16000' and a['channels'] == 1, 'Fallback expected mono AAC at 16 kHz')
            report['audio_path'] = 'NON_AAC_FORMAT_AND_DURATION_ONLY'
        report['source_audio_seconds'] = expected
        report['output_audio_seconds'] = actual
    report['limitations'] = ['Host file checks only: no proof of UI, SAF, fresh job provenance or Android execution',
                             'Non-AAC format/duration checks do not prove waveform identity or speech preservation']
    return report


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('mode', choices=MODES)
    p.add_argument('source', type=Path)
    p.add_argument('directory', type=Path)
    p.add_argument('--source-sha', required=True)
    p.add_argument('--reference', type=Path)
    p.add_argument('--reference-sha')
    a = p.parse_args()
    print(json.dumps(verify(a.mode, a.source, a.directory, a.source_sha, a.reference, a.reference_sha), indent=2))


if __name__ == '__main__':
    main()

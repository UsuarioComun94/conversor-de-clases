"""Directed synthetic P0 audio tests; no ASR benchmark or physical-device claim."""
import argparse
import hashlib
import json
import math
import re
import subprocess
import sys
import time
from array import array
from pathlib import Path

CASES = {'aac_first': 'P0_AAC_first.mp4', 'opus_first': 'P0_OPUS_first.mkv',
         'no_audio': 'P0_no_audio.mp4', 'corrupt': 'P0_corrupt.mp4'}
PKG = 'com.conversor.clases.parakeet.qa'


def require(ok, message):
    if not ok:
        raise ValueError(message)


def call(*args, timeout=60):
    return subprocess.check_output([str(a) for a in args], stderr=subprocess.PIPE, timeout=timeout)


def sha(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def probe(path):
    data = json.loads(call('ffprobe', '-v', 'error', '-show_streams', '-show_format', '-of', 'json', path))
    return [s for s in data['streams'] if s['codec_type'] == 'audio'], data


def fixtures(root):
    root.mkdir(parents=True, exist_ok=False)
    video = ['-f', 'lavfi', '-i', 'color=c=black:s=320x240:r=25:d=3']
    tones = ['-f', 'lavfi', '-i', 'sine=frequency=440:sample_rate=48000:duration=3',
             '-f', 'lavfi', '-i', 'sine=frequency=880:sample_rate=48000:duration=3']
    base = ['ffmpeg', '-nostdin', '-v', 'error', '-n']
    for case, codec in [('aac_first', 'aac'), ('opus_first', 'libopus')]:
        call(*base, *video, *tones, '-map', '0:v:0', '-map', '1:a:0', '-map', '2:a:0',
             '-c:v', 'mpeg4', '-c:a:0', codec, '-c:a:1', 'aac', root / CASES[case])
        streams, _ = probe(root / CASES[case])
        require([s['codec_name'] for s in streams] == ['aac' if codec == 'aac' else 'opus', 'aac'], 'Fixture tracks invalid')
    call(*base, *video, '-c:v', 'mpeg4', '-an', root / CASES['no_audio'])
    (root / CASES['corrupt']).write_bytes(b'Synthetic invalid MP4\n')
    manifest = {key: sha(root / name) for key, name in CASES.items()}
    (root / 'manifest.json').write_text(json.dumps(manifest, indent=2) + '\n')
    return manifest


def tone_power(path, track, freq):
    raw = call('ffmpeg', '-nostdin', '-v', 'error', '-ss', '0.75', '-i', path, '-map', f'0:a:{track}',
               '-t', '1', '-ar', '16000', '-ac', '1', '-f', 's16le', '-')
    pcm = array('h', raw)
    if sys.byteorder != 'little':
        pcm.byteswap()
    require(len(pcm) == 16000, 'Expected one second of PCM')
    angle = 2 * math.pi * freq / 16000
    c = sum(v * math.cos(i * angle) for i, v in enumerate(pcm))
    s = sum(v * math.sin(i * angle) for i, v in enumerate(pcm))
    return (c*c + s*s) / len(pcm)**2


def packets(path):
    data = json.loads(call('ffprobe', '-v', 'error', '-select_streams', 'a:0', '-show_packets',
                           '-show_data_hash', 'sha256', '-show_entries', 'packet=data_hash', '-of', 'json', path))
    result = [p['data_hash'] for p in data['packets']]
    require(result, 'No AAC packets')
    return result


def duration(s, data):
    result = float(s.get('duration') or data['format']['duration'])
    require(math.isfinite(result) and result > 0, 'Invalid duration')
    return result


def verify(case, source, output, expected_sha):
    require(case in ('aac_first', 'opus_first'), 'Not an audio-positive case')
    require(sha(source) == expected_sha, 'Source SHA mismatch')
    src, meta = probe(source)
    dst, out = probe(output)
    require([s['codec_name'] for s in src] == (['aac', 'aac'] if case == 'aac_first' else ['opus', 'aac']), 'Wrong source tracks')
    require(len(dst) == len(out['streams']) == 1 and dst[0]['codec_name'] == 'aac' and 'm4a' in out['format']['format_name'].split(','), 'Wrong output format')
    require(abs(duration(src[0], meta) - duration(dst[0], out)) <= .15, 'Duration mismatch')
    require(tone_power(source, 0, 440) > 10000 and tone_power(source, 0, 440) > 20 * tone_power(source, 0, 880), 'First fixture tone invalid')
    require(tone_power(source, 1, 880) > 10000 and tone_power(source, 1, 880) > 20 * tone_power(source, 1, 440), 'Second fixture tone invalid')
    p440, p880 = tone_power(output, 0, 440), tone_power(output, 0, 880)
    require(p440 > 10000 and p440 > 20 * p880, 'Wrong audio track or silent output')
    call('ffmpeg', '-nostdin', '-v', 'error', '-xerror', '-i', output, '-f', 'null', '-')
    if case == 'aac_first':
        require(packets(source) == packets(output), 'AAC remux payload mismatch')
        require((dst[0]['sample_rate'], dst[0]['channels']) == (src[0]['sample_rate'], src[0]['channels']), 'AAC format changed')
    else:
        require(dst[0]['sample_rate'] == '16000' and dst[0]['channels'] == 1, 'Wrong fallback format')
    return {'case': case, 'status': 'HOST_SYNTHETIC_AUDIO_CHECK_ONLY', 'source_sha256': expected_sha,
            'output_sha256': sha(output), 'first_tone_power': p440, 'second_tone_power': p880,
            'source_seconds': duration(src[0], meta), 'output_seconds': duration(dst[0], out)}


def android(serial, apk, root, evidence):
    from media_gate import by_text, poll
    from result_gate import scan_result_cards
    from uri_gate import selected_fixture
    def adb(*args, timeout=30):
        return call('adb', '-s', serial, *args, timeout=timeout)
    def shell(*args):
        return adb('shell', *args).decode('utf-8', errors='replace')
    def dump():
        shell('uiautomator', 'dump', '/sdcard/p0-audio-ui.xml')
        return shell('cat', '/sdcard/p0-audio-ui.xml')
    def tap(match):
        coords = poll(lambda: by_text(dump(), match), 25, 'UI control not found')
        shell('input', 'tap', *coords)
    def scroll():
        dims = re.findall(r'(\d+)x(\d+)', shell('wm', 'size'))
        require(dims, 'Screen size unavailable')
        w, h = map(int, dims[-1])
        shell('input', 'swipe', w//2, h*4//5, w//2, h//4, 400)
        time.sleep(.6)
    require(serial.startswith('emulator-') and shell('getprop', 'ro.kernel.qemu').strip() == '1', 'Only disposable emulator allowed')
    require(shell('getprop', 'ro.build.version.sdk').strip() == '35', 'Expected API35')
    require('arm64-v8a' in shell('getprop', 'ro.product.cpu.abilist').strip().split(','), 'ARM64 translation missing')
    require(shell('run-as', PKG, 'id').startswith('uid='), 'Debug QA package missing')
    installed = shell('pm', 'path', PKG).strip().splitlines()
    require(len(installed) == 1 and installed[0].startswith('package:'), 'Expected one APK')
    apk_sha = sha(apk)
    require(shell('sha256sum', installed[0][8:]).split()[0] == apk_sha, 'Installed APK mismatch')
    expected = json.loads((root / 'manifest.json').read_text())
    require(set(expected) == set(CASES), 'Fixture manifest mismatch')
    evidence.mkdir(parents=True, exist_ok=False)
    reports = []
    for case, name in CASES.items():
        source = root / name
        require(sha(source) == expected[case], 'Fixture changed')
        # The explicit CLI flag plus emulator/debug-package/hash checks above guard this reset.
        require(shell('pm', 'clear', PKG).strip() == 'Success', 'QA reset failed')
        shell('pm', 'grant', PKG, 'android.permission.POST_NOTIFICATIONS')
        remote = '/sdcard/Download/' + name
        require(name not in shell('ls', '/sdcard/Download').splitlines(), 'Fixture already present')
        adb('push', source, remote)
        require(shell('sha256sum', remote).split()[0] == expected[case], 'Remote fixture changed')
        shell('am', 'broadcast', '-a', 'android.intent.action.MEDIA_SCANNER_SCAN_FILE', '-d', 'file://' + remote)
        shell('am', 'start', '-W', '-n', PKG + '/com.conversor.clases.MainActivity')
        tap(lambda t, d: 'Elegir video' in t)
        match = lambda t, d: t == name or d == name
        if by_text(dump(), match) is None:
            tap(lambda t, d: d in {'Show roots', 'Mostrar raíces', 'Abrir desde', 'Open from'} or t in {'Recientes', 'Recent'})
            tap(lambda t, d: t in {'Downloads', 'Descargas'} or d in {'Downloads', 'Descargas'})
        tap(match)
        poll(lambda: selected_fixture(dump(), PKG, name), 20, 'Selection not confirmed')
        tap(lambda t, d: t in {'Audio', '✓ Audio'})
        process = lambda t, d: 'Procesar clase' in t
        for _ in range(4):
            if by_text(dump(), process):
                break
            scroll()
        tap(process)
        positive = case in ('aac_first', 'opus_first')
        def finished():
            xml = dump()
            if 'No se pudo extraer M4A:' in xml:
                require(not positive, 'Unexpected extraction failure: ' + case)
                return xml
            if '¡Proceso completado!' in xml or 'M4A' in scan_result_cards(xml, PKG):
                require(positive, 'Invalid input reported success')
                return xml
            return None
        xml = poll(finished, 90, 'No terminal audio state: ' + case)
        if positive:
            for _ in range(4):
                if 'M4A' in scan_result_cards(xml, PKG):
                    break
                scroll()
                xml = dump()
            require('M4A' in scan_result_cards(xml, PKG), 'Audio result card missing')
        (evidence / (case + '.xml')).write_text(xml)
        files = shell('run-as', PKG, 'ls', 'files').splitlines()
        require('transcription_partial.txt' not in files, 'Unexpected TXT in audio-only mode')
        if positive:
            output = evidence / (case + '.m4a')
            output.write_bytes(adb('exec-out', 'run-as', PKG, 'cat', 'files/audio_result.m4a'))
            reports.append(verify(case, source, output, expected[case]))
        else:
            require('audio_result.m4a' not in files, 'False output for invalid input')
            reports.append({'case': case, 'status': 'ANDROID_ERROR_WITHOUT_OUTPUT', 'source_sha256': expected[case]})
    report = {'status': 'DIRECTED_ANDROID_AUDIO_CASES_ONLY', 'apk_sha256': apk_sha,
              'device': serial, 'cases': reports, 'limits': 'Synthetic audio-only cases; no ASR, SAF export, queue, physical or formal release certification'}
    (evidence / 'audio-report.json').write_text(json.dumps(report, indent=2) + '\n')
    return report


def main():
    p = argparse.ArgumentParser(description=__doc__)
    sub = p.add_subparsers(dest='cmd', required=True)
    f = sub.add_parser('fixtures'); f.add_argument('root', type=Path)
    v = sub.add_parser('verify'); v.add_argument('case'); v.add_argument('source', type=Path); v.add_argument('output', type=Path); v.add_argument('sha')
    a = sub.add_parser('android'); a.add_argument('--serial', required=True); a.add_argument('--apk', type=Path, required=True); a.add_argument('--disposable-emulator', action='store_true', required=True); a.add_argument('root', type=Path); a.add_argument('evidence', type=Path)
    args = p.parse_args()
    if args.cmd == 'fixtures':
        result = fixtures(args.root)
    elif args.cmd == 'verify':
        result = verify(args.case, args.source, args.output, args.sha)
    else:
        result = android(args.serial, args.apk, args.root, args.evidence)
    print(json.dumps(result, indent=2))


if __name__ == '__main__':
    main()

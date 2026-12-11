"""Create synthetic M1 QA04/05 media; not an ASR test or real-class substitute."""
import argparse
import array
import hashlib
import json
import math
import random
import shutil
import subprocess
import tempfile
import wave
from pathlib import Path

RATE = 16000
PHRASE = 'Muy bien. Muy bien. No, no. La acción continúa.'


def require(condition, message):
    if not condition:
        raise ValueError(message)


def run(*args):
    return subprocess.run([str(a) for a in args], check=True, capture_output=True, timeout=90).stdout


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def pcm(path):
    with wave.open(str(path), 'rb') as f:
        require((f.getnchannels(), f.getsampwidth(), f.getframerate()) == (1, 2, RATE), 'Invalid PCM format')
        result = array.array('h', f.readframes(f.getnframes()))
    if __import__('sys').byteorder != 'little':
        result.byteswap()
    return result


def write_pcm(path, data):
    data = array.array('h', data)
    if __import__('sys').byteorder != 'little':
        data.byteswap()
    with wave.open(str(path), 'wb') as f:
        f.setparams((1, 2, RATE, 0, 'NONE', 'not compressed'))
        f.writeframes(data.tobytes())


def generate(folder):
    require(not folder.exists(), 'Output directory must not exist')
    engine = shutil.which('espeak-ng') or shutil.which('espeak')
    require(engine is not None, 'eSpeak or eSpeak NG required')
    folder.mkdir(parents=True)
    with tempfile.TemporaryDirectory() as tmp:
        raw = Path(tmp) / 'raw.wav'
        voice = Path(tmp) / 'voice.wav'
        run(engine, '-v', 'es', '-s', '135', '-w', raw, PHRASE)
        run('ffmpeg', '-nostdin', '-v', 'error', '-i', raw, '-ac', '1', '-ar', str(RATE), '-c:a', 'pcm_s16le', voice)
        spoken = pcm(voice)
    require(RATE <= len(spoken) <= 10 * RATE and any(spoken), 'Unexpected speech fixture')
    n = 34 * RATE
    rng = random.Random(20261211)
    noise = array.array('h', (rng.randint(-1800, 1800) for _ in range(n)))
    quiet = array.array('h', [0]) * n
    begin = RATE * 27
    require(begin + len(spoken) <= n and begin < RATE * 28 < begin + len(spoken), 'Speech does not cross nominal hard cut')
    boundary = array.array('h', noise)
    for i, sample in enumerate(spoken):
        boundary[begin + i] = max(-32768, min(32767, boundary[begin + i] + sample))
    repetition = array.array('h', quiet)
    repetition[RATE:RATE + len(spoken)] = spoken
    repetition[20 * RATE:20 * RATE + len(spoken)] = spoken
    cases = [('silence', quiet, '', []), ('noise', noise, '', []),
             ('boundary', boundary, PHRASE, [begin]), ('repetition', repetition, PHRASE + ' ' + PHRASE, [RATE, 20 * RATE])]
    results = []
    for name, data, reference, starts in cases:
        wav, mp4 = folder / (name + '.wav'), folder / (name + '.mp4')
        write_pcm(wav, data)
        require(pcm(wav) == data and len(data) == n, 'PCM round-trip failed')
        run('ffmpeg', '-nostdin', '-v', 'error', '-f', 'lavfi', '-i', 'color=c=black:s=160x120:r=25', '-i', wav,
            '-map', '0:v:0', '-map', '1:a:0', '-c:v', 'mpeg4', '-c:a', 'aac', '-ac', '1', '-ar', str(RATE), '-shortest', mp4)
        streams = json.loads(run('ffprobe', '-v', 'error', '-show_streams', '-of', 'json', mp4))['streams']
        audio = [s for s in streams if s['codec_type'] == 'audio']
        require(len(streams) == 2 and len(audio) == 1 and audio[0]['codec_name'] == 'aac' and audio[0]['sample_rate'] == str(RATE)
                and audio[0]['channels'] == 1 and abs(float(audio[0]['duration']) - n / RATE) <= .15, 'MP4 stream mismatch')
        run('ffmpeg', '-nostdin', '-v', 'error', '-xerror', '-i', mp4, '-f', 'null', '-')
        results.append({'case': name, 'wav': wav.name, 'wav_sha256': sha(wav), 'mp4': mp4.name, 'mp4_sha256': sha(mp4),
                        'pcm_samples': len(data), 'reference': reference, 'voice_starts_samples': starts})
    report = {'status': 'SYNTHETIC_FIXTURES_HOST_VERIFIED_ONLY', 'rate': RATE, 'duration_seconds': n / RATE,
              'speech_samples': len(spoken), 'engine': run(engine, '--version').decode(errors='replace').splitlines()[0],
              'ffmpeg': run('ffmpeg', '-version').decode().splitlines()[0], 'cases': results,
              'limits': ['Synthetic voice and deterministic noise only; no inference performed.',
                         'Nominal 28 s crossing refers to placement of generated waveform, not actual word timestamps or selected Android cut.',
                         'No speech expected in silence/noise; check actual output manually; empty reference has no defined WER.']}
    (folder / 'manifest.json').write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    return report


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('directory', type=Path)
    print(json.dumps(generate(parser.parse_args().directory), ensure_ascii=False, indent=2))

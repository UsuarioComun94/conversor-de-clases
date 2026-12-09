"""Audit existing QA01 evidence without running ASR or claiming acoustic equivalence."""
import argparse
import hashlib
import json
import re
import zipfile
from decimal import Decimal
from pathlib import Path

RATE = 16000
PREFIX = 'qa01-evidence/'
START = re.compile(r'\bBLOQUE_INICIO numero=(\d+) muestras=(\d+) comienzo_audio_ms=(\d+) fin_audio_ms=(\d+) motor=parakeet_ultra\s*$')
END = re.compile(r'\bBLOQUE_FIN numero=(\d+) ms=(\d+) audio_segundos=(\d+) caracteres=(\d+)\s*$')
FINISH = re.compile(r'\bTRANSCRIPCION_FIN bloques=(\d+)\s*$')


def sha(data):
    return hashlib.sha256(data).hexdigest()


def require(ok, message):
    if not ok:
        raise ValueError(message)


def audit(zip_path, manifest_path, expected_zip, expected_manifest):
    blob = zip_path.read_bytes()
    manifest_blob = manifest_path.read_bytes()
    require(sha(blob) == expected_zip, 'ZIP hash mismatch')
    require(sha(manifest_blob) == expected_manifest, 'Manifest hash mismatch')
    with zipfile.ZipFile(zip_path) as z:
        names = z.namelist()
        require(len(names) == len(set(names)) and z.testzip() is None, 'Invalid ZIP')
        pipeline = json.loads(z.read(PREFIX + 'qa01-pipeline.json'))
        score = json.loads(z.read(PREFIX + 'qa01-score.json'))
        reconstruction = json.loads(z.read('qa01-corpus-evidence/reconstruction.json'))
        raw_rows = z.read(PREFIX + 'qa_segmentos.jsonl')
        raw_txt = z.read(PREFIX + 'transcription_partial.txt')
        raw_log = z.read(PREFIX + 'service.log')
    require(pipeline == score['pipeline'] and pipeline['case'] == 'QA01', 'Pipeline mismatch')
    require(reconstruction['manifest_sha256'] == expected_manifest, 'Reconstruction manifest mismatch')
    require(reconstruction['mp4_sha256'] == pipeline['inputSha256'] == score['input_sha256'], 'Input hash mismatch')
    require(score['apk_sha256'] == pipeline['apkSha256'], 'APK hash mismatch')
    require(sha(raw_rows) == pipeline['outputs']['segments'], 'Segment hash mismatch')
    require(sha(raw_txt) == pipeline['outputs']['txt'] == score['hypothesis_sha256'], 'TXT hash mismatch')
    rows = [json.loads(line) for line in raw_rows.decode('utf-8').splitlines()]
    require(len(rows) == pipeline['blocks'] > 0, 'Segment count mismatch')
    events = []
    starts, finishes = 0, 0
    for line in raw_log.decode('utf-8').splitlines():
        if 'TRANSCRIPCION_INICIO_SEGUNDO_PLANO motor=parakeet_ultra' in line:
            starts += 1
            require(not events and not finishes, 'Multiple sessions')
        elif match := START.search(line):
            require(starts == 1 and not finishes and len(events) % 2 == 0, 'Unexpected block start')
            events.append(tuple(map(int, match.groups())))
        elif match := END.search(line):
            require(starts == 1 and not finishes and len(events) % 2 == 1, 'Unexpected block end')
            events.append(tuple(map(int, match.groups())))
        elif match := FINISH.search(line):
            finishes += 1
            require(starts == finishes == 1 and len(events) == 2 * int(match[1]), 'Incomplete session')
        elif 'TRANSCRIPCION_ERROR' in line or 'TRANSCRIPCION_CANCELADA' in line:
            raise ValueError('Failed or cancelled session')
    require(starts == finishes == 1 and len(events) == 2 * len(rows), 'Missing log events')
    blocks, total = [], 0
    for i, row in enumerate(rows, 1):
        block, samples, start, end = events[2 * i - 2]
        finished, elapsed, seconds, chars = events[2 * i - 1]
        text = row['text']
        require(block == finished == row['block'] == i, 'Block order mismatch')
        require(row['timestampSource'] == 'chunk_bounds_not_word_timestamps', 'Timestamp source mismatch')
        require(start == row['startMs'] == total * 1000 // RATE, 'Block start mismatch')
        require(samples > 0 and elapsed > 0, 'Invalid sample/time count')
        total += samples
        require(end == row['endMs'] == total * 1000 // RATE and seconds == end // 1000, 'Block end mismatch')
        require(chars == len(text.encode('utf-16-le')) // 2, 'Character count mismatch')
        blocks.append(dict(block=i, samples=samples, start_ms=start, end_ms=end, elapsed_ms=elapsed, empty=not text.strip()))
    manifest = json.loads(manifest_blob, parse_float=Decimal)
    last = manifest['segmentos'][-1]
    source_samples = int(manifest['duracion_audio_segundos'] * RATE)
    require(int(last['hasta_s'] * RATE) == source_samples, 'Manifest duration mismatch')
    require(Decimal(str(pipeline['sourceAudioSeconds'])) * RATE == source_samples, 'Source duration mismatch')
    return dict(status='LOG_SAMPLE_ACCOUNTING_ONLY', artifact_sha256=expected_zip,
                manifest_sha256=expected_manifest, log_sha256=sha(raw_log),
                input_sha256=pipeline['inputSha256'], apk_sha256=pipeline['apkSha256'],
                rate=RATE, source_samples=source_samples, delivered_samples=total,
                delta_samples=total-source_samples, delta_ms=(total-source_samples)*1000/RATE,
                block_elapsed_ms=sum(b['elapsed_ms'] for b in blocks), blocks=blocks,
                final_reference_id=last['id'], final_reference_start_ms=int(last['desde_s']*1000),
                final_reference_end_ms=int(last['hasta_s']*1000),
                limitations=['No PCM samples, PTS, amplitude or waveform in artifact',
                             'Assumes verified baseline overlap=0 and no final padding for this input',
                             'Does not prove acoustic equivalence or physical performance'])


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('artifact', type=Path)
    p.add_argument('manifest', type=Path)
    p.add_argument('--artifact-sha', required=True)
    p.add_argument('--manifest-sha', required=True)
    a = p.parse_args()
    print(json.dumps(audit(a.artifact, a.manifest, a.artifact_sha, a.manifest_sha), indent=2))


if __name__ == '__main__':
    main()

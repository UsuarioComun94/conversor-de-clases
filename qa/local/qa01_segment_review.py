"""Text-only alignment of the frozen FLEURS benchmark; no acoustic certification."""
import argparse
import hashlib
import json
import re
import unicodedata
import zipfile
from pathlib import Path

ARTIFACT = 'fa3f9cd176861eb4fea4d0a888260e8cd4563c6dcec543586415c4e3cd2da04f'
MANIFEST = '1fc58dc70016dcac9079580f57aaa47507698ed50efc16271bfd6d8afae91c65'
REFERENCE = '835fb93a4f75e79c45f7b988ca7b33b2b7f0a8eb91e1d275663117e810215f95'
HYPOTHESIS = '42a46c82b3a731cb6ee361e16756497b87bbba4c0f10e2a7b6dbe7edb0054105'


def require(condition, message):
    if not condition:
        raise ValueError(message)


def sha(data):
    return hashlib.sha256(data).hexdigest()


def tokens(text):
    require('\ufffd' not in text, 'Replacement character in text')
    return re.findall(r'[^\W_]+', unicodedata.normalize('NFC', text.casefold()), flags=re.UNICODE)


def align(ref, hyp):
    n, m = len(ref), len(hyp)
    rows = [[(j, 0, j, 0) for j in range(m + 1)]]
    paths = [bytearray([0] + [3] * m)]
    for i, word in enumerate(ref, 1):
        row = [(i, i, 0, 0)]
        path = bytearray([2])
        for j, candidate in enumerate(hyp, 1):
            e, d, ins, s = rows[-1][j - 1]
            cost = int(word != candidate)
            diagonal = (e + cost, d, ins, s + cost)
            e, d, ins, s = rows[-1][j]
            delete = (e + 1, d + 1, ins, s)
            e, d, ins, s = row[-1]
            insert = (e + 1, d, ins + 1, s)
            best, op = min((diagonal, cost), (delete, 2), (insert, 3))
            row.append(best)
            path.append(op)
        rows.append(row)
        paths.append(path)
    i, j = n, m
    operations = []
    while i or j:
        op = paths[i][j]
        if op in (0, 1):
            i -= 1
            j -= 1
            operations.append((op, i, j))
        elif op == 2:
            i -= 1
            operations.append((op, i, None))
        else:
            j -= 1
            operations.append((op, min(i, n - 1), j))
    return rows[-1][-1], operations[::-1]


def review(artifact, manifest, reference):
    require(sha(artifact.read_bytes()) == ARTIFACT, 'Artifact SHA mismatch')
    manifest_bytes, reference_bytes = manifest.read_bytes(), reference.read_bytes()
    require(sha(manifest_bytes) == MANIFEST and sha(reference_bytes) == REFERENCE, 'Frozen reference mismatch')
    with zipfile.ZipFile(artifact) as z:
        require(z.testzip() is None, 'ZIP CRC failure')
        hypothesis = z.read('qa01-evidence/transcription_partial.txt')
        score = json.loads(z.read('qa01-evidence/qa01-score.json'))
    require(sha(hypothesis) == HYPOTHESIS == score['hypothesis_sha256'], 'Hypothesis SHA mismatch')
    ref = tokens(reference_bytes.decode('utf-8-sig'))
    hyp = tokens(hypothesis.decode('utf-8-sig'))
    segments = json.loads(manifest_bytes)['segmentos']
    combined, owners, report = [], [], []
    for i, segment in enumerate(segments):
        words = tokens(segment['text'])
        require(words, 'Empty segment')
        combined.extend(words)
        owners.extend([i] * len(words))
        report.append({'id': str(segment['id']), 'reference_words': len(words), 'matches': 0, 'S': 0, 'D': 0, 'I': 0})
    require(combined == ref and len(ref) == 449 and len(report) == 20, 'Reference segment mismatch')
    (edits, deletions, insertions, substitutions), ops = align(ref, hyp)
    require((deletions, insertions, substitutions) == (score['D'], score['I'], score['S']), 'Score differs from frozen CI')
    for op, r, _ in ops:
        report[owners[r]][('matches', 'S', 'D', 'I')[op]] += 1
    for row in report:
        require(row['matches'] + row['S'] + row['D'] == row['reference_words'], 'Alignment coverage mismatch')
        row['all_reference_words_deleted'] = row['D'] == row['reference_words']
    return {'status': 'TEXT_ALIGNMENT_ONLY', 'artifact_sha256': ARTIFACT, 'manifest_sha256': MANIFEST,
            'reference_sha256': REFERENCE, 'hypothesis_sha256': HYPOTHESIS, 'reference_words': len(ref),
            'hypothesis_words': len(hyp), 'S': substitutions, 'D': deletions, 'I': insertions,
            'WER_pct': round(100 * edits / len(ref), 6), 'segments_with_matches': sum(r['matches'] > 0 for r in report),
            'fully_deleted_segments': sum(r['all_reference_words_deleted'] for r in report), 'segments': report,
            'limitations': ['Minimum text edit alignment is not word timing or acoustic review.',
                            'Insertions assigned to next reference token, or last token at end.',
                            'No audio in artifact; cannot certify omitted spoken phrases or semantic fidelity.']}


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('artifact', type=Path)
    parser.add_argument('manifest', type=Path)
    parser.add_argument('reference', type=Path)
    args = parser.parse_args()
    print(json.dumps(review(args.artifact, args.manifest, args.reference), indent=2))

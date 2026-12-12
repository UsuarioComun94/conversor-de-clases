"""Candidate adoption guard, separate from the official QA01 numeric threshold."""
import argparse
import hashlib
import json
from pathlib import Path

FROZEN = {
    'input_sha256': '5b058349f59087f3643ab79215858944003bd7866c7c733281f4aa4795f963a3',
    'reference_sha256': '835fb93a4f75e79c45f7b988ca7b33b2b7f0a8eb91e1d275663117e810215f95',
    'scorer_sha256': '1f25c7ae3c9c3b30558621734e1f9123e65754b7edba7964e4a069549b18c241',
}


def require(ok, message):
    if not ok:
        raise ValueError(message)


def check_score(score):
    require(score['case'] == 'QA01' and score['words'] == 449, 'Wrong corpus')
    require(all(score[k] == v for k, v in FROZEN.items()), 'Corpus/scorer mismatch')
    require(all(type(score[k]) is int and score[k] >= 0 for k in ('S', 'D', 'I')), 'Invalid counts')
    errors = sum(score[k] for k in ('S', 'D', 'I'))
    require(abs(score['wer_pct'] - 100*errors/449) < 1e-6, 'Inconsistent WER')
    return dict(errors=errors, omissions=score['D'], wer_pct=score['wer_pct'], cer_pct=score['cer_pct'],
                no_regression=score['numeric_thresholds_pass'] is True and score['visible_internal_tokens'] == 0 and errors <= 13 and score['D'] <= 2)


def check_blocks(rows):
    require(bool(rows), 'Missing blocks')
    previous = 0
    for i, row in enumerate(rows, 1):
        end = row['endMs']
        require(row['block'] == i and row['startMs'] == previous and 0 < end-previous <= 28000, 'Unexpected candidate block boundaries')
        require(row['rawText'] == row['text'] and row['uncertaintyCount'] == 0, 'Rendered FLEURS differs from raw ASR')
        previous = end
    require(previous == 215616, 'Frozen PCM coverage changed')


def evaluate(folder):
    score = json.loads((folder/'qa01-score.json').read_text(encoding='utf-8'))
    result = check_score(score)
    raw = (folder/'qa_segmentos.jsonl').read_bytes()
    require(hashlib.sha256(raw).hexdigest() == score['pipeline']['outputs']['segments'], 'Segment hash mismatch')
    txt = (folder/'transcription_partial.txt').read_bytes()
    require(hashlib.sha256(txt).hexdigest() == score['hypothesis_sha256'] == score['pipeline']['outputs']['txt'], 'TXT hash mismatch')
    rows = [json.loads(line) for line in raw.splitlines()]
    require(len(rows) == score['pipeline']['blocks'], 'Block count mismatch')
    check_blocks(rows)
    return dict(status='CANDIDATE_REGRESSION_ONLY', baseline_run=48213931613, baseline_errors=13,
                baseline_omissions=2, blocks=len(rows), **result,
                formal_QA='PENDING_HUMAN_REVIEW', limits='FLEURS development corpus only; not QA02/03 or physical performance.')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('evidence', type=Path)
    report = evaluate(parser.parse_args().evidence)
    print(json.dumps(report, indent=2))
    raise SystemExit(0 if report['no_regression'] else 2)

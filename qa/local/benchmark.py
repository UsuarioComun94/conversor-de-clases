#!/usr/bin/env python3
"""Measure frozen Conversor QA01-QA03 thresholds; no network or ASR."""
import argparse
import json
import re
import unicodedata
from pathlib import Path

from media_gate import require, sha

LIMITS = {"QA01": (5, 1), "QA02": (10, 3), "QA03": (10, 3)}

def tokens(text):
    if "\ufffd" in text:
        raise ValueError("Texto contiene caracteres UTF-8 reemplazados")
    return re.findall(r"[^\W_]+", unicodedata.normalize("NFC", text.casefold()), flags=re.UNICODE)

def distance(ref, hyp):
    # Tuple: (total edits, deletions, insertions, substitutions).
    # For multiple minimum alignments, choose fewer deletions, then insertions.
    # Preserve co-optimal paths across rows for reproducible S/D/I.
    previous = [(j, 0, j, 0) for j in range(len(hyp) + 1)]
    for i, word in enumerate(ref, 1):
        current = [(i, i, 0, 0)]
        for j, candidate in enumerate(hyp, 1):
            e, d, ins, s = previous[j]
            deletion = e + 1, d + 1, ins, s
            e, d, ins, s = current[-1]
            insertion = e + 1, d, ins + 1, s
            e, d, ins, s = previous[j - 1]
            cost = int(word != candidate)
            diagonal = e + cost, d, ins, s + cost
            current.append(min(deletion, insertion, diagonal))
        previous = current
    return previous[-1]

def character_distance(ref, hyp):
    if not ref:
        return len(hyp)
    masks = {}
    for index, char in enumerate(ref):
        masks[char] = masks.get(char, 0) | (1 << index)
    positive, negative, edits = ~0, 0, len(ref)
    high = 1 << (len(ref) - 1)
    for char in hyp:
        equal = masks.get(char, 0)
        vertical = equal | negative
        horizontal = (((equal & positive) + positive) ^ positive) | equal
        plus = negative | ~(horizontal | positive)
        minus = positive & horizontal
        edits += bool(plus & high) - bool(minus & high)
        plus = (plus << 1) | 1
        minus <<= 1
        positive = minus | ~(vertical | plus)
        negative = plus & vertical
    return edits

def score(case, reference, hypothesis):
    ref = tokens(reference)
    require(bool(ref), "La referencia no contiene palabras")
    if case == "QA01":
        require(len(ref) == 449, f"La referencia FLEURS congelada debe tener 449 palabras; encontré {len(ref)}")
    internal = re.findall(r"<[^<>\n]+>|\[unk(?:nown)?\]", hypothesis, re.I)
    hyp = tokens(hypothesis)
    edits, deletions, insertions, substitutions = distance(ref, hyp)
    ref_chars, hyp_chars = " ".join(ref), " ".join(hyp)
    char_edits = character_distance(ref_chars, hyp_chars)
    wer_cap, del_cap = LIMITS[case]
    passes = 100 * edits <= wer_cap * len(ref) and 100 * deletions <= del_cap * len(ref) and not internal
    return {"case": case, "words": len(ref), "S": substitutions, "D": deletions, "I": insertions,
            "wer_pct": round(100 * edits / len(ref), 6), "omission_pct": round(100 * deletions / len(ref), 6),
            "insertion_pct": round(100 * insertions / len(ref), 6),
            "substitution_pct": round(100 * substitutions / len(ref), 6),
            "reference_characters": len(ref_chars), "character_edits": char_edits,
            "cer_pct": round(100 * char_edits / len(ref_chars), 6),
            "cer_policy": "same normalized tokens joined by single spaces",
            "visible_internal_tokens": len(internal), "numeric_thresholds_pass": passes,
            "formal_QA": "PENDING_HUMAN_REVIEW",
            "manual_review": ["provenance and consent", "block continuity", "no omitted or artificial duplicate phrases"]}

def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("case", choices=LIMITS)
    ap.add_argument("source", type=Path)
    ap.add_argument("reference", type=Path)
    ap.add_argument("hypothesis", type=Path)
    ap.add_argument("--apk-sha256", required=True, help="SHA256 de la APK usada para generar la hipótesis")
    ap.add_argument("--expected-source-sha256", required=True, help="SHA256 del corpus fijado antes de medir")
    ap.add_argument("--expected-reference-sha256", required=True, help="SHA256 de la referencia fijada antes de medir")
    ns = ap.parse_args()
    for arg in (ns.apk_sha256, ns.expected_source_sha256, ns.expected_reference_sha256):
        require(bool(re.fullmatch("[A-Fa-f0-9]{64}", arg)), "Se requiere SHA256 válido")
    require(sha(ns.source) == ns.expected_source_sha256.lower(), "Corpus ajeno al manifiesto congelado")
    require(sha(ns.reference) == ns.expected_reference_sha256.lower(), "Referencia ajena al manifiesto congelado")
    require(not ns.reference.samefile(ns.hypothesis),
            "No usar la misma ruta como referencia y como hipótesis")
    data = score(ns.case, ns.reference.read_text(encoding="utf-8-sig"), ns.hypothesis.read_text(encoding="utf-8-sig"))
    data.update({"apk_sha256": ns.apk_sha256.lower(), "input_sha256": ns.expected_source_sha256.lower(),
                 "reference_sha256": ns.expected_reference_sha256.lower(), "hypothesis_sha256": sha(ns.hypothesis),
                 "scorer_sha256": sha(Path(__file__)),
                 "normalization": "casefold-NFC-unicode-alphanumeric; no replacements"})
    print(json.dumps(data, ensure_ascii=False, indent=2))
    raise SystemExit(0 if data["numeric_thresholds_pass"] else 2)

if __name__ == "__main__":
    main()

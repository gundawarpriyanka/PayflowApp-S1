"""Evaluation of the deterministic risk-scoring model (rules -> score -> policy) on a small
hand-labelled synthetic dataset (tests/data/labelled_cases.json, 40 cases: 15 fraud, 25 legit).

Positive prediction = decision REVIEW or BLOCK (the payment is stopped or held for a human).
Thresholds and why:
  * recall    >= 0.80 - missing fraud costs the full amount; we accept a few misses of
                        low-signal fraud that the rules cannot see without more features.
  * precision >= 0.80 - every false positive is a held payout + a manual review; keep the
                        review queue mostly real fraud.
  * false-positive rate <= 0.10 of legit payments.
  * BLOCK precision == 1.0 - an outright block of a genuine customer is the worst outcome, so
                        every BLOCK in the dataset must be fraud (AI never blocks on its own).
Results (rules provider, no AI) are printed with `pytest -s` and recorded in README.md.
"""
import json
from datetime import datetime, timedelta, timezone
from pathlib import Path

from app.services import policy
from app.services.risk_scoring import Features, combine_scores, evaluate_rules

DATA = Path(__file__).parent / "data" / "labelled_cases.json"


def ist_time(hour: int) -> datetime:
    return datetime(2026, 12, 14, hour, 15, tzinfo=timezone(timedelta(hours=5, minutes=30)))


def predict(case: dict) -> str:
    r = evaluate_rules(case["amount"], Features(**case["features"]), ist_time(case["ist_hour"]))
    final = combine_scores(r.score, None)
    return policy.decide(hard_block=r.hard_block, rules_score=r.score, final_score=final,
                         ai_status="SKIPPED", amount=case["amount"]).decision


def evaluate() -> dict:
    cases = json.loads(DATA.read_text(encoding="utf-8"))["cases"]
    tp = fp = fn = tn = 0
    blocks = blocks_fraud = 0
    for c in cases:
        d = predict(c)
        flagged, fraud = d != "ALLOW", c["label"] == "fraud"
        tp += flagged and fraud
        fp += flagged and not fraud
        fn += (not flagged) and fraud
        tn += (not flagged) and not fraud
        if d == "BLOCK":
            blocks += 1
            blocks_fraud += fraud
    return {"n": len(cases), "tp": tp, "fp": fp, "fn": fn, "tn": tn,
            "precision": tp / (tp + fp), "recall": tp / (tp + fn), "fpr": fp / (fp + tn),
            "block_precision": blocks_fraud / blocks if blocks else 1.0, "blocks": blocks}


def test_dataset_shape():
    cases = json.loads(DATA.read_text(encoding="utf-8"))["cases"]
    assert len(cases) == 40
    assert sum(c["label"] == "fraud" for c in cases) == 15


def test_model_meets_thresholds():
    m = evaluate()
    print(f"\nEVAL n={m['n']} TP={m['tp']} FP={m['fp']} FN={m['fn']} TN={m['tn']} "
          f"precision={m['precision']:.3f} recall={m['recall']:.3f} fpr={m['fpr']:.3f} "
          f"blocks={m['blocks']} block_precision={m['block_precision']:.3f}")
    assert m["recall"] >= 0.80
    assert m["precision"] >= 0.80
    assert m["fpr"] <= 0.10
    assert m["block_precision"] == 1.0

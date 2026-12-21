"""Unit tests: every rule, score combination, risk levels and the policy table."""
from datetime import datetime, timezone

import pytest

from app.services import policy
from app.services.risk_scoring import Features, combine_scores, evaluate_rules, hour_bucket, ist_hour, risk_level

NOON_IST = datetime(2026, 12, 14, 6, 30, tzinfo=timezone.utc)      # 12:00 IST
NIGHT_IST = datetime(2026, 12, 13, 21, 30, tzinfo=timezone.utc)    # 03:00 IST
BASE = Features(customer_successful_count=5, customer_avg_amount=1_000_000)  # ₹10,000 avg, known customer
LOW = 500_000  # ₹5,000


def rules(amount=LOW, now=NOON_IST, **kw):
    f = Features(**({"customer_successful_count": 5, "customer_avg_amount": 1_000_000} | kw))
    return evaluate_rules(amount, f, now)


def test_clean_payment_has_no_hits():
    r = rules()
    assert r.score == 0 and r.hits == [] and not r.hard_block


def test_amount_limit_exceeded_is_hard_block():
    assert "AMOUNT_LIMIT_EXCEEDED" not in rules(amount=50_000_000).hard_blocks   # exactly ₹5L is allowed
    r = rules(amount=50_000_001, customer_avg_amount=40_000_000)
    assert r.hard_blocks == ["AMOUNT_LIMIT_EXCEEDED"] and r.score == 100


@pytest.mark.parametrize("amount,hit", [(20_000_000, False), (20_000_001, True)])
def test_high_amount(amount, hit):
    r = rules(amount=amount, customer_avg_amount=10_000_000)
    assert ("HIGH_AMOUNT" in r.hits) is hit
    assert r.score == (40 if hit else 0)


@pytest.mark.parametrize("attempts,hit,hard", [(2, False, False), (3, True, False), (5, True, False), (6, True, True)])
def test_velocity(attempts, hit, hard):
    r = rules(customer_attempts_last_hour=attempts)
    assert ("HIGH_VELOCITY" in r.hits) is hit
    assert ("VELOCITY_LIMIT_EXCEEDED" in r.hard_blocks) is hard
    if hit and not hard:
        assert r.score == 25


@pytest.mark.parametrize("failed,hit,hard", [(1, False, False), (2, True, False), (4, True, False), (5, True, True)])
def test_repeated_failures(failed, hit, hard):
    r = rules(customer_failed_last_24h=failed)
    assert ("REPEATED_FAILURES" in r.hits) is hit
    assert ("FAILURE_LIMIT_EXCEEDED" in r.hard_blocks) is hard
    if hit and not hard:
        assert r.score == 25


def test_unusual_amount():
    assert "UNUSUAL_AMOUNT" not in rules(amount=3_000_000).hits          # exactly 3x avg
    assert rules(amount=3_000_001).hits == ["UNUSUAL_AMOUNT"]
    assert rules(amount=3_000_001).score == 20
    assert "UNUSUAL_AMOUNT" not in rules(amount=9_000_000, customer_avg_amount=None).hits  # no history


def test_new_customer_high_value():
    r = rules(amount=15_000_001, customer_successful_count=0, customer_avg_amount=None)
    assert r.hits == ["NEW_CUSTOMER_HIGH_VALUE"] and r.score == 15
    assert "NEW_CUSTOMER_HIGH_VALUE" not in rules(amount=15_000_000, customer_successful_count=0,
                                                  customer_avg_amount=None).hits
    assert "NEW_CUSTOMER_HIGH_VALUE" not in rules(amount=15_000_001, customer_avg_amount=10_000_000).hits


def test_odd_hour_in_ist():
    assert rules(now=NIGHT_IST).hits == ["ODD_HOUR"] and rules(now=NIGHT_IST).score == 10
    assert ist_hour(datetime(2026, 12, 13, 18, 30, tzinfo=timezone.utc)) == 0   # 00:00 IST -> odd
    assert "ODD_HOUR" in rules(now=datetime(2026, 12, 13, 18, 30, tzinfo=timezone.utc)).hits
    assert "ODD_HOUR" not in rules(now=datetime(2026, 12, 13, 23, 30, tzinfo=timezone.utc)).hits  # 05:00 IST
    assert hour_bucket(3) == "night_00_05" and hour_bucket(13) == "afternoon_12_17"


def test_score_sums_and_caps_at_100():
    r = rules(amount=40_000_000, customer_attempts_last_hour=4, customer_failed_last_24h=3,
              customer_successful_count=0, customer_avg_amount=1_000_000, now=NIGHT_IST)
    assert set(r.hits) == {"HIGH_AMOUNT", "HIGH_VELOCITY", "REPEATED_FAILURES", "UNUSUAL_AMOUNT",
                           "NEW_CUSTOMER_HIGH_VALUE", "ODD_HOUR"}
    assert r.score == 100  # 40+25+25+20+15+10 = 135 -> capped


def test_combine_scores_ai_only_raises():
    assert combine_scores(55, None) == 55
    assert combine_scores(55, 20) == 55
    assert combine_scores(10, 85) == 85


@pytest.mark.parametrize("score,level", [(0, "LOW"), (39, "LOW"), (40, "MEDIUM"), (74, "MEDIUM"), (75, "HIGH"), (100, "HIGH")])
def test_risk_levels(score, level):
    assert risk_level(score) == level


@pytest.mark.parametrize("hard,rules_score,final,ai_status,amount,expected", [
    (True, 100, 100, "OK", 60_000_000, "BLOCK"),       # hard block
    (True, 100, 100, "SKIPPED", 500_000, "BLOCK"),     # hard block without AI
    (False, 80, 95, "OK", 500_000, "BLOCK"),           # rules >= 75 and final >= 90
    (False, 90, 90, "SKIPPED", 500_000, "BLOCK"),
    (False, 74, 100, "OK", 500_000, "REVIEW"),         # AI alone can never BLOCK
    (False, 0, 100, "OK", 500_000, "REVIEW"),          # AI alone can never BLOCK
    (False, 80, 85, "OK", 500_000, "REVIEW"),          # rules high but final < 90
    (False, 40, 40, "OK", 500_000, "REVIEW"),
    (False, 0, 39, "OK", 500_000, "ALLOW"),
    (False, 0, 10, "OK", 500_000, "ALLOW"),
])
def test_policy_table(hard, rules_score, final, ai_status, amount, expected):
    assert policy.decide(hard_block=hard, rules_score=rules_score, final_score=final,
                         ai_status=ai_status, amount=amount).decision == expected


@pytest.mark.parametrize("status", ["TIMEOUT", "ERROR"])
def test_ai_failure_adds_reason_and_never_silently_allows_high_amount(status):
    d = policy.decide(hard_block=False, rules_score=0, final_score=0, ai_status=status, amount=20_000_001)
    assert d.decision == "REVIEW" and "AI_UNAVAILABLE" in d.extra_reason_codes
    small = policy.decide(hard_block=False, rules_score=0, final_score=0, ai_status=status, amount=500_000)
    assert small.decision == "ALLOW" and small.extra_reason_codes == ("AI_UNAVAILABLE",)
    blocked = policy.decide(hard_block=True, rules_score=100, final_score=100, ai_status=status, amount=60_000_000)
    assert blocked.decision == "BLOCK"


def test_ai_ok_or_skipped_adds_no_reason():
    for s in ("OK", "SKIPPED"):
        assert policy.decide(hard_block=False, rules_score=0, final_score=0, ai_status=s,
                             amount=500_000).extra_reason_codes == ()

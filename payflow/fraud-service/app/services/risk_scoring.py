"""Deterministic rules + score combination (contract §7).

Amounts are integer paise. The rules are the evaluated "risk-scoring model"
(see tests/test_model_evaluation.py and README for the evaluation results).
"""
from dataclasses import dataclass, field
from datetime import datetime, timezone
from zoneinfo import ZoneInfo

IST = ZoneInfo("Asia/Kolkata")

# Thresholds (paise)
AMOUNT_HARD_LIMIT = 50_000_000      # ₹5,00,000
HIGH_AMOUNT = 20_000_000            # ₹2,00,000
NEW_CUSTOMER_HIGH_VALUE = 15_000_000  # ₹1,50,000

# Rule weights
RULE_POINTS = {
    "HIGH_AMOUNT": 40,
    "HIGH_VELOCITY": 25,
    "REPEATED_FAILURES": 25,
    "UNUSUAL_AMOUNT": 20,
    "NEW_CUSTOMER_HIGH_VALUE": 15,
    "ODD_HOUR": 10,
}
HARD_BLOCK_CODES = ("AMOUNT_LIMIT_EXCEEDED", "VELOCITY_LIMIT_EXCEEDED", "FAILURE_LIMIT_EXCEEDED")

RULE_TEXT = {
    "AMOUNT_LIMIT_EXCEEDED": "amount above the ₹5,00,000 per-payment limit",
    "VELOCITY_LIMIT_EXCEEDED": "6 or more attempts by this customer in the last hour",
    "FAILURE_LIMIT_EXCEEDED": "5 or more failed payments by this customer in 24h",
    "HIGH_AMOUNT": "amount above ₹2,00,000",
    "HIGH_VELOCITY": "3 or more attempts by this customer in the last hour",
    "REPEATED_FAILURES": "2 or more failed payments by this customer in 24h",
    "UNUSUAL_AMOUNT": "amount more than 3x the customer's average",
    "NEW_CUSTOMER_HIGH_VALUE": "first successful payment would be above ₹1,50,000",
    "ODD_HOUR": "payment between 00:00 and 04:59 IST",
}


@dataclass(frozen=True)
class Features:
    customer_attempts_last_hour: int = 0
    customer_failed_last_24h: int = 0
    customer_successful_count: int = 0
    customer_avg_amount: int | None = None
    minutes_since_payment_created: float | None = None


@dataclass
class RuleResult:
    score: int
    hits: list[str] = field(default_factory=list)          # scoring rules that fired
    hard_blocks: list[str] = field(default_factory=list)   # hard-block rules that fired

    @property
    def reason_codes(self) -> list[str]:
        return self.hard_blocks + self.hits

    @property
    def hard_block(self) -> bool:
        return bool(self.hard_blocks)


def ist_hour(now: datetime | None = None) -> int:
    now = now or datetime.now(timezone.utc)
    if now.tzinfo is None:
        now = now.replace(tzinfo=timezone.utc)
    return now.astimezone(IST).hour


def hour_bucket(hour: int) -> str:
    if hour < 5:
        return "night_00_05"
    if hour < 12:
        return "morning_05_12"
    if hour < 17:
        return "afternoon_12_17"
    return "evening_17_24"


def evaluate_rules(amount: int, f: Features, now: datetime | None = None) -> RuleResult:
    hits: list[str] = []
    hard: list[str] = []
    if amount > AMOUNT_HARD_LIMIT:
        hard.append("AMOUNT_LIMIT_EXCEEDED")
    if amount > HIGH_AMOUNT:
        hits.append("HIGH_AMOUNT")
    if f.customer_attempts_last_hour >= 3:
        hits.append("HIGH_VELOCITY")
    if f.customer_attempts_last_hour >= 6:
        hard.append("VELOCITY_LIMIT_EXCEEDED")
    if f.customer_failed_last_24h >= 2:
        hits.append("REPEATED_FAILURES")
    if f.customer_failed_last_24h >= 5:
        hard.append("FAILURE_LIMIT_EXCEEDED")
    if f.customer_avg_amount is not None and f.customer_avg_amount > 0 and amount > 3 * f.customer_avg_amount:
        hits.append("UNUSUAL_AMOUNT")
    if f.customer_successful_count == 0 and amount > NEW_CUSTOMER_HIGH_VALUE:
        hits.append("NEW_CUSTOMER_HIGH_VALUE")
    if ist_hour(now) <= 4:
        hits.append("ODD_HOUR")
    score = min(100, sum(RULE_POINTS[h] for h in hits))
    if hard:
        # Interpretation: a hard-block rule is maximum risk, so the score reflects it.
        score = 100
    return RuleResult(score=score, hits=hits, hard_blocks=hard)


def combine_scores(rules_score: int, ai_score: int | None) -> int:
    """AI can only RAISE the score, never lower it."""
    return max(rules_score, ai_score or 0)


def risk_level(score: int) -> str:
    if score >= 75:
        return "HIGH"
    if score >= 40:
        return "MEDIUM"
    return "LOW"

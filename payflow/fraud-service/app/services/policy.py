"""policy.py - the ONLY place a fraud decision is made. Deterministic.

Table (first match wins):
  1. any hard-block rule                         -> BLOCK
  2. final_score >= 90 AND rules_score >= 75     -> BLOCK   (AI alone can never BLOCK)
  3. final_score >= 40                           -> REVIEW
  4. otherwise                                   -> ALLOW
AI failure (TIMEOUT/ERROR): reason AI_UNAVAILABLE is added and, if the amount is
above ₹2,00,000, the decision is at least REVIEW (never silently ALLOW).
"""
from dataclasses import dataclass

from app.services.risk_scoring import HIGH_AMOUNT

ALLOW, REVIEW, BLOCK = "ALLOW", "REVIEW", "BLOCK"
AI_FAILED_STATUSES = ("TIMEOUT", "ERROR")


@dataclass(frozen=True)
class PolicyDecision:
    decision: str
    extra_reason_codes: tuple[str, ...] = ()


def decide(*, hard_block: bool, rules_score: int, final_score: int, ai_status: str, amount: int) -> PolicyDecision:
    if hard_block:
        decision = BLOCK
    elif final_score >= 90 and rules_score >= 75:
        decision = BLOCK
    elif final_score >= 40:
        decision = REVIEW
    else:
        decision = ALLOW

    extra: tuple[str, ...] = ()
    if ai_status in AI_FAILED_STATUSES:
        extra = ("AI_UNAVAILABLE",)
        if amount > HIGH_AMOUNT and decision == ALLOW:
            decision = REVIEW
    return PolicyDecision(decision, extra)

"""Orchestrates one assessment: rules -> AI provider -> scoring -> policy -> persist."""
import hashlib
import logging
import secrets
import string
from datetime import datetime, timezone

from sqlalchemy import select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

from app.db.models import Assessment
from app.providers.base import AIFeatures, AIResult, FraudAIProvider
from app.schemas import AssessmentRequest, AssessmentResult
from app.services import policy
from app.services.risk_scoring import (RULE_TEXT, Features, combine_scores, evaluate_rules,
                                       hour_bucket, ist_hour, risk_level)

log = logging.getLogger(__name__)
_ALNUM = string.ascii_uppercase + string.digits


def utc_now() -> datetime:
    """Clock seam (tests pin it so ODD_HOUR is deterministic)."""
    return datetime.now(timezone.utc)


def new_assessment_id() -> str:
    return "FRA-" + "".join(secrets.choice(_ALNUM) for _ in range(12))


def paise_to_inr(paise: int | None) -> float | None:
    return None if paise is None else round(paise / 100, 2)


def to_result(a: Assessment) -> AssessmentResult:
    return AssessmentResult(assessment_id=a.assessment_id, risk_score=a.final_score, risk_level=a.risk_level,
                            decision=a.decision, reason_codes=list(a.reason_codes), explanation=a.explanation,
                            provider=a.provider, model=a.model, ai_status=a.ai_status)


def build_ai_features(req: AssessmentRequest, rule_hits: list[str], rules_score: int, now: datetime) -> AIFeatures:
    f = req.features
    return AIFeatures(
        amount_inr=paise_to_inr(req.amount), currency=req.currency, payment_method=req.payment_method,
        hour_bucket_ist=hour_bucket(ist_hour(now)),
        customer_attempts_last_hour=f.customer_attempts_last_hour,
        customer_failed_last_24h=f.customer_failed_last_24h,
        customer_successful_count=f.customer_successful_count,
        customer_avg_amount_inr=paise_to_inr(f.customer_avg_amount),
        minutes_since_payment_created=f.minutes_since_payment_created,
        rule_hits=rule_hits, rules_score=rules_score,
        synthetic_fraud_marker="fraud" in (req.customer_ref or "").lower(),
    )


def _safe_assess(provider: FraudAIProvider, features: AIFeatures) -> AIResult:
    try:
        return provider.assess(features)
    except Exception as exc:  # noqa: BLE001 - belt and braces: providers must not raise
        log.warning("provider %s raised %s", provider.name, type(exc).__name__)
        return AIResult(score=None, explanation="AI analysis failed", status="ERROR", latency_ms=None)


def _explain(decision: str, reason_codes: list[str], ai: AIResult) -> str:
    rule_parts = [RULE_TEXT[c] for c in reason_codes if c in RULE_TEXT]
    text = f"{decision}: " + ("; ".join(rule_parts) if rule_parts else "no rule triggered")
    if ai.status == "OK" and ai.explanation:
        text += f". AI: {ai.explanation}"
    elif ai.status in policy.AI_FAILED_STATUSES:
        text += f". AI unavailable ({ai.status.lower()}); deterministic policy applied"
    return text[:2000]


def assess_payment(db: Session, req: AssessmentRequest, provider: FraudAIProvider,
                   now: datetime | None = None) -> AssessmentResult:
    existing = db.scalar(select(Assessment).where(Assessment.payment_id == req.payment_id))
    if existing is not None:
        return to_result(existing)

    now = now or utc_now()
    f = req.features
    rules = evaluate_rules(req.amount, Features(
        customer_attempts_last_hour=f.customer_attempts_last_hour,
        customer_failed_last_24h=f.customer_failed_last_24h,
        customer_successful_count=f.customer_successful_count,
        customer_avg_amount=f.customer_avg_amount,
        minutes_since_payment_created=f.minutes_since_payment_created,
    ), now)

    ai = _safe_assess(provider, build_ai_features(req, rules.reason_codes, rules.score, now))
    ai_score = ai.score if ai.status == "OK" else None
    final = combine_scores(rules.score, ai_score)
    result = policy.decide(hard_block=rules.hard_block, rules_score=rules.score, final_score=final,
                           ai_status=ai.status, amount=req.amount)

    reason_codes = rules.reason_codes + list(result.extra_reason_codes)
    if ai.status == "OK":
        reason_codes += [c for c in ai.reason_codes if c not in reason_codes]

    row = Assessment(
        assessment_id=new_assessment_id(), payment_id=req.payment_id, merchant_id=req.merchant_id,
        customer_ref_hash=hashlib.sha256(req.customer_ref.encode()).hexdigest() if req.customer_ref else None,
        amount=req.amount, currency=req.currency, payment_method=req.payment_method,
        features=f.model_dump(), rules_score=rules.score, ai_score=ai_score, final_score=final,
        risk_level=risk_level(final), decision=result.decision, reason_codes=reason_codes,
        explanation=_explain(result.decision, reason_codes, ai), provider=provider.name,
        model=ai.model, prompt_version=provider.prompt_version, ai_status=ai.status,
        ai_latency_ms=ai.latency_ms, review_status="PENDING" if result.decision == policy.REVIEW else "NONE",
        created_at=now,
    )
    db.add(row)
    try:
        db.commit()
    except IntegrityError:
        # Concurrent request for the same payment_id won the race: return its assessment.
        db.rollback()
        existing = db.scalar(select(Assessment).where(Assessment.payment_id == req.payment_id))
        if existing is None:
            raise
        return to_result(existing)
    log.info("assessment %s payment=%s decision=%s score=%s provider=%s ai_status=%s",
             row.assessment_id, row.payment_id, row.decision, row.final_score, row.provider, row.ai_status)
    return to_result(row)

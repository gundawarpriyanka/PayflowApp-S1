from datetime import datetime, timezone
from typing import Literal

from fastapi import APIRouter, Depends, Header, Query, Request
from sqlalchemy import func, select, true
from sqlalchemy.orm import Session

from app.config.settings import get_settings
from app.core.errors import ApiError, request_id_of
from app.core.security import require_admin
from app.db.models import Assessment
from app.db.session import get_db
from app.schemas import ReviewRequest, iso_utc
from app.services.downstream import apply_review

router = APIRouter(prefix="/api/v1/admin/fraud", tags=["admin"], dependencies=[Depends(require_admin)])


def serialize(a: Assessment, with_features: bool = False) -> dict:
    out = {
        "assessment_id": a.assessment_id, "payment_id": a.payment_id, "merchant_id": a.merchant_id,
        "amount": a.amount, "currency": a.currency, "payment_method": a.payment_method,
        "risk_score": a.final_score, "rules_score": a.rules_score, "ai_score": a.ai_score,
        "final_score": a.final_score, "risk_level": a.risk_level, "decision": a.decision,
        "reason_codes": list(a.reason_codes), "explanation": a.explanation, "provider": a.provider,
        "model": a.model, "prompt_version": a.prompt_version, "ai_status": a.ai_status,
        "ai_latency_ms": a.ai_latency_ms, "review_status": a.review_status, "reviewed_by": a.reviewed_by,
        "review_note": a.review_note, "reviewed_at": iso_utc(a.reviewed_at), "created_at": iso_utc(a.created_at),
    }
    if with_features:
        out["features"] = a.features
    return out


@router.get("/assessments")
def list_assessments(
    decision: Literal["ALLOW", "REVIEW", "BLOCK"] | None = None,
    risk_level: Literal["LOW", "MEDIUM", "HIGH", "UNKNOWN"] | None = None,
    review_status: Literal["NONE", "PENDING", "APPROVED", "REJECTED"] | None = None,
    merchant_id: str | None = None,
    page: int = Query(0, ge=0),
    size: int = Query(20, ge=1, le=100),
    db: Session = Depends(get_db),
):
    conds = []
    if decision:
        conds.append(Assessment.decision == decision)
    if risk_level:
        conds.append(Assessment.risk_level == risk_level)
    if review_status:
        conds.append(Assessment.review_status == review_status)
    if merchant_id:
        conds.append(Assessment.merchant_id == merchant_id)
    total = db.scalar(select(func.count()).select_from(Assessment).where(*conds)) or 0
    rows = db.scalars(select(Assessment).where(*conds)
                      .order_by(Assessment.created_at.desc(), Assessment.assessment_id)
                      .offset(page * size).limit(size)).all()
    return {"data": [serialize(r) for r in rows], "page": page, "size": size, "total": total}


@router.get("/stats")
def stats(db: Session = Depends(get_db)):
    def grouped(col) -> dict:
        return {k: v for k, v in db.execute(select(col, func.count()).group_by(col)).all()}

    by_decision = {k: 0 for k in ("ALLOW", "REVIEW", "BLOCK")} | grouped(Assessment.decision)
    by_level = {k: 0 for k in ("LOW", "MEDIUM", "HIGH", "UNKNOWN")} | grouped(Assessment.risk_level)
    total = db.scalar(select(func.count()).select_from(Assessment)) or 0
    ai_failures = db.scalar(select(func.count()).select_from(Assessment)
                            .where(Assessment.ai_status.in_(("TIMEOUT", "ERROR")))) or 0
    avg_latency = db.scalar(select(func.avg(Assessment.ai_latency_ms))
                            .where(Assessment.ai_status != "SKIPPED", Assessment.ai_latency_ms.is_not(None)))
    pending = db.scalar(select(func.count()).select_from(Assessment)
                        .where(Assessment.review_status == "PENDING")) or 0
    code = func.jsonb_array_elements_text(Assessment.reason_codes).table_valued("value").alias("rc")
    top = db.execute(select(code.c.value, func.count()).select_from(Assessment).join(code, true())
                     .group_by(code.c.value).order_by(func.count().desc(), code.c.value).limit(10)).all()
    return {
        "total": total, "by_decision": by_decision, "by_risk_level": by_level,
        "by_provider": grouped(Assessment.provider), "ai_failures": ai_failures,
        "avg_ai_latency_ms": round(float(avg_latency), 1) if avg_latency is not None else None,
        "pending_reviews": pending, "top_reason_codes": [{"code": c, "count": n} for c, n in top],
        "provider_configured": get_settings().fraud_provider,
    }


@router.get("/assessments/{assessment_id}")
def get_assessment(assessment_id: str, db: Session = Depends(get_db)):
    a = db.get(Assessment, assessment_id)
    if a is None:
        raise ApiError(404, "not_found", "assessment not found")
    return serialize(a, with_features=True)


@router.post("/assessments/{assessment_id}/review")
def review(assessment_id: str, body: ReviewRequest, request: Request, db: Session = Depends(get_db),
           x_pf_user_id: str | None = Header(default=None)):
    a = db.get(Assessment, assessment_id, with_for_update=True)
    if a is None:
        raise ApiError(404, "not_found", "assessment not found")
    if a.decision != "REVIEW" or a.review_status != "PENDING":
        db.rollback()
        raise ApiError(409, "invalid_state_transition",
                       f"only PENDING reviews can be decided (decision={a.decision}, review_status={a.review_status})")
    # Downstream first (both endpoints are idempotent); only then mark the review done,
    # so a failed downstream call leaves the review PENDING and it can be retried.
    downstream = apply_review(get_settings(), a.payment_id, body.action, request_id_of(request))
    a.review_status = "APPROVED" if body.action == "APPROVE" else "REJECTED"
    a.reviewed_by = (x_pf_user_id or "admin")[:64]
    a.review_note = body.note
    a.reviewed_at = datetime.now(timezone.utc)
    db.commit()
    return serialize(a, with_features=True) | {"downstream": downstream}

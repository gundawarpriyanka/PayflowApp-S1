"""Idempotent, order-tolerant event ingestion.

1. processed_events(event_id) dedupes redeliveries (outbox is at-least-once).
2. payment_facts is upserted only if the event is not older than what we already hold
   (updated_at = event created_at), so out-of-order delivery never regresses a status.
Both happen in ONE transaction.
"""
import logging

from sqlalchemy import func
from sqlalchemy.dialects.postgresql import insert as pg_insert
from sqlalchemy.orm import Session

from app.db.models import PaymentFact, ProcessedEvent
from app.schemas import EventIn, as_utc

log = logging.getLogger(__name__)


def ingest_event(db: Session, ev: EventIn) -> dict:
    marked = db.execute(pg_insert(ProcessedEvent).values(event_id=ev.event_id)
                        .on_conflict_do_nothing(index_elements=[ProcessedEvent.event_id])
                        .returning(ProcessedEvent.event_id)).first()
    if marked is None:
        db.rollback()
        return {"event_id": ev.event_id, "status": "duplicate"}

    p = ev.data.payment
    fraud = p.fraud
    decision = fraud.decision if fraud else None
    event_time = as_utc(ev.created_at)
    values = dict(
        payment_id=p.payment_id, merchant_id=p.merchant_id, order_id=p.order_id, customer_id=p.customer_id,
        amount=p.amount, currency=p.currency, status=p.status, payment_method=p.payment_method,
        fraud_decision=decision, risk_level=fraud.risk_level if fraud else None,
        risk_score=fraud.risk_score if fraud else None, flagged=decision in ("REVIEW", "BLOCK"),
        failure_code=p.failure_code, created_at=as_utc(p.created_at) if p.created_at else event_time,
        updated_at=event_time,
    )
    stmt = pg_insert(PaymentFact).values(**values)
    ex = stmt.excluded
    update_cols = {c: getattr(ex, c) for c in values if c not in ("payment_id", "created_at")}
    update_cols["created_at"] = func.least(PaymentFact.created_at, ex.created_at)
    applied = db.execute(stmt.on_conflict_do_update(index_elements=[PaymentFact.payment_id], set_=update_cols,
                                                    where=PaymentFact.updated_at <= ex.updated_at)
                         .returning(PaymentFact.payment_id)).first()
    db.commit()
    status = "processed" if applied else "stale"
    log.info("event %s type=%s payment=%s -> %s", ev.event_id, ev.type, p.payment_id, status)
    return {"event_id": ev.event_id, "status": status}

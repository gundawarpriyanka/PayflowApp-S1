"""KPI queries. `merchant_id=None` means platform-wide (admin)."""
import csv
import io
from collections.abc import Iterator
from datetime import datetime

from sqlalchemy import func, literal_column, select
from sqlalchemy.orm import Session, sessionmaker

from app.db.models import PaymentFact
from app.db.session import get_engine
from app.schemas import iso_utc
from app.services import periods as P

SUCCEEDED, FAILED, CANCELLED = "SUCCEEDED", "FAILED", "CANCELLED"
PENDING_STATUSES = ("PENDING", "PROCESSING")


def _conds(merchant_id: str | None, start: datetime | None = None, stop: datetime | None = None) -> list:
    c = []
    if merchant_id:
        c.append(PaymentFact.merchant_id == merchant_id)
    if start:
        c.append(PaymentFact.created_at >= start)
    if stop:
        c.append(PaymentFact.created_at < stop)
    return c


def _count_where(cond):
    return func.count().filter(cond)


def success_rate(succeeded: int, failed: int) -> float:
    return round(100.0 * succeeded / (succeeded + failed), 1) if (succeeded + failed) else 0.0


def summary(db: Session, merchant_id: str | None, frm: str | None, to: str | None) -> dict:
    start, stop = P.parse_range(frm, to)
    F = PaymentFact
    row = db.execute(select(
        func.count(),
        func.coalesce(func.sum(F.amount).filter(F.status == SUCCEEDED), 0),
        _count_where(F.status == SUCCEEDED), _count_where(F.status == FAILED),
        _count_where(F.status.in_(PENDING_STATUSES)), _count_where(F.status == CANCELLED),
        _count_where(F.flagged.is_(True)), _count_where(F.fraud_decision == "BLOCK"),
    ).where(*_conds(merchant_id, start, stop))).one()
    total, volume, ok, failed, pending, cancelled, flagged, blocked = (int(x) for x in row)
    return {
        "total_volume": volume, "successful_payments": ok, "failed_payments": failed,
        "pending_payments": pending, "cancelled_payments": cancelled, "total_payments": total,
        "success_rate": success_rate(ok, failed),
        "average_transaction_value": (volume // ok) if ok else 0,
        "flagged_transactions": flagged, "blocked_transactions": blocked,
        "available_balance": None, "held_balance": None, "currency": "INR",
    }


def revenue(db: Session, merchant_id: str | None, granularity: str, frm: str | None, to: str | None) -> dict:
    buckets = P.revenue_periods(granularity, frm, to)
    start = P.ist_midnight_utc(buckets[0])
    stop = P.ist_midnight_utc(P.next_bucket(buckets[-1], granularity))
    F = PaymentFact
    if granularity not in ("day", "week", "month"):  # also guards the literal below
        raise ValueError("bad granularity")
    # literals (not bind params) so SELECT and GROUP BY are the identical expression
    period = func.date_trunc(literal_column(f"'{granularity}'"),
                             func.timezone(literal_column("'Asia/Kolkata'"), F.created_at)).label("p")
    rows = db.execute(select(period, func.sum(F.amount), func.count())
                      .where(F.status == SUCCEEDED, *_conds(merchant_id, start, stop))
                      .group_by(period)).all()
    found = {p.date(): (int(v), int(n)) for p, v, n in rows}
    return {"granularity": granularity,
            "data": [{"period": P.label(b, granularity), "volume": found.get(b, (0, 0))[0],
                      "count": found.get(b, (0, 0))[1]} for b in buckets]}


def status_breakdown(db: Session, merchant_id: str | None, frm: str | None, to: str | None) -> dict:
    start, stop = P.parse_range(frm, to)
    F = PaymentFact
    rows = db.execute(select(F.status, func.count(), func.coalesce(func.sum(F.amount), 0))
                      .where(*_conds(merchant_id, start, stop)).group_by(F.status).order_by(func.count().desc(), F.status)).all()
    return {"data": [{"status": s, "count": int(n), "volume": int(v)} for s, n, v in rows]}


def fraud_stats(db: Session, merchant_id: str | None, frm: str | None, to: str | None) -> dict:
    start, stop = P.parse_range(frm, to)
    F = PaymentFact
    conds = _conds(merchant_id, start, stop)
    levels = db.execute(select(F.risk_level, func.count()).where(F.risk_level.is_not(None), *conds)
                        .group_by(F.risk_level).order_by(F.risk_level)).all()
    decisions = db.execute(select(F.fraud_decision, func.count()).where(F.fraud_decision.is_not(None), *conds)
                           .group_by(F.fraud_decision).order_by(F.fraud_decision)).all()
    flagged_volume = db.scalar(select(func.coalesce(func.sum(F.amount), 0)).where(F.flagged.is_(True), *conds))
    return {"by_risk_level": [{"risk_level": k, "count": int(n)} for k, n in levels],
            "by_decision": [{"decision": k, "count": int(n)} for k, n in decisions],
            "flagged_volume": int(flagged_volume or 0)}


def serialize_fact(f: PaymentFact) -> dict:
    return {"payment_id": f.payment_id, "merchant_id": f.merchant_id, "order_id": f.order_id,
            "customer_id": f.customer_id, "amount": f.amount, "currency": f.currency, "status": f.status,
            "payment_method": f.payment_method, "fraud_decision": f.fraud_decision, "risk_level": f.risk_level,
            "risk_score": f.risk_score, "flagged": f.flagged, "failure_code": f.failure_code,
            "created_at": iso_utc(f.created_at), "updated_at": iso_utc(f.updated_at)}


def recent(db: Session, merchant_id: str | None, limit: int) -> dict:
    rows = db.scalars(select(PaymentFact).where(*_conds(merchant_id))
                      .order_by(PaymentFact.updated_at.desc(), PaymentFact.payment_id).limit(limit)).all()
    return {"data": [serialize_fact(r) for r in rows]}


def merchants_leaderboard(db: Session, frm: str | None, to: str | None) -> dict:
    start, stop = P.parse_range(frm, to)
    F = PaymentFact
    volume = func.coalesce(func.sum(F.amount).filter(F.status == SUCCEEDED), 0)
    rows = db.execute(select(F.merchant_id, volume, func.count(), _count_where(F.status == SUCCEEDED),
                             _count_where(F.status == FAILED), _count_where(F.flagged.is_(True)))
                      .where(*_conds(None, start, stop)).group_by(F.merchant_id)
                      .order_by(volume.desc(), F.merchant_id)).all()
    return {"data": [{"merchant_id": m, "total_volume": int(v), "payments": int(n),
                      "success_rate": success_rate(int(ok), int(fail)), "flagged": int(fl)}
                     for m, v, n, ok, fail, fl in rows]}


CSV_COLUMNS = ["payment_id", "order_id", "customer_id", "amount_inr", "status", "payment_method",
               "risk_level", "fraud_decision", "created_at"]


def _cell(value) -> str:
    s = "" if value is None else str(value)
    # CSV/formula injection guard for spreadsheet users
    return "'" + s if s[:1] in ("=", "+", "-", "@", "\t", "\r") else s


def paise_to_inr_str(paise: int) -> str:
    return f"{paise // 100}.{paise % 100:02d}"


def export_csv_rows(merchant_id: str | None, frm: str | None, to: str | None) -> Iterator[str]:
    start, stop = P.parse_range(frm, to)  # validate before streaming starts
    stmt = (select(PaymentFact).where(*_conds(merchant_id, start, stop))
            .order_by(PaymentFact.created_at.desc(), PaymentFact.payment_id))

    def gen() -> Iterator[str]:
        buf = io.StringIO()
        w = csv.writer(buf, lineterminator="\r\n")
        w.writerow(CSV_COLUMNS)
        yield buf.getvalue()
        session = sessionmaker(bind=get_engine())()
        try:
            for f in session.scalars(stmt.execution_options(yield_per=500)):
                buf.seek(0)
                buf.truncate()
                w.writerow([_cell(f.payment_id), _cell(f.order_id), _cell(f.customer_id),
                            paise_to_inr_str(f.amount), f.status, _cell(f.payment_method), _cell(f.risk_level),
                            _cell(f.fraud_decision), iso_utc(f.created_at)])
                yield buf.getvalue()
        finally:
            session.close()

    return gen()



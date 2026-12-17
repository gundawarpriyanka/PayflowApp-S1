"""Merchant (/api/v1/analytics, scoped by X-PF-Merchant-Id) and admin (/api/v1/admin/analytics,
X-PF-Role: ADMIN, optional merchant_id filter) variants with identical response shapes."""
from typing import Literal

from fastapi import APIRouter, Depends, Query, Request
from fastapi.responses import StreamingResponse
from sqlalchemy.orm import Session

from app.core.errors import request_id_of
from app.core.security import require_admin, require_merchant
from app.db.session import get_db
from app.services import analytics as A
from app.services.ledger_client import fetch_balances

merchant_router = APIRouter(prefix="/api/v1/analytics", tags=["merchant analytics"])
admin_router = APIRouter(prefix="/api/v1/admin/analytics", tags=["admin analytics"],
                         dependencies=[Depends(require_admin)])

Granularity = Literal["day", "week", "month"]


def admin_scope(merchant_id: str | None = Query(default=None, max_length=32)) -> str | None:
    return merchant_id or None


def _summary(db, scope, frm, to, request):
    out = A.summary(db, scope, frm, to)
    if scope:
        out["available_balance"], out["held_balance"] = fetch_balances(scope, request_id_of(request))
    return out


def _csv(scope, frm, to):
    return StreamingResponse(A.export_csv_rows(scope, frm, to), media_type="text/csv; charset=utf-8",
                             headers={"Content-Disposition": "attachment; filename=payments.csv"})


def register(router: APIRouter, scope_dep) -> None:
    @router.get("/summary")
    def summary(request: Request, frm: str | None = Query(None, alias="from"), to: str | None = None,
                scope=Depends(scope_dep), db: Session = Depends(get_db)):
        return _summary(db, scope, frm, to, request)

    @router.get("/revenue")
    def revenue(granularity: Granularity = "day", frm: str | None = Query(None, alias="from"),
                to: str | None = None, scope=Depends(scope_dep), db: Session = Depends(get_db)):
        return A.revenue(db, scope, granularity, frm, to)

    @router.get("/status-breakdown")
    def status_breakdown(frm: str | None = Query(None, alias="from"), to: str | None = None,
                         scope=Depends(scope_dep), db: Session = Depends(get_db)):
        return A.status_breakdown(db, scope, frm, to)

    @router.get("/fraud-stats")
    def fraud_stats(frm: str | None = Query(None, alias="from"), to: str | None = None,
                    scope=Depends(scope_dep), db: Session = Depends(get_db)):
        return A.fraud_stats(db, scope, frm, to)

    @router.get("/recent")
    def recent(limit: int = Query(10, ge=1, le=100), scope=Depends(scope_dep), db: Session = Depends(get_db)):
        return A.recent(db, scope, limit)

    @router.get("/export.csv")
    def export_csv(frm: str | None = Query(None, alias="from"), to: str | None = None, scope=Depends(scope_dep)):
        return _csv(scope, frm, to)


register(merchant_router, require_merchant)
register(admin_router, admin_scope)


@admin_router.get("/merchants")
def merchants(frm: str | None = Query(None, alias="from"), to: str | None = None, db: Session = Depends(get_db)):
    return A.merchants_leaderboard(db, frm, to)

import csv
import io
import uuid

import httpx
import pytest
import respx
from sqlalchemy import text

from tests.conftest import ADMIN, MER_A, MER_B


def event(payment_id, status, at, *, merchant="MER-AAAAAAAA", amount=13999900, created=None, decision="ALLOW",
          risk_level="LOW", event_id=None, order_id=None, method="UPI", etype=None):
    return {
        "event_id": event_id or str(uuid.uuid4()),
        "type": etype or f"payment.{status.lower()}",
        "created_at": at,
        "data": {"payment": {
            "payment_id": payment_id, "object": "payment", "merchant_id": merchant,
            "order_id": order_id or f"ORD-{payment_id}", "customer_id": "GH-CUST-000001", "amount": amount,
            "currency": "INR", "description": "x", "status": status, "payment_method": method,
            "failure_code": "CARD_DECLINED" if status == "FAILED" else None,
            "fraud": {"decision": decision, "risk_score": 10, "risk_level": risk_level, "fraud_status": "NONE"},
            "created_at": created or at, "updated_at": at,
        }},
    }


def post(client, ev):
    r = client.post("/internal/v1/events", json=ev)
    assert r.status_code == 200, r.text
    return r.json()


def fact(db_engine, payment_id):
    with db_engine.connect() as c:
        return c.execute(text("SELECT * FROM analytics.payment_facts WHERE payment_id=:p"), {"p": payment_id}).one()


# ---------- security ----------
def test_token_required(client):
    client.headers.pop("X-Internal-Token")
    r = client.post("/internal/v1/events", json=event("PAY-1", "SUCCEEDED", "2026-12-14T10:00:00Z"))
    assert r.status_code == 401 and r.headers["content-type"].startswith("application/problem+json")
    assert client.get("/api/v1/analytics/summary", headers=MER_A).status_code == 401
    assert client.get("/health").status_code == 200 and client.get("/metrics").status_code == 200


def test_merchant_header_required(client):
    r = client.get("/api/v1/analytics/summary")
    assert r.status_code == 401 and r.json()["code"] == "unauthorized"


@pytest.mark.parametrize("path", ["summary", "revenue", "status-breakdown", "fraud-stats", "recent",
                                  "export.csv", "merchants"])
def test_admin_role_enforced(client, path):
    url = f"/api/v1/admin/analytics/{path}"
    assert client.get(url).status_code == 403
    r = client.get(url, headers=MER_A)
    assert r.status_code == 403 and r.json()["code"] == "forbidden"
    assert client.get(url, headers=ADMIN).status_code == 200


def test_bad_event_is_400(client):
    r = client.post("/internal/v1/events", json={"event_id": "e1", "type": "payment.created"})
    assert r.status_code == 400 and r.json()["code"] == "validation_error"


# ---------- ingestion ----------
def test_event_idempotency(client, db_engine):
    ev = event("PAY-IDEM", "SUCCEEDED", "2026-12-14T10:00:00Z", event_id="evt-1")
    assert post(client, ev)["status"] == "processed"
    assert post(client, ev)["status"] == "duplicate"
    with db_engine.connect() as c:
        assert c.execute(text("SELECT count(*) FROM analytics.processed_events")).scalar() == 1
        assert c.execute(text("SELECT count(*) FROM analytics.payment_facts")).scalar() == 1
    s = client.get("/api/v1/analytics/summary", headers=MER_A).json()
    assert s["successful_payments"] == 1 and s["total_volume"] == 13999900


def test_out_of_order_events_do_not_regress(client, db_engine):
    t0, t1, t2 = "2026-12-14T10:00:00Z", "2026-12-14T10:01:00Z", "2026-12-14T10:02:00Z"
    assert post(client, event("PAY-OOO", "SUCCEEDED", t2, created=t0, decision="REVIEW",
                              risk_level="MEDIUM"))["status"] == "processed"
    assert post(client, event("PAY-OOO", "REQUIRES_PAYMENT_METHOD", t0, created=t0, decision=None,
                              risk_level=None, etype="payment.created"))["status"] == "stale"
    assert post(client, event("PAY-OOO", "PENDING", t1, created=t0))["status"] == "stale"
    f = fact(db_engine, "PAY-OOO")
    assert f.status == "SUCCEEDED" and f.fraud_decision == "REVIEW" and f.flagged is True
    # a newer event still applies
    assert post(client, event("PAY-OOO", "SUCCEEDED", "2026-12-14T10:05:00Z", created=t0,
                              decision="REVIEW", risk_level="HIGH"))["status"] == "processed"
    assert fact(db_engine, "PAY-OOO").risk_level == "HIGH"


def test_in_order_lifecycle_updates_fact(client, db_engine):
    t0 = "2026-12-14T10:00:00Z"
    post(client, event("PAY-LC", "REQUIRES_PAYMENT_METHOD", t0, decision=None, risk_level=None, etype="payment.created"))
    assert fact(db_engine, "PAY-LC").status == "REQUIRES_PAYMENT_METHOD"
    post(client, event("PAY-LC", "FAILED", "2026-12-14T10:03:00Z", created=t0, decision="BLOCK", risk_level="HIGH"))
    f = fact(db_engine, "PAY-LC")
    assert f.status == "FAILED" and f.flagged and f.failure_code == "CARD_DECLINED"


# ---------- KPIs ----------
def seed(client):
    post(client, event("PAY-A1", "SUCCEEDED", "2026-12-14T05:00:00Z", amount=10000000))
    post(client, event("PAY-A2", "SUCCEEDED", "2026-12-14T06:00:00Z", amount=5000000, decision="REVIEW",
                       risk_level="MEDIUM"))
    post(client, event("PAY-A3", "FAILED", "2026-12-14T07:00:00Z", amount=60000000, decision="BLOCK",
                       risk_level="HIGH"))
    post(client, event("PAY-A4", "PENDING", "2026-12-14T08:00:00Z", amount=100000))
    post(client, event("PAY-A5", "CANCELLED", "2026-12-14T09:00:00Z", amount=200000))
    post(client, event("PAY-B1", "SUCCEEDED", "2026-12-14T05:00:00Z", amount=99900000, merchant="MER-BBBBBBBB"))


@respx.mock
def test_summary_with_balances(client):
    seed(client)
    respx.get("http://ledger.test/internal/v1/balances/MER-AAAAAAAA").mock(return_value=httpx.Response(
        200, json={"merchant_id": "MER-AAAAAAAA", "currency": "INR", "available": 10000000, "held": 5000000,
                   "paid_out": 0, "total_received": 15000000}))
    s = client.get("/api/v1/analytics/summary", headers=MER_A).json()
    assert s == {"total_volume": 15000000, "successful_payments": 2, "failed_payments": 1, "pending_payments": 1,
                 "cancelled_payments": 1, "total_payments": 5, "success_rate": 66.7,
                 "average_transaction_value": 7500000, "flagged_transactions": 2, "blocked_transactions": 1,
                 "available_balance": 10000000, "held_balance": 5000000, "currency": "INR"}


@respx.mock
def test_summary_tolerates_ledger_down(client):
    seed(client)
    respx.get("http://ledger.test/internal/v1/balances/MER-AAAAAAAA").mock(side_effect=httpx.ConnectError("down"))
    s = client.get("/api/v1/analytics/summary", headers=MER_A).json()
    assert s["available_balance"] is None and s["held_balance"] is None and s["total_volume"] == 15000000


def test_merchant_isolation(client):
    seed(client)
    b = client.get("/api/v1/analytics/summary", headers=MER_B).json()
    assert b["total_payments"] == 1 and b["total_volume"] == 99900000
    # a merchant cannot widen the scope with merchant_id
    b2 = client.get("/api/v1/analytics/summary?merchant_id=MER-AAAAAAAA", headers=MER_B).json()
    assert b2["total_payments"] == 1
    recent = client.get("/api/v1/analytics/recent", headers=MER_B).json()["data"]
    assert [r["payment_id"] for r in recent] == ["PAY-B1"]
    rows = list(csv.reader(io.StringIO(client.get("/api/v1/analytics/export.csv", headers=MER_B).text)))
    assert [r[0] for r in rows[1:]] == ["PAY-B1"]
    assert client.get("/api/v1/analytics/status-breakdown", headers=MER_B).json() == {
        "data": [{"status": "SUCCEEDED", "count": 1, "volume": 99900000}]}


def test_admin_platform_wide_and_filter(client):
    seed(client)
    s = client.get("/api/v1/admin/analytics/summary", headers=ADMIN).json()
    assert s["total_payments"] == 6 and s["total_volume"] == 114900000 and s["available_balance"] is None
    f = client.get("/api/v1/admin/analytics/summary?merchant_id=MER-BBBBBBBB", headers=ADMIN)
    assert f.json()["total_payments"] == 1
    lb = client.get("/api/v1/admin/analytics/merchants", headers=ADMIN).json()["data"]
    assert lb == [
        {"merchant_id": "MER-BBBBBBBB", "total_volume": 99900000, "payments": 1, "success_rate": 100.0, "flagged": 0},
        {"merchant_id": "MER-AAAAAAAA", "total_volume": 15000000, "payments": 5, "success_rate": 66.7, "flagged": 2},
    ]


def test_status_breakdown_fraud_stats_recent(client):
    seed(client)
    sb = {d["status"]: d for d in client.get("/api/v1/analytics/status-breakdown", headers=MER_A).json()["data"]}
    assert sb["SUCCEEDED"] == {"status": "SUCCEEDED", "count": 2, "volume": 15000000}
    fs = client.get("/api/v1/analytics/fraud-stats", headers=MER_A).json()
    assert {d["decision"]: d["count"] for d in fs["by_decision"]} == {"ALLOW": 3, "BLOCK": 1, "REVIEW": 1}
    assert {d["risk_level"]: d["count"] for d in fs["by_risk_level"]} == {"LOW": 3, "MEDIUM": 1, "HIGH": 1}
    assert fs["flagged_volume"] == 65000000
    rec = client.get("/api/v1/analytics/recent?limit=2", headers=MER_A).json()["data"]
    assert [r["payment_id"] for r in rec] == ["PAY-A5", "PAY-A4"]
    assert rec[0]["created_at"] == "2026-12-14T09:00:00Z" and rec[0]["amount"] == 200000


def test_summary_date_filter(client):
    seed(client)
    post(client, event("PAY-OLD", "SUCCEEDED", "2026-11-01T05:00:00Z", amount=100))
    s = client.get("/api/v1/analytics/summary?from=2026-12-01&to=2026-12-14", headers=MER_A).json()
    assert s["successful_payments"] == 2
    assert client.get("/api/v1/analytics/summary?from=nope", headers=MER_A).status_code == 400


# ---------- revenue bucketing ----------
def test_revenue_day_buckets_in_ist_with_zero_fill(client):
    # 2026-12-13T20:00Z = 2026-12-14 01:30 IST -> counts on the 14th, not the 13th
    post(client, event("PAY-R1", "SUCCEEDED", "2026-12-13T20:00:00Z", amount=1000))
    post(client, event("PAY-R2", "SUCCEEDED", "2026-12-14T10:00:00Z", amount=2000))
    post(client, event("PAY-R3", "SUCCEEDED", "2026-12-11T12:00:00Z", amount=500))
    post(client, event("PAY-R4", "FAILED", "2026-12-12T12:00:00Z", amount=99999))  # not revenue
    r = client.get("/api/v1/analytics/revenue?granularity=day&from=2026-12-10&to=2026-12-15", headers=MER_A).json()
    assert r["granularity"] == "day"
    assert r["data"] == [
        {"period": "2026-12-10", "volume": 0, "count": 0},
        {"period": "2026-12-11", "volume": 500, "count": 1},
        {"period": "2026-12-12", "volume": 0, "count": 0},
        {"period": "2026-12-13", "volume": 0, "count": 0},
        {"period": "2026-12-14", "volume": 3000, "count": 2},
        {"period": "2026-12-15", "volume": 0, "count": 0},
    ]


def test_revenue_week_and_month(client):
    post(client, event("PAY-W1", "SUCCEEDED", "2026-12-14T10:00:00Z", amount=1000))   # Mon 14 Dec
    post(client, event("PAY-W2", "SUCCEEDED", "2026-12-13T10:00:00Z", amount=2000))   # Sun 13 Dec -> week of 7 Dec
    post(client, event("PAY-W3", "SUCCEEDED", "2026-10-31T19:00:00Z", amount=4000))   # 1 Nov 00:30 IST
    w = client.get("/api/v1/analytics/revenue?granularity=week&from=2026-11-30&to=2026-12-20", headers=MER_A).json()
    assert w["data"] == [{"period": "2026-11-30", "volume": 0, "count": 0},
                         {"period": "2026-12-07", "volume": 2000, "count": 1},
                         {"period": "2026-12-14", "volume": 1000, "count": 1}]
    m = client.get("/api/v1/analytics/revenue?granularity=month&from=2026-10-01&to=2026-12-31", headers=MER_A).json()
    assert m["data"] == [{"period": "2026-10", "volume": 0, "count": 0},
                         {"period": "2026-11", "volume": 4000, "count": 1},
                         {"period": "2026-12", "volume": 3000, "count": 2}]


@pytest.mark.parametrize("g,n", [("day", 30), ("week", 12), ("month", 12)])
def test_revenue_default_ranges(client, g, n):
    data = client.get(f"/api/v1/analytics/revenue?granularity={g}", headers=MER_A).json()["data"]
    assert len(data) == n and all(d["volume"] == 0 for d in data)


def test_revenue_bad_granularity(client):
    assert client.get("/api/v1/analytics/revenue?granularity=year", headers=MER_A).status_code == 400


# ---------- CSV ----------
def test_csv_export(client):
    post(client, event("PAY-C1", "SUCCEEDED", "2026-12-14T10:00:00Z", amount=13999900, order_id="GH-ORD-10001"))
    post(client, event("PAY-C2", "FAILED", "2026-12-14T11:00:00Z", amount=105, order_id="=HYPERLINK(1)",
                       decision="BLOCK", risk_level="HIGH", method="CARD"))
    r = client.get("/api/v1/analytics/export.csv", headers=MER_A)
    assert r.status_code == 200
    assert r.headers["content-type"].startswith("text/csv")
    assert r.headers["content-disposition"] == "attachment; filename=payments.csv"
    rows = list(csv.reader(io.StringIO(r.text)))
    assert rows[0] == ["payment_id", "order_id", "customer_id", "amount_inr", "status", "payment_method",
                       "risk_level", "fraud_decision", "created_at"]
    assert rows[1] == ["PAY-C2", "'=HYPERLINK(1)", "GH-CUST-000001", "1.05", "FAILED", "CARD", "HIGH", "BLOCK",
                       "2026-12-14T11:00:00Z"]
    assert rows[2] == ["PAY-C1", "GH-ORD-10001", "GH-CUST-000001", "139999.00", "SUCCEEDED", "UPI", "LOW", "ALLOW",
                       "2026-12-14T10:00:00Z"]
    ranged = client.get("/api/v1/analytics/export.csv?from=2026-12-15", headers=MER_A).text
    assert len(list(csv.reader(io.StringIO(ranged)))) == 1

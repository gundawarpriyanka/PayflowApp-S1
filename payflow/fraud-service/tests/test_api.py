"""API tests against the payflow_test database (schema fraud)."""
from datetime import datetime, timezone

import httpx
import pytest
import respx
from sqlalchemy import text

from app.providers.base import AIResult, FraudAIProvider
from tests.conftest import ADMIN

NOON_IST = datetime(2026, 12, 14, 6, 30, tzinfo=timezone.utc)


@pytest.fixture(autouse=True)
def fixed_clock(monkeypatch):
    monkeypatch.setattr("app.services.fraud_engine.utc_now", lambda: NOON_IST)


def body(payment_id="PAY-AAAAAAAAAAAA", amount=500_000, customer_ref="GH-CUST-000001", **features):
    f = {"customer_attempts_last_hour": 0, "customer_failed_last_24h": 0, "customer_successful_count": 3,
         "customer_avg_amount": 400_000, "minutes_since_payment_created": 1.2} | features
    return {"payment_id": payment_id, "merchant_id": "MER-ABCDEFGH", "customer_ref": customer_ref,
            "amount": amount, "currency": "INR", "payment_method": "UPI", "features": f}


class FailingProvider(FraudAIProvider):
    name = "azure_openai"

    def __init__(self, status):
        self.status = status

    def assess(self, features):
        return AIResult(score=None, explanation="x", model="dep", status=self.status, latency_ms=8000)


# ---------- security / ops ----------
def test_health_and_metrics_are_open(client):
    c = client
    assert c.get("/health", headers={"X-Internal-Token": ""}).json()["status"] == "UP"
    m = c.get("/metrics")
    assert m.status_code == 200 and "http_requests_total" in m.text


@pytest.mark.parametrize("token", [None, "wrong", "test-internal-token-0123456789abcdeX"])
def test_internal_token_required(client, token):
    headers = {"X-Internal-Token": token} if token else {}
    client.headers.pop("X-Internal-Token")
    r = client.post("/internal/v1/assessments", json=body(), headers=headers)
    assert r.status_code == 401
    assert r.headers["content-type"].startswith("application/problem+json")
    assert r.json()["code"] == "unauthorized" and r.json()["request_id"]
    r2 = client.get("/api/v1/admin/fraud/stats", headers=headers | ADMIN)
    assert r2.status_code == 401


def test_request_id_is_echoed(client):
    r = client.get("/health", headers={"X-Request-Id": "req-123"})
    assert r.headers["X-Request-Id"] == "req-123"
    assert client.get("/health").headers["X-Request-Id"]


def test_validation_error_problem_json(client):
    r = client.post("/internal/v1/assessments", json=body(amount=0))
    assert r.status_code == 400 and r.json()["code"] == "validation_error"
    assert r.json()["type"] == "about:blank" and r.json()["title"] == "Bad Request"


def test_admin_requires_admin_role(client):
    for path in ("/api/v1/admin/fraud/assessments", "/api/v1/admin/fraud/stats"):
        assert client.get(path).status_code == 403
        assert client.get(path, headers={"X-PF-Role": "MERCHANT"}).json()["code"] == "forbidden"
        assert client.get(path, headers=ADMIN).status_code == 200


# ---------- assessments ----------
def test_low_amount_allow(client):
    r = client.post("/internal/v1/assessments", json=body())
    assert r.status_code == 200
    j = r.json()
    assert j["decision"] == "ALLOW" and j["risk_level"] == "LOW" and j["risk_score"] == 10
    assert j["assessment_id"].startswith("FRA-") and len(j["assessment_id"]) == 16
    assert j["provider"] == "mock" and j["ai_status"] == "OK" and j["model"] == "mock-fraud-v1"
    assert set(j) == {"assessment_id", "risk_score", "risk_level", "decision", "reason_codes",
                      "explanation", "provider", "model", "ai_status"}


def test_350k_new_customer_review(client):
    j = client.post("/internal/v1/assessments", json=body(amount=35_000_000, customer_successful_count=0,
                                                          customer_avg_amount=None)).json()
    assert j["decision"] == "REVIEW" and j["risk_level"] == "MEDIUM"
    assert j["reason_codes"] == ["HIGH_AMOUNT", "NEW_CUSTOMER_HIGH_VALUE"]
    assert j["risk_score"] == 60  # rules 55, mock AI = 55 + 5


def test_600k_hard_block(client):
    j = client.post("/internal/v1/assessments", json=body(amount=60_000_000)).json()
    assert j["decision"] == "BLOCK" and j["risk_level"] == "HIGH"
    assert j["reason_codes"][0] == "AMOUNT_LIMIT_EXCEEDED"


def test_mock_fraud_marker_reviews_but_never_blocks(client):
    j = client.post("/internal/v1/assessments", json=body(customer_ref="fraud-test-1")).json()
    assert j["risk_score"] == 85 and j["risk_level"] == "HIGH" and j["decision"] == "REVIEW"


def test_idempotent_per_payment_id(client, db_engine):
    first = client.post("/internal/v1/assessments", json=body(payment_id="PAY-IDEMPOTENT01")).json()
    again = client.post("/internal/v1/assessments", json=body(payment_id="PAY-IDEMPOTENT01", amount=60_000_000)).json()
    assert again == first
    with db_engine.connect() as c:
        assert c.execute(text("SELECT count(*) FROM fraud.assessments")).scalar() == 1


@pytest.mark.parametrize("status", ["TIMEOUT", "ERROR"])
def test_ai_failure_high_amount_is_review_with_ai_unavailable(app, client, status):
    app.state.provider = FailingProvider(status)
    # ₹2,50,000 known customer: rules give HIGH_AMOUNT (40) -> REVIEW anyway; AI_UNAVAILABLE added.
    j = client.post("/internal/v1/assessments", json=body(amount=25_000_000, customer_avg_amount=20_000_000)).json()
    assert j["decision"] == "REVIEW" and "AI_UNAVAILABLE" in j["reason_codes"]
    assert j["ai_status"] == status and j["provider"] == "azure_openai"
    small = client.post("/internal/v1/assessments", json=body(payment_id="PAY-SMALL0000001")).json()
    assert small["decision"] == "ALLOW" and "AI_UNAVAILABLE" in small["reason_codes"]


def test_assessment_persisted_with_ai_metadata(client, db_engine):
    client.post("/internal/v1/assessments", json=body(payment_id="PAY-PERSIST00001"))
    with db_engine.connect() as c:
        row = c.execute(text("SELECT provider, model, prompt_version, ai_status, ai_latency_ms, customer_ref_hash, "
                             "features, review_status FROM fraud.assessments")).one()
    assert row.provider == "mock" and row.model == "mock-fraud-v1" and row.prompt_version == "fraud-v1"
    assert row.ai_status == "OK" and row.ai_latency_ms == 0 and row.review_status == "NONE"
    assert len(row.customer_ref_hash) == 64 and "GH-CUST" not in row.customer_ref_hash
    assert row.features["customer_successful_count"] == 3


# ---------- admin ----------
def seed(client):
    client.post("/internal/v1/assessments", json=body(payment_id="PAY-ALLOW0000001"))
    r = client.post("/internal/v1/assessments", json=body(payment_id="PAY-REVIEW000001", amount=35_000_000,
                                                          customer_successful_count=0, customer_avg_amount=None))
    client.post("/internal/v1/assessments", json=body(payment_id="PAY-BLOCK0000001", amount=60_000_000))
    return r.json()["assessment_id"]


def test_admin_list_filters_and_detail(client):
    review_id = seed(client)
    all_ = client.get("/api/v1/admin/fraud/assessments", headers=ADMIN).json()
    assert all_["total"] == 3 and all_["page"] == 0 and all_["size"] == 20
    assert "features" not in all_["data"][0] and "customer_ref_hash" not in all_["data"][0]
    rev = client.get("/api/v1/admin/fraud/assessments?decision=REVIEW&review_status=PENDING", headers=ADMIN).json()
    assert rev["total"] == 1 and rev["data"][0]["assessment_id"] == review_id
    assert client.get("/api/v1/admin/fraud/assessments?merchant_id=MER-OTHER", headers=ADMIN).json()["total"] == 0
    page = client.get("/api/v1/admin/fraud/assessments?size=2&page=1", headers=ADMIN).json()
    assert len(page["data"]) == 1
    detail = client.get(f"/api/v1/admin/fraud/assessments/{review_id}", headers=ADMIN).json()
    assert detail["features"]["customer_successful_count"] == 0 and detail["review_status"] == "PENDING"
    assert client.get("/api/v1/admin/fraud/assessments/FRA-NOPE", headers=ADMIN).status_code == 404


def test_admin_stats(client):
    seed(client)
    s = client.get("/api/v1/admin/fraud/stats", headers=ADMIN).json()
    assert s["total"] == 3
    assert s["by_decision"] == {"ALLOW": 1, "REVIEW": 1, "BLOCK": 1}
    assert s["by_risk_level"] == {"LOW": 1, "MEDIUM": 1, "HIGH": 1, "UNKNOWN": 0}
    assert s["by_provider"] == {"mock": 3} and s["ai_failures"] == 0 and s["pending_reviews"] == 1
    assert s["avg_ai_latency_ms"] == 0.0 and s["provider_configured"] == "mock"
    codes = {c["code"]: c["count"] for c in s["top_reason_codes"]}
    assert codes["HIGH_AMOUNT"] == 2 and codes["AMOUNT_LIMIT_EXCEEDED"] == 1


# ---------- review flow (ledger + payment mocked with respx) ----------
@respx.mock
def test_review_approve_releases_hold_and_updates_payment(client):
    review_id = seed(client)
    ledger = respx.post("http://ledger.test/internal/v1/ledger/holds/PAY-REVIEW000001/release").mock(
        return_value=httpx.Response(200, json={"entry_id": "LE-1"}))
    payment = respx.post("http://payment.test/internal/v1/payments/PAY-REVIEW000001/fraud-status").mock(
        return_value=httpx.Response(200, json={"payment_id": "PAY-REVIEW000001"}))
    r = client.post(f"/api/v1/admin/fraud/assessments/{review_id}/review",
                    json={"action": "APPROVE", "note": "customer verified"}, headers=ADMIN | {"X-Request-Id": "rq-9"})
    assert r.status_code == 200, r.text
    j = r.json()
    assert j["review_status"] == "APPROVED" and j["reviewed_by"] == "admin-user-1"
    assert j["review_note"] == "customer verified" and j["reviewed_at"].endswith("Z")
    assert ledger.called and payment.called
    sent = payment.calls.last.request
    assert sent.headers["X-Internal-Token"] == "test-internal-token-0123456789abcdef"
    assert sent.headers["X-Request-Id"] == "rq-9"
    assert sent.content == b'{"fraud_status":"APPROVED"}' or b'"APPROVED"' in sent.content
    # second review -> 409
    again = client.post(f"/api/v1/admin/fraud/assessments/{review_id}/review", json={"action": "REJECT"}, headers=ADMIN)
    assert again.status_code == 409 and again.json()["code"] == "invalid_state_transition"


@respx.mock
def test_review_reject_reverses_hold(client):
    review_id = seed(client)
    ledger = respx.post("http://ledger.test/internal/v1/ledger/holds/PAY-REVIEW000001/reverse").mock(
        return_value=httpx.Response(200, json={}))
    payment = respx.post("http://payment.test/internal/v1/payments/PAY-REVIEW000001/fraud-status").mock(
        return_value=httpx.Response(200, json={}))
    r = client.post(f"/api/v1/admin/fraud/assessments/{review_id}/review", json={"action": "REJECT"}, headers=ADMIN)
    assert r.status_code == 200 and r.json()["review_status"] == "REJECTED"
    assert ledger.called and b"REJECTED" in payment.calls.last.request.content


@respx.mock
def test_review_downstream_failure_keeps_pending(client):
    review_id = seed(client)
    respx.post("http://ledger.test/internal/v1/ledger/holds/PAY-REVIEW000001/release").mock(
        side_effect=httpx.ConnectError("down"))
    r = client.post(f"/api/v1/admin/fraud/assessments/{review_id}/review", json={"action": "APPROVE"}, headers=ADMIN)
    assert r.status_code == 503 and r.json()["code"] == "service_unavailable"
    d = client.get(f"/api/v1/admin/fraud/assessments/{review_id}", headers=ADMIN).json()
    assert d["review_status"] == "PENDING"


def test_review_rejected_for_non_review_and_requires_admin(client):
    seed(client)
    allow = client.get("/api/v1/admin/fraud/assessments?decision=ALLOW", headers=ADMIN).json()["data"][0]
    r = client.post(f"/api/v1/admin/fraud/assessments/{allow['assessment_id']}/review", json={"action": "APPROVE"},
                    headers=ADMIN)
    assert r.status_code == 409
    r = client.post(f"/api/v1/admin/fraud/assessments/{allow['assessment_id']}/review", json={"action": "APPROVE"})
    assert r.status_code == 403
    r = client.post(f"/api/v1/admin/fraud/assessments/{allow['assessment_id']}/review", json={"action": "MAYBE"},
                    headers=ADMIN)
    assert r.status_code == 400

"""Calls to ledger-service and payment-service internal APIs (review flow)."""
import logging

import httpx

from app.config.settings import Settings
from app.core.errors import ApiError

log = logging.getLogger(__name__)
TOLERATED = (404, 409)  # nothing held / already in final state: not a reason to block the review


def _post(client: httpx.Client, url: str, json: dict, headers: dict, what: str) -> int:
    try:
        resp = client.post(url, json=json, headers=headers)
    except httpx.HTTPError as exc:
        log.warning("%s call failed: %s", what, type(exc).__name__)
        raise ApiError(503, "service_unavailable", f"{what} is unavailable") from exc
    if resp.is_success:
        return resp.status_code
    if resp.status_code in TOLERATED:
        log.warning("%s returned %s (tolerated)", what, resp.status_code)
        return resp.status_code
    log.warning("%s returned %s", what, resp.status_code)
    raise ApiError(503, "service_unavailable", f"{what} returned HTTP {resp.status_code}")


def apply_review(settings: Settings, payment_id: str, action: str, request_id: str | None) -> dict:
    headers = {"X-Internal-Token": settings.payflow_internal_token}
    if request_id:
        headers["X-Request-Id"] = request_id
    op = "release" if action == "APPROVE" else "reverse"
    fraud_status = "APPROVED" if action == "APPROVE" else "REJECTED"
    with httpx.Client(timeout=settings.downstream_timeout_seconds) as client:
        ledger_status = _post(client, f"{settings.ledger_service_url.rstrip('/')}/internal/v1/ledger/holds/{payment_id}/{op}",
                              {}, headers, "ledger-service")
        payment_status = _post(client, f"{settings.payment_service_url.rstrip('/')}/internal/v1/payments/{payment_id}/fraud-status",
                               {"fraud_status": fraud_status}, headers, "payment-service")
    return {"ledger_status": ledger_status, "payment_status": payment_status}

import logging

import httpx

from app.config.settings import get_settings

log = logging.getLogger(__name__)


def fetch_balances(merchant_id: str, request_id: str | None = None) -> tuple[int | None, int | None]:
    """(available, held) from ledger-service; (None, None) if the ledger is unreachable."""
    s = get_settings()
    headers = {"X-Internal-Token": s.payflow_internal_token}
    if request_id:
        headers["X-Request-Id"] = request_id
    try:
        r = httpx.get(f"{s.ledger_service_url.rstrip('/')}/internal/v1/balances/{merchant_id}",
                      headers=headers, timeout=s.ledger_timeout_seconds)
        if r.status_code != 200:
            log.warning("ledger balances returned %s", r.status_code)
            return None, None
        body = r.json()
        return body.get("available"), body.get("held")
    except (httpx.HTTPError, ValueError) as exc:
        log.warning("ledger balances unavailable: %s", type(exc).__name__)
        return None, None

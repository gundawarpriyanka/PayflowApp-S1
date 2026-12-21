"""Request-id, internal-token check, access log (one line per request), metrics."""
import hmac
import logging
import time
import uuid

from fastapi import FastAPI, Request

from app.core.errors import problem
from app.core.metrics import HTTP_LATENCY, HTTP_REQUESTS

log = logging.getLogger("payflow.access")
PROTECTED_PREFIXES = ("/api/", "/internal/")


def _valid_request_id(value: str | None) -> bool:
    return bool(value) and len(value) <= 128 and all(c.isalnum() or c in "-_.:" for c in value)


def token_ok(presented: str | None, expected: str) -> bool:
    if not expected or presented is None:
        return False
    return hmac.compare_digest(presented.encode("utf-8"), expected.encode("utf-8"))


def install_middleware(app: FastAPI, internal_token_getter) -> None:
    @app.middleware("http")
    async def request_context(request: Request, call_next):
        incoming = request.headers.get("x-request-id")
        request_id = incoming if _valid_request_id(incoming) else str(uuid.uuid4())
        request.state.request_id = request_id
        start = time.perf_counter()
        path = request.url.path
        if path.startswith(PROTECTED_PREFIXES) and not token_ok(request.headers.get("x-internal-token"), internal_token_getter()):
            response = problem(401, "unauthorized", "missing or invalid internal token", request_id)
        else:
            try:
                response = await call_next(request)
            except Exception:  # noqa: BLE001 - last-resort handler, never leak internals
                log.exception("unhandled error requestId=%s", request_id)
                response = problem(500, "internal_error", "unexpected error", request_id)
        duration = time.perf_counter() - start
        response.headers["X-Request-Id"] = request_id
        route = request.scope.get("route")
        route_label = getattr(route, "path", "unmatched")
        HTTP_REQUESTS.labels(request.method, route_label, str(response.status_code)).inc()
        HTTP_LATENCY.labels(request.method, route_label).observe(duration)
        log.info("method=%s path=%s status=%s duration_ms=%.1f requestId=%s",
                 request.method, path, response.status_code, duration * 1000, request_id)
        return response

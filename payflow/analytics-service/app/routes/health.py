from fastapi import APIRouter, Response
from prometheus_client import CONTENT_TYPE_LATEST, generate_latest
from sqlalchemy import text

from app.db.session import get_engine

router = APIRouter(tags=["ops"])


@router.get("/health")
def health():
    try:
        with get_engine().connect() as conn:
            conn.execute(text("SELECT 1"))
        db = "UP"
    except Exception:  # noqa: BLE001
        db = "DOWN"
    status = "UP" if db == "UP" else "DEGRADED"
    return {"status": status, "service": "analytics-service", "db": db}


@router.get("/metrics")
def metrics():
    return Response(generate_latest(), media_type=CONTENT_TYPE_LATEST)

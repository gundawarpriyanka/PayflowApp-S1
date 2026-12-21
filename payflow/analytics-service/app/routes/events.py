from fastapi import APIRouter, Depends
from sqlalchemy.orm import Session

from app.db.session import get_db
from app.schemas import EventIn
from app.services.ingest import ingest_event

router = APIRouter(prefix="/internal/v1", tags=["internal"])


@router.post("/events")
def post_event(event: EventIn, db: Session = Depends(get_db)):
    """Idempotent: duplicates return status `duplicate`, older events `stale` (both 200)."""
    return ingest_event(db, event)

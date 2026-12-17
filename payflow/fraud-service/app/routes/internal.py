from fastapi import APIRouter, Depends, Request
from sqlalchemy.orm import Session

from app.db.session import get_db
from app.schemas import AssessmentRequest, AssessmentResult
from app.services.fraud_engine import assess_payment

router = APIRouter(prefix="/internal/v1", tags=["internal"])


@router.post("/assessments", response_model=AssessmentResult)
def create_assessment(body: AssessmentRequest, request: Request, db: Session = Depends(get_db)):
    """Idempotent per payment_id: an existing assessment is returned unchanged."""
    return assess_payment(db, body, request.app.state.provider)

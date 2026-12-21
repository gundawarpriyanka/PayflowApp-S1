from datetime import datetime, timezone
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field


class FeaturesIn(BaseModel):
    model_config = ConfigDict(extra="ignore")
    customer_attempts_last_hour: int = Field(default=0, ge=0)
    customer_failed_last_24h: int = Field(default=0, ge=0)
    customer_successful_count: int = Field(default=0, ge=0)
    customer_avg_amount: int | None = Field(default=None, ge=0)
    minutes_since_payment_created: float | None = Field(default=None, ge=0)


class AssessmentRequest(BaseModel):
    model_config = ConfigDict(extra="ignore")
    payment_id: str = Field(min_length=1, max_length=64)
    merchant_id: str = Field(min_length=1, max_length=32)
    customer_ref: str | None = Field(default=None, max_length=255)
    amount: int = Field(gt=0, le=10_000_000_000)
    currency: str = Field(default="INR", pattern="^INR$")
    payment_method: str | None = Field(default=None, max_length=20)
    features: FeaturesIn = Field(default_factory=FeaturesIn)


class AssessmentResult(BaseModel):
    assessment_id: str
    risk_score: int
    risk_level: str
    decision: str
    reason_codes: list[str]
    explanation: str
    provider: str
    model: str | None
    ai_status: str


class ReviewRequest(BaseModel):
    action: Literal["APPROVE", "REJECT"]
    note: str | None = Field(default=None, max_length=1000)


def iso_utc(dt: datetime | None) -> str | None:
    if dt is None:
        return None
    if dt.tzinfo is None:
        dt = dt.replace(tzinfo=timezone.utc)
    return dt.astimezone(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")

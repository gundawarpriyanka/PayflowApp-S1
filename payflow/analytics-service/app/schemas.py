from datetime import datetime, timezone

from pydantic import BaseModel, ConfigDict, Field


class FraudIn(BaseModel):
    model_config = ConfigDict(extra="ignore")
    decision: str | None = None
    risk_score: int | None = None
    risk_level: str | None = None
    fraud_status: str | None = None


class PaymentIn(BaseModel):
    model_config = ConfigDict(extra="ignore")
    payment_id: str = Field(min_length=1, max_length=64)
    merchant_id: str = Field(min_length=1, max_length=32)
    order_id: str | None = Field(default=None, max_length=255)
    customer_id: str | None = Field(default=None, max_length=255)
    amount: int = Field(ge=0)
    currency: str = "INR"
    status: str = Field(min_length=1, max_length=32)
    payment_method: str | None = Field(default=None, max_length=20)
    failure_code: str | None = Field(default=None, max_length=64)
    fraud: FraudIn | None = None
    created_at: datetime | None = None


class EventData(BaseModel):
    model_config = ConfigDict(extra="ignore")
    payment: PaymentIn


class EventIn(BaseModel):
    model_config = ConfigDict(extra="ignore")
    event_id: str = Field(min_length=1, max_length=64)
    type: str = Field(min_length=1, max_length=64)
    created_at: datetime
    data: EventData


def as_utc(dt: datetime) -> datetime:
    return dt.replace(tzinfo=timezone.utc) if dt.tzinfo is None else dt.astimezone(timezone.utc)


def iso_utc(dt: datetime | None) -> str | None:
    return None if dt is None else as_utc(dt).strftime("%Y-%m-%dT%H:%M:%SZ")

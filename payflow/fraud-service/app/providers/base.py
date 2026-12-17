"""AI provider contract. Providers NEVER raise and NEVER decide: they only return
an optional risk score that risk_scoring/policy may use to RAISE risk."""
import json
from abc import ABC, abstractmethod
from dataclasses import dataclass, field
from enum import Enum
from typing import Literal

from pydantic import BaseModel, Field

PROMPT_VERSION = "fraud-v1"


class AIFeatures(BaseModel):
    """Derived, non-identifying features. This is everything an external model may see:
    no payment/merchant/customer ids, names, emails or keys."""
    amount_inr: float
    currency: str
    payment_method: str | None
    hour_bucket_ist: str
    customer_attempts_last_hour: int
    customer_failed_last_24h: int
    customer_successful_count: int
    customer_avg_amount_inr: float | None
    minutes_since_payment_created: float | None
    rule_hits: list[str]
    rules_score: int
    # Local-only test hook for the deterministic mock provider (customer_ref contains "fraud").
    # Excluded from every serialisation, so it is never sent to an external model.
    synthetic_fraud_marker: bool = Field(default=False, exclude=True)

    def to_prompt_json(self) -> str:
        return json.dumps(self.model_dump(), sort_keys=True)


class AIReasonCode(str, Enum):
    AMOUNT_ANOMALY = "AMOUNT_ANOMALY"
    HIGH_VELOCITY = "HIGH_VELOCITY"
    REPEATED_FAILURES = "REPEATED_FAILURES"
    NEW_CUSTOMER = "NEW_CUSTOMER"
    ODD_HOUR = "ODD_HOUR"
    PAYMENT_METHOD_RISK = "PAYMENT_METHOD_RISK"
    RAPID_CHECKOUT = "RAPID_CHECKOUT"
    LOW_RISK = "LOW_RISK"


class AIAssessmentOutput(BaseModel):
    """Structured-output schema the model must return (OpenAI structured outputs)."""
    risk_score: int = Field(description="Fraud risk from 0 (safe) to 100 (certain fraud)")
    risk_level: Literal["LOW", "MEDIUM", "HIGH"]
    reason_codes: list[AIReasonCode]
    explanation: str = Field(description="One or two short sentences, no personal data")


SYSTEM_PROMPT = (
    "You are a payment fraud risk analyst for an Indian payment gateway. "
    "You receive ONLY anonymised, derived features of one card/UPI/netbanking payment in INR. "
    "Estimate the fraud risk as an integer risk_score 0-100 (0-39 LOW, 40-74 MEDIUM, 75-100 HIGH), "
    "pick the matching reason_codes (use LOW_RISK if nothing is suspicious) and give a short, factual "
    "explanation. Do not invent facts that are not in the features. Your score is advisory: a "
    "deterministic policy makes the final decision."
)


def build_messages(features: AIFeatures) -> list[dict]:
    return [
        {"role": "system", "content": SYSTEM_PROMPT},
        {"role": "user", "content": "Payment features (JSON):\n" + features.to_prompt_json()},
    ]


@dataclass
class AIResult:
    score: int | None
    reason_codes: list[str] = field(default_factory=list)
    explanation: str = ""
    model: str | None = None
    status: str = "SKIPPED"  # OK | TIMEOUT | ERROR | SKIPPED
    latency_ms: int | None = None


class FraudAIProvider(ABC):
    name: str = "base"
    prompt_version: str | None = PROMPT_VERSION

    @abstractmethod
    def assess(self, features: AIFeatures) -> AIResult:
        """Must never raise."""

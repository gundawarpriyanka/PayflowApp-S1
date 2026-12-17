"""Live AI smoke test: sends ONE synthetic, non-identifying assessment to the real provider.

Run from the fraud-service folder:
    .\\.venv\\Scripts\\python scripts\\ai_smoke_test.py
Uses FRAUD_PROVIDER if it is openai/azure_openai; otherwise picks azure_openai when all
AZURE_OPENAI_* values are set, else openai when OPENAI_API_KEY + OPENAI_MODEL are set.
Prints only the structured result (never keys or endpoints).
"""
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from app.config.settings import Settings  # noqa: E402
from app.providers.azure_openai_provider import AzureOpenAIProvider  # noqa: E402
from app.providers.base import AIFeatures  # noqa: E402
from app.providers.openai_provider import OpenAIChatProvider  # noqa: E402


def main() -> int:
    s = Settings()
    azure_ok = bool(s.azure_openai_endpoint and s.azure_openai_api_key and s.azure_openai_deployment)
    openai_ok = bool(s.openai_api_key and s.openai_model)
    choice = s.fraud_provider if s.fraud_provider in ("openai", "azure_openai") else (
        "azure_openai" if azure_ok else "openai" if openai_ok else None)
    if choice is None or (choice == "azure_openai" and not azure_ok) or (choice == "openai" and not openai_ok):
        print("SKIPPED: no AI credentials configured (set AZURE_OPENAI_* or OPENAI_API_KEY/OPENAI_MODEL)")
        return 0
    if choice == "azure_openai":
        provider = AzureOpenAIProvider(endpoint=s.azure_openai_endpoint, api_key=s.azure_openai_api_key,
                                       deployment=s.azure_openai_deployment, timeout_seconds=s.ai_timeout_seconds,
                                       max_completion_tokens=s.ai_max_completion_tokens)
    else:
        provider = OpenAIChatProvider(api_key=s.openai_api_key, model=s.openai_model,
                                      timeout_seconds=s.ai_timeout_seconds,
                                      max_completion_tokens=s.ai_max_completion_tokens)
    features = AIFeatures(amount_inr=350000.0, currency="INR", payment_method="CARD", hour_bucket_ist="night_00_05",
                          customer_attempts_last_hour=3, customer_failed_last_24h=2, customer_successful_count=0,
                          customer_avg_amount_inr=None, minutes_since_payment_created=0.5,
                          rule_hits=["HIGH_AMOUNT", "HIGH_VELOCITY", "REPEATED_FAILURES",
                                     "NEW_CUSTOMER_HIGH_VALUE", "ODD_HOUR"], rules_score=100)
    r = provider.assess(features)
    print(json.dumps({"provider": provider.name, "model": r.model, "status": r.status, "risk_score": r.score,
                      "reason_codes": r.reason_codes, "explanation": r.explanation, "latency_ms": r.latency_ms},
                     indent=2))
    return 0 if r.status == "OK" else 1


if __name__ == "__main__":
    raise SystemExit(main())

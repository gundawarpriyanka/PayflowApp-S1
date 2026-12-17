from app.providers.base import AIFeatures, AIResult, FraudAIProvider

MOCK_MODEL = "mock-fraud-v1"


class MockProvider(FraudAIProvider):
    """Deterministic stand-in for an LLM (no network). Contract §7:
    score = rules_score + 5 if any rule hit, else 10; customer_ref containing "fraud" -> 85."""
    name = "mock"

    def assess(self, features: AIFeatures) -> AIResult:
        if features.synthetic_fraud_marker:
            return AIResult(score=85, reason_codes=["AI_PATTERN_MATCH"],
                            explanation="mock AI: synthetic fraud marker detected",
                            model=MOCK_MODEL, status="OK", latency_ms=0)
        if features.rule_hits:
            score = min(100, features.rules_score + 5)
            text = f"mock AI: {len(features.rule_hits)} rule signal(s) present"
        else:
            score = 10
            text = "mock AI: no risk signals"
        return AIResult(score=score, reason_codes=[], explanation=text,
                        model=MOCK_MODEL, status="OK", latency_ms=0)

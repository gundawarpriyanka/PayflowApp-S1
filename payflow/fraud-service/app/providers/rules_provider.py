from app.providers.base import AIFeatures, AIResult, FraudAIProvider


class RulesOnlyProvider(FraudAIProvider):
    """No AI call at all: decisions come from rules + policy only."""
    name = "rules"
    prompt_version = None

    def assess(self, features: AIFeatures) -> AIResult:
        return AIResult(score=None, explanation="", model=None, status="SKIPPED", latency_ms=None)

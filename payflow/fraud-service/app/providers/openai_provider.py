"""OpenAI provider using the official `openai` SDK + structured outputs."""
import logging
import time
from collections.abc import Callable

import openai
from openai import OpenAI

from app.providers.base import (AIAssessmentOutput, AIFeatures, AIReasonCode, AIResult,
                                FraudAIProvider, build_messages)

log = logging.getLogger(__name__)


class OpenAIChatProvider(FraudAIProvider):
    name = "openai"

    def __init__(self, *, api_key: str, model: str, timeout_seconds: float,
                 max_completion_tokens: int = 2000,
                 client_factory: Callable[[], OpenAI] | None = None):
        self.model = model
        self.timeout_seconds = timeout_seconds
        self.max_completion_tokens = max_completion_tokens
        self._api_key = api_key
        self._client_factory = client_factory
        self._client: OpenAI | None = None

    def _configured(self) -> bool:
        return bool(self._api_key and self.model)

    def _make_client(self) -> OpenAI:
        return OpenAI(api_key=self._api_key, timeout=self.timeout_seconds, max_retries=1)

    def _get_client(self) -> OpenAI:
        if self._client is None:
            self._client = self._client_factory() if self._client_factory else self._make_client()
        return self._client

    def assess(self, features: AIFeatures) -> AIResult:
        if not self._client_factory and not self._configured():
            return AIResult(score=None, explanation=f"{self.name} provider not configured",
                            model=self.model or None, status="ERROR", latency_ms=0)
        start = time.perf_counter()

        def elapsed() -> int:
            return int((time.perf_counter() - start) * 1000)

        try:
            completion = self._get_client().chat.completions.parse(
                model=self.model,
                messages=build_messages(features),
                response_format=AIAssessmentOutput,
                max_completion_tokens=self.max_completion_tokens,
            )
            message = completion.choices[0].message
            parsed: AIAssessmentOutput | None = message.parsed
            if parsed is None:
                log.warning("AI provider %s returned no parsed output (refusal=%s)", self.name, bool(message.refusal))
                return AIResult(score=None, explanation="AI returned no structured output",
                                model=self.model, status="ERROR", latency_ms=elapsed())
            score = max(0, min(100, int(parsed.risk_score)))
            codes = [f"AI_{c.value}" for c in parsed.reason_codes if c != AIReasonCode.LOW_RISK]
            return AIResult(score=score, reason_codes=codes, explanation=parsed.explanation[:500],
                            model=getattr(completion, "model", None) or self.model,
                            status="OK", latency_ms=elapsed())
        except openai.APITimeoutError:
            log.warning("AI provider %s timed out after %d ms", self.name, elapsed())
            return AIResult(score=None, explanation="AI analysis timed out", model=self.model,
                            status="TIMEOUT", latency_ms=elapsed())
        except Exception as exc:  # noqa: BLE001 - providers must never raise
            # Log the exception type only: messages could echo request details.
            log.warning("AI provider %s failed: %s", self.name, type(exc).__name__)
            return AIResult(score=None, explanation="AI analysis failed", model=self.model,
                            status="ERROR", latency_ms=elapsed())

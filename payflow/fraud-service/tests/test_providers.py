"""Provider tests: mock determinism and OpenAI / Azure OpenAI with the SDK client mocked."""
import json
from types import SimpleNamespace

import httpx
import openai
import pytest

from app.providers.azure_openai_provider import AzureOpenAIProvider, azure_base_url
from app.providers.base import AIAssessmentOutput, AIFeatures, AIReasonCode, build_messages
from app.providers.factory import build_provider
from app.providers.mock_provider import MockProvider
from app.providers.openai_provider import OpenAIChatProvider
from app.providers.rules_provider import RulesOnlyProvider


def features(**kw) -> AIFeatures:
    base = dict(amount_inr=3500.0, currency="INR", payment_method="UPI", hour_bucket_ist="afternoon_12_17",
                customer_attempts_last_hour=1, customer_failed_last_24h=0, customer_successful_count=2,
                customer_avg_amount_inr=3000.0, minutes_since_payment_created=1.5, rule_hits=[], rules_score=0)
    return AIFeatures(**(base | kw))


class FakeClient:
    """Stands in for openai.OpenAI: records the parse() call and returns/raises what we tell it."""

    def __init__(self, result=None, exc=None):
        self.calls = []
        self._result, self._exc = result, exc
        self.chat = SimpleNamespace(completions=SimpleNamespace(parse=self._parse))

    def _parse(self, **kwargs):
        self.calls.append(kwargs)
        if self._exc:
            raise self._exc
        return self._result


def completion(parsed, model="gpt-test", refusal=None):
    msg = SimpleNamespace(parsed=parsed, refusal=refusal)
    return SimpleNamespace(model=model, choices=[SimpleNamespace(message=msg)])


GOOD = AIAssessmentOutput(risk_score=72, risk_level="MEDIUM",
                          reason_codes=[AIReasonCode.AMOUNT_ANOMALY, AIReasonCode.LOW_RISK],
                          explanation="Amount is high relative to history.")


# ---------- rules / mock ----------
def test_rules_provider_skips_ai():
    r = RulesOnlyProvider().assess(features())
    assert r.status == "SKIPPED" and r.score is None


def test_mock_provider_is_deterministic():
    p = MockProvider()
    assert p.assess(features()).score == 10
    hit = features(rule_hits=["HIGH_AMOUNT", "NEW_CUSTOMER_HIGH_VALUE"], rules_score=55)
    results = {p.assess(hit).score for _ in range(5)}
    assert results == {60}
    assert p.assess(features(rule_hits=["HIGH_AMOUNT"], rules_score=100)).score == 100  # capped
    flagged = p.assess(features(synthetic_fraud_marker=True))
    assert flagged.score == 85 and "mock" in flagged.explanation and flagged.status == "OK"


def test_marker_never_serialised_to_model():
    payload = json.loads(features(synthetic_fraud_marker=True).to_prompt_json())
    assert "synthetic_fraud_marker" not in payload
    forbidden = {"payment_id", "merchant_id", "customer_ref", "customer_id", "email", "name"}
    assert forbidden.isdisjoint(payload)


# ---------- openai ----------
def make_openai(client):
    return OpenAIChatProvider(api_key="sk-test", model="gpt-test", timeout_seconds=2, client_factory=lambda: client)


def test_openai_success_returns_parsed_structured_output():
    client = FakeClient(result=completion(GOOD))
    r = make_openai(client).assess(features())
    assert r.status == "OK" and r.score == 72 and r.model == "gpt-test"
    assert r.reason_codes == ["AI_AMOUNT_ANOMALY"]  # LOW_RISK dropped, prefixed
    call = client.calls[0]
    assert call["response_format"] is AIAssessmentOutput
    assert call["model"] == "gpt-test" and call["max_completion_tokens"] > 0
    assert call["messages"] == build_messages(features())


def test_openai_score_is_clamped():
    out = AIAssessmentOutput(risk_score=250, risk_level="HIGH", reason_codes=[], explanation="x")
    assert make_openai(FakeClient(result=completion(out))).assess(features()).score == 100


def test_openai_timeout_maps_to_timeout():
    exc = openai.APITimeoutError(request=httpx.Request("POST", "https://example.invalid"))
    r = make_openai(FakeClient(exc=exc)).assess(features())
    assert r.status == "TIMEOUT" and r.score is None and r.latency_ms is not None


@pytest.mark.parametrize("exc", [RuntimeError("boom"), ValueError("bad json"),
                                 openai.APIConnectionError(request=httpx.Request("POST", "https://x.invalid"))])
def test_openai_exception_maps_to_error(exc):
    r = make_openai(FakeClient(exc=exc)).assess(features())
    assert r.status == "ERROR" and r.score is None


def test_openai_refusal_maps_to_error():
    r = make_openai(FakeClient(result=completion(None, refusal="no"))).assess(features())
    assert r.status == "ERROR"


def test_openai_not_configured_is_error_not_exception():
    r = OpenAIChatProvider(api_key="", model="", timeout_seconds=1).assess(features())
    assert r.status == "ERROR"


def test_openai_real_client_construction(monkeypatch):
    captured = {}

    class Spy:
        def __init__(self, **kw):
            captured.update(kw)
            self.chat = SimpleNamespace(completions=SimpleNamespace(parse=lambda **k: completion(GOOD)))

    monkeypatch.setattr("app.providers.openai_provider.OpenAI", Spy)
    r = OpenAIChatProvider(api_key="sk-x", model="gpt-x", timeout_seconds=3).assess(features())
    assert r.status == "OK"
    assert captured == {"api_key": "sk-x", "timeout": 3, "max_retries": 1}


# ---------- azure openai ----------
def test_azure_base_url():
    assert azure_base_url("https://res.openai.azure.com/") == "https://res.openai.azure.com/openai/v1/"
    assert azure_base_url("https://res.openai.azure.com") == "https://res.openai.azure.com/openai/v1/"


def test_azure_uses_v1_base_url_and_deployment_as_model(monkeypatch):
    captured = {}
    client = FakeClient(result=completion(GOOD, model="my-deployment"))

    def fake_openai(**kw):
        captured.update(kw)
        return client

    monkeypatch.setattr("app.providers.azure_openai_provider.OpenAI", fake_openai)
    p = AzureOpenAIProvider(endpoint="https://res.openai.azure.com/", api_key="az-key",
                            deployment="my-deployment", timeout_seconds=4)
    r = p.assess(features())
    assert r.status == "OK" and r.score == 72 and p.name == "azure_openai"
    assert captured == {"base_url": "https://res.openai.azure.com/openai/v1/", "api_key": "az-key",
                        "timeout": 4, "max_retries": 1}
    assert client.calls[0]["model"] == "my-deployment"
    assert client.calls[0]["response_format"] is AIAssessmentOutput


def test_azure_timeout_and_error():
    t = openai.APITimeoutError(request=httpx.Request("POST", "https://x.invalid"))
    mk = lambda c: AzureOpenAIProvider(endpoint="https://r", api_key="k", deployment="d", timeout_seconds=1,
                                       client_factory=lambda: c)
    assert mk(FakeClient(exc=t)).assess(features()).status == "TIMEOUT"
    assert mk(FakeClient(exc=Exception("x"))).assess(features()).status == "ERROR"


def test_factory_selects_provider():
    from app.config.settings import Settings
    for name, cls in [("rules", RulesOnlyProvider), ("mock", MockProvider), ("openai", OpenAIChatProvider),
                      ("azure_openai", AzureOpenAIProvider)]:
        assert type(build_provider(Settings(_env_file=None, fraud_provider=name))) is cls

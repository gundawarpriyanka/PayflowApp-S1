from app.config.settings import Settings
from app.providers.azure_openai_provider import AzureOpenAIProvider
from app.providers.base import FraudAIProvider
from app.providers.mock_provider import MockProvider
from app.providers.openai_provider import OpenAIChatProvider
from app.providers.rules_provider import RulesOnlyProvider


def build_provider(settings: Settings) -> FraudAIProvider:
    match settings.fraud_provider:
        case "rules":
            return RulesOnlyProvider()
        case "openai":
            return OpenAIChatProvider(api_key=settings.openai_api_key, model=settings.openai_model,
                                      timeout_seconds=settings.ai_timeout_seconds,
                                      max_completion_tokens=settings.ai_max_completion_tokens)
        case "azure_openai":
            return AzureOpenAIProvider(endpoint=settings.azure_openai_endpoint,
                                       api_key=settings.azure_openai_api_key,
                                       deployment=settings.azure_openai_deployment,
                                       timeout_seconds=settings.ai_timeout_seconds,
                                       max_completion_tokens=settings.ai_max_completion_tokens)
        case _:
            return MockProvider()

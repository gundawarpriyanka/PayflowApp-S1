"""Azure OpenAI via the official `openai` SDK and the Azure OpenAI v1 API surface:
OpenAI(base_url=f"{endpoint}/openai/v1/", api_key=key); model = deployment name."""
from collections.abc import Callable

from openai import OpenAI

from app.providers.openai_provider import OpenAIChatProvider


def azure_base_url(endpoint: str) -> str:
    return f"{endpoint.rstrip('/')}/openai/v1/"


class AzureOpenAIProvider(OpenAIChatProvider):
    name = "azure_openai"

    def __init__(self, *, endpoint: str, api_key: str, deployment: str, timeout_seconds: float,
                 max_completion_tokens: int = 2000,
                 client_factory: Callable[[], OpenAI] | None = None):
        super().__init__(api_key=api_key, model=deployment, timeout_seconds=timeout_seconds,
                         max_completion_tokens=max_completion_tokens, client_factory=client_factory)
        self.endpoint = endpoint

    def _configured(self) -> bool:
        return bool(self.endpoint and self._api_key and self.model)

    def _make_client(self) -> OpenAI:
        return OpenAI(base_url=azure_base_url(self.endpoint), api_key=self._api_key,
                      timeout=self.timeout_seconds, max_retries=1)

"""Fraud-service configuration (pydantic-settings).

Values come from (highest priority first): real environment variables, `./.env`,
then the repo-root `../.env`. Per-service DB passwords are NOT in .env - the local
development default below is used unless DATABASE_URL / DB_PASSWORD is set.
"""
from functools import lru_cache
from typing import Literal

from pydantic import Field
from pydantic_settings import BaseSettings, SettingsConfigDict

ProviderName = Literal["rules", "mock", "openai", "azure_openai"]


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=("../.env", ".env"), extra="ignore", env_file_encoding="utf-8")

    service_name: str = "fraud-service"

    # Database
    database_url: str | None = None
    payflow_db_host: str = "localhost"
    payflow_db_port: int = 5432
    payflow_db_name: str = "payflow"
    db_user: str = "pf_fraud"
    db_password: str = "pf_fraud_dev"  # local development only
    run_migrations: bool = True  # run `alembic upgrade head` at startup

    # Security
    payflow_internal_token: str = ""

    # Downstream services (review flow)
    ledger_service_url: str = "http://localhost:8103"
    payment_service_url: str = "http://localhost:8102"
    downstream_timeout_seconds: float = 5.0

    # AI provider
    fraud_provider: ProviderName = "mock"
    ai_timeout_seconds: float = 8.0
    ai_max_completion_tokens: int = Field(default=2000, ge=64)
    openai_api_key: str = ""
    openai_model: str = ""
    azure_openai_endpoint: str = ""
    azure_openai_api_key: str = ""
    azure_openai_deployment: str = ""

    @property
    def sqlalchemy_url(self) -> str:
        if self.database_url:
            return self.database_url
        return (
            f"postgresql+psycopg://{self.db_user}:{self.db_password}"
            f"@{self.payflow_db_host}:{self.payflow_db_port}/{self.payflow_db_name}"
        )


@lru_cache
def get_settings() -> Settings:
    return Settings()

"""Analytics-service configuration (pydantic-settings): env > ./.env > ../.env."""
from functools import lru_cache

from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=("../.env", ".env"), extra="ignore", env_file_encoding="utf-8")

    service_name: str = "analytics-service"
    database_url: str | None = None
    payflow_db_host: str = "localhost"
    payflow_db_port: int = 5432
    payflow_db_name: str = "payflow"
    db_user: str = "pf_analytics"
    db_password: str = "pf_analytics_dev"  # local development only
    run_migrations: bool = True

    payflow_internal_token: str = ""
    ledger_service_url: str = "http://localhost:8103"
    ledger_timeout_seconds: float = 2.0
    dashboard_timezone: str = "Asia/Kolkata"

    @property
    def sqlalchemy_url(self) -> str:
        if self.database_url:
            return self.database_url
        return (f"postgresql+psycopg://{self.db_user}:{self.db_password}"
                f"@{self.payflow_db_host}:{self.payflow_db_port}/{self.payflow_db_name}")


@lru_cache
def get_settings() -> Settings:
    return Settings()

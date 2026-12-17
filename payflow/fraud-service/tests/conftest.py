"""Test configuration. All settings are set explicitly here: tests never rely on .env secrets
(real env vars take priority over the ../.env file in pydantic-settings)."""
import os

TEST_DB_URL = os.environ.get("FRAUD_TEST_DATABASE_URL",
                             "postgresql+psycopg://pf_fraud:pf_fraud_dev@localhost:5432/payflow_test")
TEST_TOKEN = "test-internal-token-0123456789abcdef"

os.environ.update({
    "DATABASE_URL": TEST_DB_URL,
    "PAYFLOW_INTERNAL_TOKEN": TEST_TOKEN,
    "FRAUD_PROVIDER": "mock",
    "AI_TIMEOUT_SECONDS": "2",
    "OPENAI_API_KEY": "",
    "OPENAI_MODEL": "",
    "AZURE_OPENAI_ENDPOINT": "",
    "AZURE_OPENAI_API_KEY": "",
    "AZURE_OPENAI_DEPLOYMENT": "",
    "RUN_MIGRATIONS": "false",
    "LEDGER_SERVICE_URL": "http://ledger.test",
    "PAYMENT_SERVICE_URL": "http://payment.test",
})

import pytest  # noqa: E402
from sqlalchemy import text  # noqa: E402

from app.config.settings import get_settings  # noqa: E402

get_settings.cache_clear()


@pytest.fixture(scope="session")
def migrated_db():
    from app.db.migrate import upgrade_head
    from app.db.session import get_engine
    upgrade_head(TEST_DB_URL)
    return get_engine()


@pytest.fixture()
def db_engine(migrated_db):
    with migrated_db.begin() as conn:
        conn.execute(text("TRUNCATE fraud.assessments"))
    yield migrated_db
    with migrated_db.begin() as conn:
        conn.execute(text("TRUNCATE fraud.assessments"))


@pytest.fixture()
def app(db_engine):
    from app.main import app as fastapi_app
    from app.providers.mock_provider import MockProvider
    fastapi_app.state.provider = MockProvider()
    yield fastapi_app
    fastapi_app.state.provider = MockProvider()


@pytest.fixture()
def client(app):
    from fastapi.testclient import TestClient
    with TestClient(app) as c:
        c.headers.update({"X-Internal-Token": TEST_TOKEN})
        yield c


ADMIN = {"X-PF-Role": "ADMIN", "X-PF-User-Id": "admin-user-1"}

"""All settings set explicitly: tests never rely on .env secrets."""
import os

TEST_DB_URL = os.environ.get("ANALYTICS_TEST_DATABASE_URL",
                             "postgresql+psycopg://pf_analytics:pf_analytics_dev@localhost:5432/payflow_test")
TEST_TOKEN = "test-internal-token-analytics-0123456789"

os.environ.update({
    "DATABASE_URL": TEST_DB_URL,
    "PAYFLOW_INTERNAL_TOKEN": TEST_TOKEN,
    "RUN_MIGRATIONS": "false",
    "LEDGER_SERVICE_URL": "http://ledger.test",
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
    def wipe():
        with migrated_db.begin() as conn:
            conn.execute(text("TRUNCATE analytics.processed_events, analytics.payment_facts"))
    wipe()
    yield migrated_db
    wipe()


@pytest.fixture()
def client(db_engine):
    from fastapi.testclient import TestClient

    from app.main import app
    with TestClient(app) as c:
        c.headers.update({"X-Internal-Token": TEST_TOKEN})
        yield c


ADMIN = {"X-PF-Role": "ADMIN", "X-PF-User-Id": "u-admin"}
MER_A = {"X-PF-Merchant-Id": "MER-AAAAAAAA", "X-PF-Role": "MERCHANT"}
MER_B = {"X-PF-Merchant-Id": "MER-BBBBBBBB", "X-PF-Role": "MERCHANT"}

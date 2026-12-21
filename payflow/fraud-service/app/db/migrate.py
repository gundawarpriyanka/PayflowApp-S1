"""Programmatic `alembic upgrade head` (used at startup and by tests)."""
from pathlib import Path

from alembic import command
from alembic.config import Config

SERVICE_ROOT = Path(__file__).resolve().parents[2]


def upgrade_head(database_url: str | None = None) -> None:
    cfg = Config(str(SERVICE_ROOT / "alembic.ini"))
    cfg.set_main_option("script_location", str(SERVICE_ROOT / "alembic"))
    if database_url:
        cfg.attributes["database_url"] = database_url
    command.upgrade(cfg, "head")

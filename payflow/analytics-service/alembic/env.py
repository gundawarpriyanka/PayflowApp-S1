"""Alembic environment: tables and the version table live in schema `analytics`."""
from alembic import context
from sqlalchemy import create_engine, pool

from app.config.settings import get_settings
from app.db.models import SCHEMA, Base

config = context.config
target_metadata = Base.metadata


def _url() -> str:
    return config.attributes.get("database_url") or get_settings().sqlalchemy_url


def run_migrations_offline() -> None:
    context.configure(url=_url(), target_metadata=target_metadata, literal_binds=True,
                      version_table_schema=SCHEMA, include_schemas=True)
    with context.begin_transaction():
        context.run_migrations()


def run_migrations_online() -> None:
    engine = create_engine(_url(), poolclass=pool.NullPool)
    with engine.connect() as connection:
        # The schema itself is created by database/setup-database.ps1 (owned by pf_analytics);
        # the service role has no CREATE privilege on the database, so we do not create it here.
        context.configure(connection=connection, target_metadata=target_metadata,
                          version_table_schema=SCHEMA, include_schemas=True)
        with context.begin_transaction():
            context.run_migrations()
    engine.dispose()


if context.is_offline_mode():
    run_migrations_offline()
else:
    run_migrations_online()

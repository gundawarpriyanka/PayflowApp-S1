"""PayFlow fraud-service (port 8105)."""
import logging
from contextlib import asynccontextmanager

from fastapi import FastAPI

from app.config.settings import get_settings
from app.core.errors import install_error_handlers
from app.core.logging_setup import configure_logging
from app.core.middleware import install_middleware
from app.db.migrate import upgrade_head
from app.providers.factory import build_provider
from app.routes import admin, health, internal

log = logging.getLogger("payflow.fraud")


def create_app() -> FastAPI:
    configure_logging()
    settings = get_settings()

    @asynccontextmanager
    async def lifespan(app: FastAPI):
        if settings.run_migrations:
            upgrade_head()
            log.info("alembic upgrade head done")
        log.info("fraud-service started provider=%s", settings.fraud_provider)
        yield

    app = FastAPI(title="PayFlow fraud-service", version="1.0.0", lifespan=lifespan)
    app.state.provider = build_provider(settings)
    install_error_handlers(app)
    install_middleware(app, lambda: get_settings().payflow_internal_token)
    app.include_router(health.router)
    app.include_router(internal.router)
    app.include_router(admin.router)
    return app


app = create_app()

"""PayFlow analytics-service (port 8104)."""
import logging
from contextlib import asynccontextmanager

from fastapi import FastAPI

from app.config.settings import get_settings
from app.core.errors import install_error_handlers
from app.core.logging_setup import configure_logging
from app.core.middleware import install_middleware
from app.db.migrate import upgrade_head
from app.routes import dashboards, events, health

log = logging.getLogger("payflow.analytics")


def create_app() -> FastAPI:
    configure_logging()
    settings = get_settings()

    @asynccontextmanager
    async def lifespan(app: FastAPI):
        if settings.run_migrations:
            upgrade_head()
            log.info("alembic upgrade head done")
        log.info("analytics-service started")
        yield

    app = FastAPI(title="PayFlow analytics-service", version="1.0.0", lifespan=lifespan)
    install_error_handlers(app)
    install_middleware(app, lambda: get_settings().payflow_internal_token)
    app.include_router(health.router)
    app.include_router(events.router)
    app.include_router(dashboards.merchant_router)
    app.include_router(dashboards.admin_router)
    return app


app = create_app()

from fastapi import Header

from app.core.errors import ApiError


def require_admin(x_pf_role: str | None = Header(default=None)) -> None:
    if x_pf_role != "ADMIN":
        raise ApiError(403, "forbidden", "admin role required")

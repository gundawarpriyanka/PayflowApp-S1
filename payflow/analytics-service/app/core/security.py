from fastapi import Header

from app.core.errors import ApiError


def require_admin(x_pf_role: str | None = Header(default=None)) -> None:
    if x_pf_role != "ADMIN":
        raise ApiError(403, "forbidden", "admin role required")


def require_merchant(x_pf_merchant_id: str | None = Header(default=None)) -> str:
    if not x_pf_merchant_id:
        raise ApiError(401, "unauthorized", "merchant context missing")
    return x_pf_merchant_id

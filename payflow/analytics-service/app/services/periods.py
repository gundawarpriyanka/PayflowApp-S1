"""Date-range parsing and Asia/Kolkata period bucketing helpers."""
from datetime import date, datetime, time, timedelta, timezone
from zoneinfo import ZoneInfo

from app.core.errors import ApiError

IST = ZoneInfo("Asia/Kolkata")
MAX_PERIODS = 1000


def today_ist() -> date:
    return datetime.now(timezone.utc).astimezone(IST).date()


def ist_midnight_utc(d: date) -> datetime:
    return datetime.combine(d, time.min, tzinfo=IST).astimezone(timezone.utc)


def parse_bound(value: str | None, name: str, *, end: bool) -> datetime | None:
    """`YYYY-MM-DD` = an IST calendar day (inclusive for `to`); otherwise an ISO-8601 instant."""
    if not value:
        return None
    try:
        if len(value) == 10:
            d = date.fromisoformat(value)
            return ist_midnight_utc(d + timedelta(days=1) if end else d)
        dt = datetime.fromisoformat(value.replace("Z", "+00:00"))
        return (dt.replace(tzinfo=timezone.utc) if dt.tzinfo is None else dt).astimezone(timezone.utc)
    except ValueError:
        raise ApiError(400, "validation_error", f"{name} must be YYYY-MM-DD or ISO-8601") from None


def parse_range(frm: str | None, to: str | None) -> tuple[datetime | None, datetime | None]:
    start, stop = parse_bound(frm, "from", end=False), parse_bound(to, "to", end=True)
    if start and stop and start >= stop:
        raise ApiError(400, "validation_error", "from must be before to")
    return start, stop


def bucket_start(d: date, granularity: str) -> date:
    if granularity == "week":
        return d - timedelta(days=d.weekday())  # ISO week, Monday
    if granularity == "month":
        return d.replace(day=1)
    return d


def next_bucket(d: date, granularity: str) -> date:
    if granularity == "day":
        return d + timedelta(days=1)
    if granularity == "week":
        return d + timedelta(days=7)
    return date(d.year + (d.month == 12), d.month % 12 + 1, 1)


def shift_months(d: date, months: int) -> date:
    idx = d.year * 12 + d.month - 1 + months
    return date(idx // 12, idx % 12 + 1, 1)


def label(d: date, granularity: str) -> str:
    return d.strftime("%Y-%m") if granularity == "month" else d.isoformat()


def revenue_periods(granularity: str, frm: str | None, to: str | None) -> list[date]:
    """Bucket start dates (IST) covering [from, to]; defaults: 30 days / 12 weeks / 12 months ending today."""
    def as_ist_date(value: str | None, name: str, end: bool) -> date | None:
        dt = parse_bound(value, name, end=end)
        if dt is None:
            return None
        local = dt.astimezone(IST)
        if end:  # exclusive bound -> last included instant
            local = (dt - timedelta(microseconds=1)).astimezone(IST)
        return local.date()

    last = bucket_start(as_ist_date(to, "to", True) or today_ist(), granularity)
    first_date = as_ist_date(frm, "from", False)
    if first_date is None:
        if granularity == "day":
            first = last - timedelta(days=29)
        elif granularity == "week":
            first = last - timedelta(weeks=11)
        else:
            first = shift_months(last, -11)
    else:
        first = bucket_start(first_date, granularity)
    if first > last:
        raise ApiError(400, "validation_error", "from must be before to")
    periods = []
    cur = first
    while cur <= last:
        periods.append(cur)
        if len(periods) > MAX_PERIODS:
            raise ApiError(400, "validation_error", f"range too large (max {MAX_PERIODS} periods)")
        cur = next_bucket(cur, granularity)
    return periods

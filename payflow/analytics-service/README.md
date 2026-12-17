# PayFlow analytics-service (FastAPI, port 8104, schema `analytics`)

Consumes payment events from payment-service's outbox and serves merchant + admin KPIs (BUILD-CONTRACT §9).

- `POST /internal/v1/events` – envelope `{event_id, type, created_at, data:{payment:{...}}}`. Idempotent:
  `processed_events` dedupes redeliveries (`{"status":"duplicate"}`), and a payment fact is only updated by an
  event whose `created_at` is not older than the stored one (`{"status":"stale"}`), so out-of-order delivery never
  regresses a status. New facts → `{"status":"processed"}`. Always 200 for valid envelopes.
- Merchant (`X-PF-Merchant-Id` required, else 401) under `/api/v1/analytics/…`; admin (`X-PF-Role: ADMIN`, else 403;
  optional `merchant_id` filter) under `/api/v1/admin/analytics/…`. Same shapes:
  `summary?from=&to=`, `revenue?granularity=day|week|month&from=&to=`, `status-breakdown`, `fraud-stats`,
  `recent?limit=10`, `export.csv?from=&to=`; admin only: `merchants`.
- `from`/`to`: `YYYY-MM-DD` (an Asia/Kolkata calendar day, `to` inclusive) or an ISO-8601 instant. Date filters apply to
  the payment's `created_at`.
- Revenue: SUCCEEDED payments only, bucketed by `created_at` in Asia/Kolkata (week = ISO week starting Monday), every
  period present (zero-filled). Period labels: `YYYY-MM-DD` for day/week (week start), `YYYY-MM` for month. Defaults:
  last 30 days / 12 weeks / 12 months ending today (IST).
- Summary balances come from ledger `GET /internal/v1/balances/{merchant_id}` (merchant scope, or admin with
  `merchant_id`); ledger down → `available_balance`/`held_balance` = null. `pending_payments` counts PENDING + PROCESSING.
- CSV: `text/csv`, `Content-Disposition: attachment; filename=payments.csv`, amounts as rupees `139999.00`; cells starting
  with `= + - @` are prefixed with `'` (spreadsheet formula-injection guard).
- `/api/**` and `/internal/**` require `X-Internal-Token` (constant-time compare). `/health`, `/metrics` are open.

## Setup / run (PowerShell, from `payflow\analytics-service`)
```powershell
py -3.12 -m venv .venv
.\.venv\Scripts\python -m pip install -r requirements-dev.txt
.\.venv\Scripts\python -m alembic upgrade head      # also runs at startup (RUN_MIGRATIONS=true)
.\.venv\Scripts\python -m uvicorn app.main:app --host 127.0.0.1 --port 8104
```
Config: env > `.\.env` > `..\.env`. DB default `postgresql+psycopg://pf_analytics:pf_analytics_dev@localhost:5432/payflow`
(override `DATABASE_URL` / `DB_PASSWORD`), `LEDGER_SERVICE_URL=http://localhost:8103`.

## Tests
```powershell
.\.venv\Scripts\python -m pytest -q     # uses database payflow_test, truncates analytics tables around each test
```
Covers event idempotency, out-of-order events, merchant isolation, IST revenue bucketing + zero fill, CSV content,
admin role enforcement, internal token, ledger-down tolerance (ledger mocked with respx).

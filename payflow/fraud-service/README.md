# PayFlow fraud-service (FastAPI, port 8105, schema `fraud`)

Deterministic rules + risk scoring + policy decide every payment (ALLOW / REVIEW / BLOCK).
An optional AI provider (`FRAUD_PROVIDER=rules|mock|openai|azure_openai`, default `mock`) may only
**raise** the risk score; it can never produce a BLOCK on its own and an AI failure is never a silent
ALLOW (`AI_UNAVAILABLE` + at least REVIEW above ₹2,00,000). See BUILD-CONTRACT §7.

```
app/main.py                    app factory, lifespan (alembic upgrade head), routers
app/routes/                    internal.py (assessments), admin.py (list/detail/stats/review), health.py
app/services/risk_scoring.py   the rules + score combination + risk level
app/services/policy.py         the ONLY decision maker
app/services/fraud_engine.py   orchestration + persistence (idempotent per payment_id)
app/services/downstream.py     ledger / payment internal calls for the review flow
app/providers/                 base, rules, mock, openai, azure_openai (official openai SDK, structured outputs)
alembic/                       migrations (tables + alembic_version in schema fraud)
scripts/ai_smoke_test.py       one live call to the configured AI provider
tests/                         pytest (unit + API against payflow_test) + tests/data/labelled_cases.json
```

## Setup (PowerShell, from `payflow\fraud-service`)
```powershell
py -3.12 -m venv .venv
.\.venv\Scripts\python -m pip install -r requirements-dev.txt   # requirements.txt for runtime only
.\.venv\Scripts\python -m alembic upgrade head                   # also runs automatically at startup (RUN_MIGRATIONS=true)
.\.venv\Scripts\python -m uvicorn app.main:app --host 127.0.0.1 --port 8105
```
Config is read from env, `.\.env`, then `..\.env` (repo root). DB defaults to
`postgresql+psycopg://pf_fraud:pf_fraud_dev@localhost:5432/payflow` (override with `DATABASE_URL` or `DB_PASSWORD`).
Note: payment-service waits 4 s for fraud; keep `AI_TIMEOUT_SECONDS` well below that when a real AI
provider is enabled (the SDK makes up to 2 attempts, `max_retries=1`), otherwise payment-service falls
back to REVIEW / `FRAUD_SERVICE_UNAVAILABLE`.

## Tests
```powershell
.\.venv\Scripts\python -m pytest -q          # needs PostgreSQL with database payflow_test (setup-database.ps1)
.\.venv\Scripts\python -m pytest -q -s tests\test_model_evaluation.py   # prints evaluation metrics
```
Tests set every setting explicitly (never read secrets from `.env`), migrate `payflow_test` with Alembic
and truncate `fraud.assessments` around each API test. The OpenAI/Azure SDK client is mocked; ledger and
payment calls are mocked with respx.

## Evaluated risk-scoring model
`tests/data/labelled_cases.json`: 40 hand-crafted synthetic payments (15 fraud, 25 legit, incl. deliberate
hard cases). Positive = REVIEW or BLOCK. Rules-only result (no AI):

| TP | FP | FN | TN | precision | recall | FPR | BLOCK precision |
|---|---|---|---|---|---|---|---|
| 13 | 2 | 2 | 23 | 0.867 | 0.867 | 0.080 | 1.000 (5 blocks) |

Thresholds asserted: precision ≥ 0.80, recall ≥ 0.80, FPR ≤ 0.10, BLOCK precision = 1.0 (blocking a genuine
customer is the most expensive error). The misses are low-signal fraud (small card tests); the false positives
are a loyal customer's ₹2.2L order and a retry-heavy legit checkout – both land in REVIEW, not BLOCK.
The dataset is synthetic and small: it is a regression guard for the rules, not a statistical claim.

## Live AI check
```powershell
# with AZURE_OPENAI_ENDPOINT / AZURE_OPENAI_API_KEY / AZURE_OPENAI_DEPLOYMENT (or OPENAI_API_KEY + OPENAI_MODEL) set:
.\.venv\Scripts\python scripts\ai_smoke_test.py
```
Prints only provider, model, status, score, reason codes, explanation and latency. Only derived features are
sent (amount in rupees, currency, method, IST hour bucket, the 5 customer features, rule hits) – never ids,
names, emails or keys.

## API
- `POST /internal/v1/assessments` (X-Internal-Token) → `{assessment_id, risk_score, risk_level, decision, reason_codes, explanation, provider, model, ai_status}`
- `GET /api/v1/admin/fraud/assessments?decision=&risk_level=&review_status=&merchant_id=&page=0&size=20`
- `GET /api/v1/admin/fraud/assessments/{id}` (includes `features`)
- `GET /api/v1/admin/fraud/stats`
- `POST /api/v1/admin/fraud/assessments/{id}/review` `{action: APPROVE|REJECT, note}` → ledger hold release/reverse, then payment fraud-status
- Admin endpoints need `X-PF-Role: ADMIN` (set by the gateway) in addition to `X-Internal-Token`.
- `GET /health`, `GET /metrics` (open).

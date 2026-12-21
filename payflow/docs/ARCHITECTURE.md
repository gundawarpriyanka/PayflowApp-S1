# PayFlow – Architecture

PayFlow is a Stripe-inspired **payments SaaS company**. Any business (a *merchant*) can sign up, get API
keys, send its customers to PayFlow's hosted checkout and watch its money arrive in a ledger-backed balance.
GalaxyHub (a Samsung phone shop, separate repository) is the first merchant and integrates exactly like an
external company would: over HTTPS/REST with a secret API key and signed webhooks.

> Stage I runs everything locally on Windows (no Docker, no cloud). Stages II/III containerise it,
> provision Azure with Terraform and deploy with Helm + Argo CD. The design below is already shaped for that.

## 1. Big picture

```
                        Customer browser                                  Merchant / Admin browser
                              │                                                      │
        (shop on the merchant's site)          (pay)                                 │
                              │                  ▼                                   ▼
┌──────────────────────────┐  │   ┌──────────────────────────────────────────────────────────────┐
│ Merchant (e.g. GalaxyHub)│  │   │ payflow-web  (Next.js :3100)                                  │
│ - own web + backend      │  │   │   /checkout/[token]   /dashboard/*   /admin/*   /docs         │
│ - holds sk_test_ key     │  │   └───────────────────────────────┬──────────────────────────────┘
└────────────┬─────────────┘  │                                   │ same-origin /api/* rewrite
             │ REST + sk_test_ key                                ▼
             └──────────────────────────────►┌──────────────────────────────────────────────────┐
             ◄──── signed webhooks ──────────│ payflow-gateway (Spring Boot :8100)              │
                                             │ API-key + JWT auth · roles · CSRF · rate limits  │
                                             │ CORS · security headers · routing · request ids  │
                                             └───┬─────────┬─────────┬─────────┬─────────┬──────┘
                                                 ▼         ▼         ▼         ▼         ▼
                                            merchant   payment    ledger   analytics   fraud
                                             :8101      :8102      :8103     :8104      :8105
                                            (Java)     (Java)     (Java)   (Python)   (Python)
                                                 │         │  sync    ▲         ▲         │
                                                 │         ├─────────────────────────────►│ risk assessment
                                                 │         │ outbox   │         │         ▼
                                                 │         └──────────┴─────────┘   Azure OpenAI / OpenAI
                                                 ▼                                      (optional)
                                        PostgreSQL 17 – database "payflow"
                                        schemas: merchant | payment | ledger | analytics | fraud
                                        (one schema + one login role per service)
```

## 2. Components

| Component | Tech | Port | Owns | Responsibility |
|---|---|---|---|---|
| payflow-web | Next.js 16, TypeScript, Tailwind | 3100 | – | Marketing site, developer docs, **hosted checkout**, **merchant dashboard**, **admin portal** (one app, three areas, role-checked server-side) |
| gateway | Spring Boot 4 (WebMVC) | 8100 | – | The only public entry point. Authenticates secret API keys and portal JWTs, enforces roles, CSRF header for cookie sessions, rate limits, CORS, security headers, routes to services, adds trusted identity headers + internal token |
| merchant-service | Spring Boot 4, JPA, Flyway | 8101 | `merchant` | Merchant onboarding & lifecycle, portal users & login (JWT), simulated e-mail verification, API keys, webhook endpoints, admin merchant management, audit log |
| payment-service | Spring Boot 4, JPA, Flyway | 8102 | `payment` | Payments API (idempotent), state machine, hosted-checkout sessions, simulated processor (UPI/Card/Net banking), fraud call with fail-safe, expiry & pending reconciliation, **transactional outbox** → ledger, analytics, merchant webhooks |
| ledger-service | Spring Boot 4, JPA, Flyway | 8103 | `ledger` | Double-entry ledger: merchant available/held balances, fraud holds/releases/reversals, simulated instant payouts, trial balance |
| fraud-service | FastAPI, SQLAlchemy, Alembic | 8105 | `fraud` | Rules + risk scoring + deterministic policy; pluggable AI provider (`rules`, `mock`, `openai`, `azure_openai`); assessment audit; admin review queue |
| analytics-service | FastAPI, SQLAlchemy, Alembic | 8104 | `analytics` | Read model built from payment events; KPIs, revenue series, status & fraud stats, CSV export |

## 3. How components talk

| From → To | Style | Why |
|---|---|---|
| Merchant backend → gateway | REST, `Authorization: Bearer sk_test_…`, `Idempotency-Key` | Server-to-server; the secret key never reaches a browser |
| Browser → gateway | REST via Next.js same-origin rewrite, `pf_session` HttpOnly cookie + `X-Requested-With` header | No CORS/cookie headaches; CSRF protection |
| Gateway → services | REST + trusted `X-PF-*` headers + `X-Internal-Token` | Services trust identity only when the internal token matches |
| payment → fraud | **synchronous** REST, 10 s timeout (`FRAUD_TIMEOUT_SECONDS`; the AI call itself is capped at 5 s) | A decision is needed before the payment proceeds |
| payment → merchant | synchronous REST (cached 60 s) | Merchant name, allowed redirect origins, webhook endpoints |
| payment → ledger / analytics / merchant webhooks | **asynchronous via transactional outbox** | Status change and "message to send" are written in the same DB transaction, a relay delivers them with retries; receivers are idempotent → exactly-once *effect* without a message broker |
| fraud → ledger, payment | REST (admin review) | Approving/rejecting a held payment releases or reverses the funds |

No message broker is needed locally. In Stage II/III the outbox relay can publish to Azure Service Bus
without touching business logic.

## 4. Payment lifecycle

```
 CREATED ─► REQUIRES_PAYMENT_METHOD ──confirm──► PROCESSING ──► SUCCEEDED
                 │                                   │ ├──────► FAILED      (declined, or fraud BLOCK)
                 └─ cancel / expired ─► CANCELLED ◄──┘ └──────► PENDING ──reconciler──► SUCCEEDED | FAILED
```

1. Merchant backend creates a payment (`POST /api/v1/payments`, idempotent) and gets a `checkout_url`.
2. Customer is redirected to PayFlow's hosted checkout (opaque `cs_test_…` token, not the guessable payment id).
3. Customer chooses UPI / Card / Net banking (test data only – real card numbers are rejected, CVC never stored).
4. payment-service asks fraud-service for a risk assessment (rules → score → optional AI → policy).
   `BLOCK` → FAILED. `REVIEW` → payment proceeds but the money is **held**. `ALLOW` → normal.
5. The simulated processor returns success / failure / pending / timeout / cancelled.
6. In the same DB transaction: status + history + outbox rows. The relay credits the ledger, updates
   analytics and sends signed webhooks to the merchant.
7. The checkout shows "Payment successful" and redirects the customer back to the merchant's `return_url`.
   The merchant **never trusts the redirect**: it asks PayFlow for the payment status server-side.

## 5. Fraud detection and AI

```
features (derived, no PII) ─► rules_provider (deterministic, always) ─► risk_scoring ─► AI provider (optional) ─► policy.py ─► decision
```
* Rules: amount limits, velocity, repeated failures, unusual amount vs history, new customer + high value, odd hour.
* AI provider (official `openai` SDK, structured outputs): returns risk score, level, reason codes, explanation.
  It can **only raise** the risk; it can never produce a BLOCK on its own.
* `policy.py` is the only place a decision is made, and it is deterministic code.
* Fail-safe: AI error/timeout → `AI_UNAVAILABLE` recorded, high amounts forced to REVIEW. fraud-service down →
  payment-service uses REVIEW (+ funds held). Nothing is silently approved.
* Azure AI Foundry later = one more provider class; payment-service does not change.

## 6. Ledger (double entry, no fees)

| Event | Debit | Credit |
|---|---|---|
| Payment succeeded (ALLOW) | CUSTOMER_FUNDS_CLEARING | MERCHANT_AVAILABLE |
| Payment succeeded (REVIEW) | CUSTOMER_FUNDS_CLEARING | MERCHANT_HELD |
| Admin approves review | MERCHANT_HELD | MERCHANT_AVAILABLE |
| Admin rejects review | MERCHANT_HELD | REFUND_CLEARING |
| Payout (instant settlement) | MERCHANT_AVAILABLE | PAYOUT_CLEARING |

Every journal entry balances (debits = credits). `UNIQUE(source_type, source_id, entry_type)` guarantees a
payment is credited **exactly once** even if the outbox delivers the event twice.

## 7. Multi-tenancy

* The merchant id comes from the authenticated key or JWT at the gateway – never from the request body.
* Every query in every service is filtered by that merchant id; another merchant's resource returns 404.
* Database isolation: each service has its own schema and login role and cannot read other schemas.

## 8. Observability hooks (ready for Stage III SRE work)

* Health: `/actuator/health` (Java), `/health` (Python). Metrics: `/actuator/prometheus`, `/metrics`.
* Every request has an `X-Request-Id` (generated at the edge, propagated, logged).
* Structured, one-line access logs per request; secrets are never logged.

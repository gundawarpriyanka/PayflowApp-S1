# PayFlow – Payments infrastructure for every business

PayFlow is a **Stripe-inspired payments SaaS platform** built as an end-to-end **DevSecOps classroom project**.
Any business can sign up, get API keys, send its customers to PayFlow's hosted checkout, have every payment
screened by **rules + AI fraud detection**, and watch the money land in a **double-entry ledger**.

Its first customer is **GalaxyHub**, an online Samsung Galaxy phone store that lives in a **separate
repository** and integrates with PayFlow exactly like a real company integrates with Stripe.

| Repository | Company | What it is |
|---|---|---|
| `payflow` (this repo) | PayFlow | Payment gateway: API gateway, 5 backend services, web app (checkout, merchant dashboard, admin portal) |
| `GalaxyHub` | GalaxyHub | Online phone store (Next.js + Spring Boot) that takes payments through PayFlow |

> **Stage I (this release): everything runs locally on Windows** – no Docker, no cloud account needed.
> Later stages add Docker, Terraform on Azure, Azure DevOps pipelines with security scanning, Helm + Argo CD
> and SRE tooling (Prometheus, Grafana, Datadog, Dynatrace, AIOps). See [docs/DEPLOYMENT-GUIDE.md](docs/DEPLOYMENT-GUIDE.md).

---

## Contents
1. [What you will see in the demo](#1-what-you-will-see-in-the-demo)
2. [Architecture](#2-architecture)
3. [Technology stack](#3-technology-stack)
4. [Repository structure](#4-repository-structure)
5. [Prerequisites](#5-prerequisites)
6. [Installation – step by step](#6-installation--step-by-step)
7. [Application URLs and demo accounts](#7-application-urls-and-demo-accounts)
8. [End-to-end demo walkthrough](#8-end-to-end-demo-walkthrough)
9. [Payment test scenarios](#9-payment-test-scenarios)
10. [Fraud detection scenarios](#10-fraud-detection-scenarios)
11. [Using the PayFlow API directly](#11-using-the-payflow-api-directly)
12. [OpenAI / Azure OpenAI configuration](#12-openai--azure-openai-configuration)
13. [Automated tests](#13-automated-tests)
14. [Environment variables](#14-environment-variables)
15. [Database](#15-database)
16. [Troubleshooting](#16-troubleshooting)
17. [Known limitations](#17-known-limitations)
18. [Further documentation](#18-further-documentation)

---

## 1. What you will see in the demo

1. **PayFlow onboards a business** – GalaxyHub registers, verifies its e-mail (simulated), receives a
   publishable key (`pk_test_…`) and a secret key (`sk_test_…`, shown once) and registers a webhook.
2. **A customer shops on GalaxyHub** – browses Galaxy S / Z phones, adds to cart, checks out.
3. **GalaxyHub's server creates a PayFlow payment** with its secret key and an idempotency key, and redirects
   the customer to **PayFlow's hosted checkout**.
4. **The customer pays** with UPI, card or net banking (test values only). PayFlow runs **fraud detection**
   (deterministic rules + optional OpenAI/Azure OpenAI) and a **simulated payment processor**.
5. **"Payment successful"** is shown and the customer is **automatically redirected** back to GalaxyHub,
   which **asks PayFlow server-side** for the real status and shows **"Order confirmed"**.
6. Behind the scenes a **transactional outbox** credits the merchant's **ledger exactly once**, updates
   **analytics** and sends a **signed webhook** to GalaxyHub.
7. **Merchant dashboard** – volume, success rate, balances, charts, payments, transactions, CSV export,
   API keys, webhooks, payouts.
8. **Admin portal** – merchants (activate/suspend), all payments, **fraud review queue** (approve → money
   released, reject → reversed), AI risk analytics, ledger trial balance, audit logs.

---

## 2. Architecture

```
  GalaxyHub (separate company)                        PayFlow (this repository)
 ┌────────────────────────────┐            ┌────────────────────────────────────────────────────┐
 │ galaxyhub-web  :3000       │  redirect  │ payflow-web :3100  (Next.js)                       │
 │ galaxyhub-api  :8080 ──────┼──────────► │   /checkout/*   /dashboard/*   /admin/*   /docs    │
 │   holds sk_test_ key       │            └──────────────────────┬─────────────────────────────┘
 └─────────────┬──────────────┘                                   │ /api/* (same origin)
               │ REST + secret key + Idempotency-Key              ▼
               └──────────────────────────────────►  gateway :8100  (auth, roles, CSRF, rate limits,
               ◄─────── signed webhooks ───────────    CORS, security headers, routing, request ids)
                                                        │      │       │        │         │
                                                        ▼      ▼       ▼        ▼         ▼
                                                   merchant payment  ledger  analytics  fraud
                                                    :8101    :8102   :8103    :8104     :8105
                                                    Java     Java    Java     Python    Python ──► Azure OpenAI /
                                                        │      │ outbox ▲        ▲                OpenAI (optional)
                                                        │      └────────┴────────┘
                                                        ▼
                                          PostgreSQL 17 – database "payflow"
                                          one schema + one login role per service
```

* **Database-per-service isolation**: each service owns one schema and connects with its own role – it
  physically cannot read another service's tables.
* **Synchronous REST** where an answer is needed now (payment → fraud), **transactional outbox** where it
  must happen reliably (payment → ledger, analytics, webhooks). No message broker is needed locally.
* **Zero-trust between components**: services accept requests only with the gateway's internal token; the
  gateway strips any identity headers a client tries to send.

Full details: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

### Payment lifecycle

```
 CREATED ─► REQUIRES_PAYMENT_METHOD ──confirm──► PROCESSING ──► SUCCEEDED
                 │                                   ├────────► FAILED     (declined or fraud BLOCK)
                 └── cancel / expired ──► CANCELLED ◄┤
                                                     └────────► PENDING ──(reconciler)──► SUCCEEDED | FAILED
```

---

## 3. Technology stack

| Layer | Technology |
|---|---|
| Web | Next.js 16 (App Router), React 19, TypeScript, Tailwind CSS 4, Recharts, lucide-react |
| Java services | Java 21, Spring Boot 4.0, Spring Data JPA, Flyway, Actuator + Micrometer Prometheus |
| Python services | Python 3.12, FastAPI, Pydantic 2, SQLAlchemy 2, Alembic, prometheus-client |
| AI | Official `openai` Python SDK with structured outputs – OpenAI or **Azure OpenAI** |
| Database | PostgreSQL 17 |
| Tests | JUnit 5 + MockMvc, pytest, Vitest, Playwright (end-to-end, in the GalaxyHub repo) |
| Future stages | Docker, Azure (AKS, ACR, PostgreSQL Flexible Server, Key Vault), Terraform, Azure DevOps, Helm, Argo CD |

---

## 4. Repository structure

```
payflow/
├─ services/                    Maven multi-module build (Java)
│  ├─ payflow-common/           shared: problem+json errors, request ids, internal-token filter
│  ├─ gateway/                  :8100  the only public entry point
│  ├─ merchant-service/         :8101  merchants, users, login, API keys, webhooks, audit log
│  ├─ payment-service/          :8102  payments, checkout, state machine, outbox, simulated processor
│  └─ ledger-service/           :8103  double-entry ledger, balances, holds, payouts
├─ fraud-service/               :8105  FastAPI – rules, scoring, policy, AI providers
├─ analytics-service/           :8104  FastAPI – KPIs, charts, CSV export
├─ web/                         :3100  Next.js – landing, docs, checkout, merchant dashboard, admin
├─ database/setup-database.ps1  creates databases, schemas and roles
├─ scripts/
│  ├─ init-env.ps1              generates .env with random local secrets
│  ├─ start-all.ps1 / stop-all.ps1
│  ├─ seed-demo.ps1             onboards GalaxyHub as a merchant and writes its keys
│  └─ test-all.ps1              runs every automated test suite
├─ docs/                        architecture, API, database, security, guides
├─ .env.example                 template (real .env is gitignored)
└─ README.md
```

---

## 5. Prerequisites

Windows 10/11 with **PowerShell**. Install these once (versions used to build and test this project):

| Tool | Version | Install (PowerShell) | Check |
|---|---|---|---|
| Git | 2.4x+ | `winget install -e --id Git.Git` | `git --version` |
| Java JDK | **21** (Temurin) | `winget install -e --id EclipseAdoptium.Temurin.21.JDK` | `java -version` |
| Maven | 3.9.x | download from maven.apache.org, add `bin` to PATH | `mvn -v` |
| Node.js | **24 LTS** | `winget install -e --id OpenJS.NodeJS.LTS` | `node -v` |
| Python | **3.12** | `winget install -e --id Python.Python.3.12` | `py -3.12 --version` |
| PostgreSQL | **17** | see below | `Get-Service postgresql*` |

**PostgreSQL 17** (needs an administrator prompt – click *Yes*). This sets the local superuser password to
`postgres` (local demo only):

```powershell
winget install -e --id PostgreSQL.PostgreSQL.17 --accept-package-agreements --accept-source-agreements --override "--mode unattended --superpassword postgres --serverport 5432"
```

Hardware: 16 GB RAM recommended (9 processes run at once), ~3 GB free disk for dependencies.

> Tip: use a short path without spaces, e.g. `C:\Projects\july`. Long paths can break `node_modules` on Windows.
> Also run once: `git config --global core.longpaths true`

---

## 6. Installation – step by step

All commands are PowerShell. If script execution is blocked, run once:
`Set-ExecutionPolicy -Scope CurrentUser RemoteSigned`

### 6.1 Clone both repositories side by side

```powershell
mkdir C:\Projects\july -Force; cd C:\Projects\july
git clone https://dev.azure.com/bharathreddy3297/NetFlix/_git/payflow payflow
git clone https://dev.azure.com/bharathreddy3297/NetFlix/_git/GalaxyHub galaxyhub
```

The scripts expect the two folders next to each other (`C:\Projects\july\payflow` and `C:\Projects\july\galaxyhub`).

### 6.2 Create the databases

```powershell
cd C:\Projects\july\payflow
.\database\setup-database.ps1 -PostgresPassword postgres
cd ..\galaxyhub
.\database\setup-database.ps1 -PostgresPassword postgres
```

This creates `payflow` + `payflow_test` (schemas `merchant`, `payment`, `ledger`, `fraud`, `analytics`, one
role each) and `galaxyhub` + `galaxyhub_test` (schema `shop`). **Tables are created automatically** by each
service's migrations (Flyway / Alembic) when it starts. Add `-Reset` to drop and recreate everything.

### 6.3 Generate local configuration (secrets are random per machine)

```powershell
cd C:\Projects\july\payflow
.\scripts\init-env.ps1              # creates payflow\.env  (FRAUD_PROVIDER=mock – works offline)
cd ..\galaxyhub
.\scripts\init-env.ps1              # creates galaxyhub\.env
```

To use real AI for fraud detection see [section 12](#12-openai--azure-openai-configuration).

### 6.4 Start PayFlow

```powershell
cd C:\Projects\july\payflow
.\scripts\start-all.ps1
```

The first run downloads Maven/npm/pip dependencies and builds everything (5–10 minutes). Each component
opens in its **own PowerShell window** so you can watch its logs; the script waits until each one is healthy:

```
merchant-service   healthy
ledger-service     healthy
fraud-service      healthy
analytics-service  healthy
payment-service    healthy
gateway            healthy
web                healthy
```

Useful switches: `-Background` (hidden windows, logs in `payflow\logs\`), `-Rebuild` (force rebuild after
code changes), `-SkipWeb`, `-Only gateway,payment-service`.

### 6.5 Onboard GalaxyHub as a PayFlow merchant

```powershell
cd C:\Projects\july\payflow
.\scripts\seed-demo.ps1
```

This does what a business would do in the dashboard – register, verify e-mail, create a secret key, register
a webhook – using only public PayFlow APIs, then writes `PAYFLOW_SECRET_KEY` and `PAYFLOW_WEBHOOK_SECRET` into
`galaxyhub\.env` (secrets are never printed in full). Expected output ends with:

```
GalaxyHub is onboarded to PayFlow.
  Merchant id        : MER-XXXXXXXX
  Publishable key    : pk_test_...
  Secret key         : sk_test_...XXXX  (saved to galaxyhub .env only)
  Webhook secret     : whsec_Xx...XXXX  (saved to galaxyhub .env only)
  Merchant login     : merchant@galaxyhub.local / Merchant@12345  (http://localhost:3100/login)
```

Running it again is safe: it rotates the secret key (old one revoked) and re-creates the webhook.

### 6.6 Start GalaxyHub

```powershell
cd C:\Projects\july\galaxyhub
.\scripts\start-all.ps1
```

If GalaxyHub was already running before 6.5, restart it so it reads the new key:
`.\scripts\stop-all.ps1; .\scripts\start-all.ps1`

### 6.7 Stop everything

```powershell
cd C:\Projects\july\galaxyhub; .\scripts\stop-all.ps1
cd C:\Projects\july\payflow;   .\scripts\stop-all.ps1
```

`stop-all.ps1` stops only the processes that `start-all.ps1` started (PIDs in `.run\pids.json`). If you
closed windows by hand and a port is still busy, `.\scripts\stop-all.ps1 -ByPort` frees the PayFlow ports.

---

## 7. Application URLs and demo accounts

| What | URL |
|---|---|
| **GalaxyHub store** | http://localhost:3000 |
| PayFlow website + developer docs | http://localhost:3100 , http://localhost:3100/docs |
| PayFlow merchant dashboard | http://localhost:3100/dashboard |
| PayFlow admin portal | http://localhost:3100/admin |
| PayFlow hosted checkout | `http://localhost:3100/checkout/cs_test_…` (created per payment) |
| PayFlow API gateway | http://localhost:8100 |
| Service health | `http://localhost:810X/actuator/health` (Java), `http://localhost:8104/health`, `http://localhost:8105/health` |
| Prometheus metrics | `/actuator/prometheus` (Java), `/metrics` (Python) |
| API docs (OpenAPI) | Java: e.g. http://localhost:8101/v3/api-docs ; FastAPI: http://localhost:8105/docs , http://localhost:8104/docs |

| Account | Login | Where |
|---|---|---|
| PayFlow administrator | `admin@payflow.local` / `Admin@12345` | http://localhost:3100/login |
| GalaxyHub merchant | `merchant@galaxyhub.local` / `Merchant@12345` | http://localhost:3100/login |
| Customer | register your own on the store | http://localhost:3000/register |

All passwords above are **local demo defaults** – change them for anything shared
(`ADMIN_BOOTSTRAP_PASSWORD` in `.env`, `-MerchantPassword` on `seed-demo.ps1`).

---

## 8. End-to-end demo walkthrough

1. Open **http://localhost:3000** – GalaxyHub home page with the Galaxy S26 Ultra hero.
2. **Register** a customer (top-right) – any name/e-mail, password with letters + digits.
3. Open a phone (e.g. *Galaxy S26*), pick a colour and storage, **Add to cart**.
4. Open the cart → **Checkout** → fill the delivery address → **Pay securely with PayFlow**.
5. You are now on **PayFlow's hosted checkout** (`localhost:3100/checkout/cs_test_…`): merchant name,
   order reference and amount are shown. Choose **UPI** and enter `success@payflow` → **Pay**.
6. **"Payment successful"** appears, then after 3 seconds you are redirected to GalaxyHub →
   **"Order confirmed"**. (GalaxyHub ignores the redirect's query string and asks PayFlow for the real status.)
7. Log in to **http://localhost:3100/login** as the **merchant** → dashboard shows the volume, success rate,
   available balance, charts and the new payment. Open the payment to see its **fraud panel** and **status timeline**.
   Try **Export CSV**, **Balance → Pay out**, **Developers** (keys, webhooks).
8. Log in as the **admin** (use a private browser window or sign out first) → overview, merchants, payments,
   **Fraud review**, **Ledger** (trial balance ✓) and **Audit logs**.

---

## 9. Payment test scenarios

Only test data is accepted – **real card numbers are rejected** and no card number/CVC is ever stored
(only the last 4 digits).

| Method | Test value | Result |
|---|---|---|
| UPI | `success@payflow` (or any other `name@bank`) | **SUCCEEDED** → order confirmed |
| UPI | `failure@payflow` | **FAILED** (`PAYMENT_DECLINED`) → GalaxyHub offers *Try payment again* |
| UPI | `pending@payflow` | **PENDING** → after ~30 s the reconciler settles it as SUCCEEDED; GalaxyHub's result page polls and then shows *Order confirmed* |
| UPI | `timeout@payflow` | **PENDING** → after ~30 s resolved as FAILED (`PROCESSOR_TIMEOUT`) |
| Card | `4242 4242 4242 4242`, any future expiry, any CVC | **SUCCEEDED** |
| Card | `4000 0000 0000 0002` | **FAILED** (card declined) |
| Card | `4000 0000 0000 0259` | **PENDING** → SUCCEEDED |
| Card | `4000 0000 0000 0119` | **PENDING** → FAILED (timeout) |
| Card | any other number, e.g. `5555 5555 5555 4444` | rejected: "Use a PayFlow test card" |
| Net banking | `HDFC`, `ICICI`, `SBIN`, `AXIS`, `KKBK` | outcome from the **Test outcome** selector (default success) |
| Any | **Test outcome** selector on the checkout page | forces SUCCESS / FAILURE / PENDING / TIMEOUT / CANCELLED |
| – | **Cancel and return to GalaxyHub** link | **CANCELLED** → GalaxyHub shows *Payment cancelled* + retry |
| – | leave the checkout open > 15 minutes | payment expires → **CANCELLED** (`EXPIRED`) |

Retrying a failed or cancelled order creates a **new** PayFlow payment for the same order
(`Idempotency-Key: <orderId>-<attempt>`), and PayFlow guarantees at most one *succeeded* payment per order.

---

## 10. Fraud detection scenarios

Every payment is assessed by the fraud service **before** the processor is called:

```
derived features (no personal data) → rules (always) → risk score → AI provider (optional) → policy.py → ALLOW | REVIEW | BLOCK
```

| Rule | Condition (amounts in ₹) | Effect |
|---|---|---|
| `AMOUNT_LIMIT_EXCEEDED` | amount > 5,00,000 | **hard BLOCK** |
| `HIGH_AMOUNT` | amount > 2,00,000 | +40 |
| `HIGH_VELOCITY` | ≥ 3 attempts by the customer in the last hour (≥ 6 → hard BLOCK) | +25 |
| `REPEATED_FAILURES` | ≥ 2 failed payments in 24 h (≥ 5 → hard BLOCK) | +25 |
| `UNUSUAL_AMOUNT` | > 3 × the customer's average successful amount | +20 |
| `NEW_CUSTOMER_HIGH_VALUE` | first purchase and amount > 1,50,000 | +15 |
| `ODD_HOUR` | 00:00–04:59 IST | +10 |

Policy (deterministic code, the **only** place a decision is made): score < 40 → **ALLOW**; ≥ 40 → **REVIEW**
(payment succeeds, money is **held**); hard-block rule → **BLOCK** (payment fails). The AI can only *raise* the
score and can never block on its own. If the AI is unavailable the reason `AI_UNAVAILABLE` is recorded and
amounts above ₹2,00,000 go to REVIEW; if the whole fraud service is down, payments go to REVIEW with funds held.
**Nothing is silently approved.**

Try it on GalaxyHub with a **new customer**:

| Cart | Total | Expected (verified) |
|---|---|---|
| 1 × Galaxy S26 Ultra 256GB | ₹1,29,999 | **ALLOW** → available balance |
| 2 × Galaxy Z Fold7 1TB | ₹4,21,998 | **REVIEW** (`HIGH_AMOUNT`, `NEW_CUSTOMER_HIGH_VALUE`, score 60) → order confirmed, funds **held** |
| 3 × Galaxy Z Fold7 1TB | ₹6,32,997 | **BLOCK** (`AMOUNT_LIMIT_EXCEEDED`) → payment failed `FRAUD_BLOCKED` |
| several failed attempts (`failure@payflow`) then a new attempt | – | `REPEATED_FAILURES` / `HIGH_VELOCITY` raise the score |

Then, as **admin → Fraud review**, **Approve** the held payment (money moves *held → available* in the
ledger) or **Reject** it (money is reversed to a refund clearing account). Check the merchant's
**Balance** page before and after.

---

## 11. Using the PayFlow API directly

Every merchant integrates the same way GalaxyHub does. Example in PowerShell (use **your** secret key from
*Dashboard → Developers*; never put a secret key in browser code):

```powershell
$sk = "sk_test_..."   # your secret key
$headers = @{ Authorization = "Bearer $sk"; "Idempotency-Key" = "ORDER-1001-1" }
$body = @{
  order_id = "ORDER-1001"; amount = 13999900; currency = "INR"; customer_id = "CUST-1"
  description = "Demo order"; return_url = "http://localhost:3000/thanks"; cancel_url = "http://localhost:3000/cart"
} | ConvertTo-Json
$payment = Invoke-RestMethod -Method Post http://localhost:8100/api/v1/payments -Headers $headers -ContentType application/json -Body $body
$payment | Format-List payment_id, status, amount, checkout_url
Start-Process $payment.checkout_url      # opens the hosted checkout
Invoke-RestMethod http://localhost:8100/api/v1/payments/$($payment.payment_id) -Headers @{ Authorization = "Bearer $sk" }
```

* `amount` is in **paise** (integer minor units): ₹1,39,999 = `13999900`. No floating point anywhere.
* Sending the same `Idempotency-Key` with the same body returns the same payment; with a different body → `422 idempotency_key_reuse`.
* `return_url` / `cancel_url` must be on the merchant's allowed redirect origins (*Dashboard → Settings*).
* Webhooks are signed: `PayFlow-Signature: t=<unix>,v1=<HMAC-SHA256(secret, "<t>.<body>")>`.

Full reference: [docs/API-SPECIFICATION.md](docs/API-SPECIFICATION.md) and http://localhost:3100/docs.

---

## 12. OpenAI / Azure OpenAI configuration

Fraud detection works fully offline with `FRAUD_PROVIDER=mock` (deterministic) or `rules` (no AI step).
To add a real model, choose **one** option, then restart PayFlow.

**Option A – Azure OpenAI** (create the resource once; needs `az login`):

```powershell
$rg = "rg-payflow-ai-dev"; $loc = "eastus2"; $name = "payflow-aoai-$(Get-Random -Minimum 10000 -Maximum 99999)"
az group create -n $rg -l $loc -o none
az cognitiveservices account create -n $name -g $rg -l $loc --kind OpenAI --sku S0 --custom-domain $name --yes -o none
az cognitiveservices account deployment create -n $name -g $rg --deployment-name fraud-gpt-5-4-mini `
  --model-name gpt-5.4-mini --model-version 2026-03-17 --model-format OpenAI --sku-name GlobalStandard --sku-capacity 20 -o none
# write the three values into a file OUTSIDE the repository
New-Item -ItemType Directory -Force C:\Projects\july\.secrets | Out-Null
@"
AZURE_OPENAI_ENDPOINT=https://$name.openai.azure.com/
AZURE_OPENAI_API_KEY=$(az cognitiveservices account keys list -n $name -g $rg --query key1 -o tsv)
AZURE_OPENAI_DEPLOYMENT=fraud-gpt-5-4-mini
"@ | Set-Content C:\Projects\july\.secrets\azure-openai.env
```

Then switch the fraud service to Azure OpenAI **without regenerating the other secrets** – edit
`payflow\.env` and set:

```
FRAUD_PROVIDER=azure_openai
AZURE_OPENAI_ENDPOINT=https://<name>.openai.azure.com/
AZURE_OPENAI_API_KEY=<key1>
AZURE_OPENAI_DEPLOYMENT=fraud-gpt-5-4-mini
```

(On a fresh machine you can instead generate the whole file:
`.\scripts\init-env.ps1 -AzureOpenAIEnvFile C:\Projects\july\.secrets\azure-openai.env -Force` – note that
`-Force` regenerates **all** PayFlow secrets, so afterwards re-run `seed-demo.ps1` and restart GalaxyHub.)

**Option B – OpenAI API key** (platform.openai.com): set `FRAUD_PROVIDER=openai`, `OPENAI_API_KEY=sk-...`
and `OPENAI_MODEL=gpt-5.4-mini` in `payflow\.env`.

Restart only the fraud service: close its window (or `.\scripts\stop-all.ps1`) and start again. Check the AI
connection on its own:

```powershell
cd C:\Projects\july\payflow\fraud-service
.\.venv\Scripts\python scripts\ai_smoke_test.py
```

What the AI receives: only derived numbers (amount, payment method, hour bucket, attempt/failure counts,
average amount, rule hits). **Never** names, e-mails, phone numbers, customer ids, card data or keys. Output is
a **structured** JSON object (risk score, level, reason codes, explanation) validated with Pydantic; each
assessment records provider, model, prompt version, latency and AI status. *Admin → Fraud review → AI analytics*
shows these figures. Cost: a few hundred tokens per payment.

To delete the Azure resource after the course: `az group delete -n rg-payflow-ai-dev --yes`

---

## 13. Automated tests

```powershell
cd C:\Projects\july\payflow
.\scripts\test-all.ps1
```

| Suite | What it covers | Result (Stage I run, 15 Dec 2026) |
|---|---|---|
| Java (`mvn verify`) | gateway routing/auth/CSRF/rate limits; merchant onboarding, keys, webhooks, admin; payment state machine (all 49 transitions), idempotency, merchant isolation, test cards, fraud fail-safe, outbox & webhooks; ledger exactly-once credit (incl. concurrent duplicates), holds, payouts, trial balance | PASS – gateway 17, merchant 13, payment 25, ledger 11 tests |
| fraud-service (pytest) | every rule at its boundaries, scoring, policy table, providers with mocked SDK, API, review flow, evaluation on a labelled synthetic dataset (precision 0.87 / recall 0.87) | 75 passed |
| analytics-service (pytest) | idempotent events, out-of-order events, merchant isolation, IST bucketing, CSV | 26 passed |
| web (eslint + Vitest) | formatters, API error parsing, open-redirect guard, checkout rules & auto-redirect | lint clean, 35 passed |

Integration tests use the `payflow_test` database and never read `.env` secrets. The **end-to-end browser
tests** (customer purchase across both companies, merchant and admin portals) live in the GalaxyHub repo:
`cd C:\Projects\july\galaxyhub; .\scripts\test-all.ps1 -E2E` (6 Playwright tests, all passing).

---

## 14. Environment variables

`payflow\.env` (generated by `scripts\init-env.ps1`, gitignored, read by **all** PayFlow services):

| Variable | Purpose |
|---|---|
| `PAYFLOW_INTERNAL_TOKEN` | Shared token the gateway adds; services reject requests without it |
| `PAYFLOW_JWT_SECRET` | Signs portal session tokens (merchant/admin) |
| `PAYFLOW_API_KEY_PEPPER` | HMAC pepper for stored secret-key hashes |
| `PAYFLOW_DATA_KEY` | AES-256-GCM key encrypting webhook signing secrets at rest |
| `PAYFLOW_DEV_MODE` | `true` shows the simulated e-mail verification link |
| `PAYFLOW_CHECKOUT_BASE_URL` | Base of `checkout_url` (`http://localhost:3100`) |
| `PAYMENT_EXPIRY_MINUTES` / `PENDING_RESOLVE_SECONDS` | Checkout expiry (15) / simulated pending settlement (30) |
| `FRAUD_TIMEOUT_SECONDS` | How long payment-service waits for the fraud service (10) |
| `ADMIN_BOOTSTRAP_EMAIL` / `ADMIN_BOOTSTRAP_PASSWORD` | First admin, created if none exists |
| `PAYFLOW_DB_HOST` / `_PORT` / `_NAME` | PostgreSQL location (service passwords default to `pf_<service>_dev`) |
| `FRAUD_PROVIDER` | `rules`, `mock`, `openai` or `azure_openai` |
| `AI_TIMEOUT_SECONDS` | Timeout for one AI call (5) |
| `OPENAI_API_KEY`, `OPENAI_MODEL` | OpenAI provider |
| `AZURE_OPENAI_ENDPOINT`, `AZURE_OPENAI_API_KEY`, `AZURE_OPENAI_DEPLOYMENT` | Azure OpenAI provider |

Optional overrides (defaults shown): `MERCHANT_SERVICE_URL=http://localhost:8101`, `PAYMENT_SERVICE_URL`,
`LEDGER_SERVICE_URL`, `ANALYTICS_SERVICE_URL`, `FRAUD_SERVICE_URL`, `GATEWAY_RATE_LIMIT_PER_MINUTE=300`,
`GATEWAY_AUTH_RATE_LIMIT_PER_MINUTE=30`, `DB_PASSWORD` / `DATABASE_URL` per service.

---

## 15. Database

| Database | Schemas (owner role) | Used by |
|---|---|---|
| `payflow` | `merchant` (pf_merchant), `payment` (pf_payment), `ledger` (pf_ledger), `fraud` (pf_fraud), `analytics` (pf_analytics) | running services |
| `payflow_test` | same | automated tests |

Inspect data with psql (local passwords are `pf_<service>_dev`):

```powershell
$env:PGPASSWORD = "pf_payment_dev"
& "C:\Program Files\PostgreSQL\17\bin\psql.exe" -h localhost -U pf_payment -d payflow -c "select payment_id, status, amount, fraud_decision from payments order by created_at desc limit 5;"
$env:PGPASSWORD = "pf_ledger_dev"
& "C:\Program Files\PostgreSQL\17\bin\psql.exe" -h localhost -U pf_ledger -d payflow -c "select entry_type, source_id, amount from journal_entries order by created_at desc limit 5;"
```

Migrations run automatically at service start (Flyway for Java in `src/main/resources/db/migration`, Alembic
for Python in `alembic/versions`). Reset all data: stop everything, then
`.\database\setup-database.ps1 -Reset` and start again (then re-run `seed-demo.ps1`).

---

## 16. Troubleshooting

| Symptom | Fix |
|---|---|
| `running scripts is disabled on this system` | `Set-ExecutionPolicy -Scope CurrentUser RemoteSigned` |
| `psql.exe not found` | PostgreSQL not installed – see Prerequisites; the scripts look in `C:\Program Files\PostgreSQL\*\bin` |
| `password authentication failed for user "postgres"` | pass your real password: `.\database\setup-database.ps1 -PostgresPassword <yours>` |
| A component "did not become healthy" | look at its window (or `logs\<name>.log` with `-Background`). Usual causes: database not set up, port in use |
| `port … already in use – skipping` | it is already running, or another app uses the port: `Get-NetTCPConnection -LocalPort 8100 -State Listen` |
| `seed-demo.ps1`: gateway not reachable | start PayFlow first (`.\scripts\start-all.ps1`) |
| GalaxyHub checkout: "Payments are not configured yet" | run `payflow\scripts\seed-demo.ps1`, then restart GalaxyHub |
| GalaxyHub checkout: 401 / invalid API key | PayFlow `.env` was regenerated – re-run `seed-demo.ps1` and restart GalaxyHub |
| Every payment goes to REVIEW with `FRAUD_SERVICE_UNAVAILABLE` | fraud-service is down – check its window / `http://localhost:8105/health` |
| `AI_UNAVAILABLE` in fraud reasons | AI key/endpoint wrong or timeout – run `fraud-service\scripts\ai_smoke_test.py` |
| HTTP 429 `rate_limited` | gateway limits: 300 req/min per user/key, 30 logins/min per IP – wait a minute |
| Web shows "We can't reach PayFlow" | gateway (8100) is not running |
| Code changes not visible (Java) | `.\scripts\stop-all.ps1; .\scripts\start-all.ps1 -Rebuild` |
| `npm` / path too long errors | move the project to a short path (`C:\Projects\july`) and `git config --global core.longpaths true` |
| Odd characters such as `â€¢` in Windows PowerShell 5.1 output | display-only encoding issue of PS 5.1; browsers show `••••` |

---

## 17. Known limitations

Deliberate simplifications for a classroom project:

* **No real money**: simulated processor; test-mode keys only (`pk_test_`/`sk_test_`); no KYC; e-mail is simulated.
* **No processing fees, taxes, delivery charges or refunds** (the merchant receives the full amount; a rejected
  fraud review reverses held funds to a clearing account instead of a real refund).
* Payouts are an instant **simulation** (no bank transfer).
* Gateway rate limits and the API-key cache are **in memory** (per instance) – a shared store (Redis) comes with Kubernetes.
* Services authenticate each other with a **shared internal token**; Stage III replaces it with workload identity / mTLS.
* Secrets live in a local `.env`; Stage II moves them to **Azure Key Vault**.
* Integration tests need the local PostgreSQL (no Testcontainers because Stage I has no Docker).
* The labelled fraud evaluation dataset is small and synthetic – it guards against regressions, it does not
  prove real-world accuracy.

---

## 18. Further documentation

| Document | Content |
|---|---|
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | Components, communication, lifecycle, ledger, multi-tenancy |
| [docs/API-SPECIFICATION.md](docs/API-SPECIFICATION.md) | Endpoints, webhooks, errors, test values |
| [docs/SECURITY.md](docs/SECURITY.md) | Implemented controls and planned DevSecOps tooling |
| [docs/DEPLOYMENT-GUIDE.md](docs/DEPLOYMENT-GUIDE.md) | Local deployment and the Docker / Terraform / Helm / Argo CD roadmap |
| `fraud-service/README.md`, `analytics-service/README.md`, `web/README.md` | Per-component details |
| [CHANGELOG.md](CHANGELOG.md) | Release history |

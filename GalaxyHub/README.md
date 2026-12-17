# GalaxyHub – Samsung Galaxy phone store

GalaxyHub is an online store selling the latest Samsung Galaxy S and Z phones. It is the **merchant**
in a two-company DevSecOps classroom project: it takes payments through **PayFlow**, a Stripe-inspired
payments SaaS that lives in its own repository (`payflow`).

GalaxyHub integrates with PayFlow **exactly like a real business integrates with a payment provider**:
only over HTTPS/REST, with a secret API key that never leaves its server, idempotency keys, a hosted
checkout redirect and signed webhooks. It never touches PayFlow's code or database.

> GalaxyHub is a fictional teaching store – not affiliated with Samsung. Product names and prices are
> illustrative, product images are our own SVG drawings, and no real orders or payments happen.

**The complete setup of both companies (prerequisites, databases, AI configuration, demo walkthrough,
test scenarios, troubleshooting) is in the PayFlow README** – start there:
`payflow\README.md`. This file covers the GalaxyHub side.

---

## 1. Features

| Area | What it does |
|---|---|
| Catalogue | Galaxy S26 Ultra / S26+ / S26 / S25 FE, Galaxy Z Fold7 / Flip7 / Flip7 FE with colours, storage variants, prices, stock, availability; search and S/Z filters. Editable seed data: `api/src/main/resources/seed/products.json` |
| Customers | Register, login (HttpOnly session cookie), profile and delivery address, order history |
| Cart | Guest cart in the browser, merged into the server cart on login; quantities 1–5 per item; **no tax, free delivery** |
| Checkout | Server re-prices the cart from the database (client amounts are ignored), reserves stock for 20 minutes, creates order `GH-ORD-1000x`, creates a PayFlow payment and redirects to PayFlow's hosted checkout |
| Payment result | PayFlow redirects back automatically; GalaxyHub **ignores the redirect parameters** and asks PayFlow server-side for the real status: *Order confirmed*, *Confirming your payment…* (polling), *Payment failed* / *Cancelled* with **Try payment again** |
| Webhooks | `POST /api/webhooks/payflow` verifies the HMAC signature (5-minute tolerance), drops duplicates, then re-fetches the payment from PayFlow before updating the order |
| Reconciler | Every 30 s: syncs orders still waiting for payment, expires reservations and releases stock |

### Order lifecycle

```
PENDING_PAYMENT ──(PayFlow SUCCEEDED)──► PAID              (stock reservation consumed)
       │  ├─────(PayFlow FAILED)──────► PAYMENT_FAILED    (stock released, retry allowed)
       │  ├─────(PayFlow CANCELLED)───► CANCELLED         (stock released, retry allowed)
       │  └─────(reservation expired)─► EXPIRED           (stock released, retry allowed)
```

---

## 2. Architecture

```
 Browser ──► galaxyhub-web :3000 (Next.js) ──/api/* rewrite──► galaxyhub-api :8080 (Spring Boot) ──► PostgreSQL
                                                                     │                               db galaxyhub, schema shop
                      PayFlow hosted checkout ◄── redirect ──────────┤
                      (localhost:3100)                               │ POST /api/v1/payments  (Bearer sk_test_…, Idempotency-Key)
                                                                     │ GET  /api/v1/payments/{id}  (authoritative status)
                                                                     ▼
                                                           PayFlow gateway :8100
                                                                     │
                      signed webhook  POST /api/webhooks/payflow ◄───┘
```

| Component | Tech | Port |
|---|---|---|
| `web/` | Next.js 16, React 19, TypeScript, Tailwind CSS 4 | 3000 |
| `api/` | Java 21, Spring Boot 4.0, Spring Data JPA, Flyway, Actuator | 8080 |
| `e2e/` | Playwright end-to-end tests across GalaxyHub **and** PayFlow | – |
| Database | PostgreSQL 17 – databases `galaxyhub`, `galaxyhub_test`, schema `shop`, role `gh_app` | 5432 |

Security highlights: BCrypt passwords; JWT in an HttpOnly SameSite cookie; state-changing requests need
`X-Requested-With: galaxyhub-web` (CSRF protection); the PayFlow secret key exists only in the API's `.env`;
webhook signature verification with constant-time comparison; security headers on web and API.

---

## 3. Repository structure

```
galaxyhub/
├─ api/                     Spring Boot API (Maven wrapper included)
│  └─ src/main/resources/
│     ├─ db/migration/      Flyway migrations
│     └─ seed/products.json editable product catalogue (prices in paise)
├─ web/                     Next.js storefront
│  ├─ public/products/      product illustrations (SVG)
│  └─ scripts/generate-product-images.mjs   regenerate images:  npm run images
├─ e2e/                     Playwright tests (customer purchase, merchant + admin portals)
├─ database/setup-database.ps1
├─ scripts/                 init-env.ps1, start-all.ps1, stop-all.ps1, test-all.ps1
├─ .env.example             template (real .env is gitignored)
└─ README.md
```

---

## 4. Run locally (Windows PowerShell)

Prerequisites (Java 21, Maven, Node 24, PostgreSQL 17) and the PayFlow side are described in the PayFlow
README. Short version, with both repositories cloned into `C:\Projects\july`:

```powershell
# 1. database (once)
cd C:\Projects\july\galaxyhub
.\database\setup-database.ps1 -PostgresPassword postgres

# 2. local configuration (once) - creates .env with a random session secret
.\scripts\init-env.ps1

# 3. PayFlow must be running, then onboard GalaxyHub as a merchant (writes PAYFLOW_* keys into galaxyhub\.env)
cd C:\Projects\july\payflow
.\scripts\start-all.ps1
.\scripts\seed-demo.ps1

# 4. start GalaxyHub
cd C:\Projects\july\galaxyhub
.\scripts\start-all.ps1            # -Background for hidden windows (logs in .\logs), -Rebuild after code changes
```

Open **http://localhost:3000**. Stop with `.\scripts\stop-all.ps1`.

Without step 3 the store works (browse, cart, accounts) but checkout answers
*"Payments are not configured yet – run payflow\scripts\seed-demo.ps1"*.

### Environment variables (`galaxyhub\.env`)

| Variable | Purpose |
|---|---|
| `GALAXYHUB_JWT_SECRET` | Signs customer session cookies (random, generated by `init-env.ps1`) |
| `PAYFLOW_API_BASE_URL` | PayFlow gateway (`http://localhost:8100`) |
| `PAYFLOW_SECRET_KEY` | GalaxyHub's PayFlow secret key `sk_test_…` (written by `seed-demo.ps1`) |
| `PAYFLOW_WEBHOOK_SECRET` | Webhook signing secret `whsec_…` (written by `seed-demo.ps1`) |
| `GALAXYHUB_PUBLIC_URL` | Store URL used for PayFlow return/cancel URLs (`http://localhost:3000`) |

The web app reads `GALAXYHUB_API_URL` (default `http://localhost:8080`) – see `web/.env.example`.

---

## 5. API (summary)

JSON is camelCase; money is integer **paise** (₹1,29,999 = `12999900`); errors are
`{"error":{"code","message","requestId"}}`.

| Method & path | Purpose |
|---|---|
| `POST /api/auth/register`, `POST /api/auth/login`, `POST /api/auth/logout`, `GET /api/auth/me` | Customer accounts (session cookie `gh_session`) |
| `GET /api/products?q=&series=`, `GET /api/products/{slug}` | Catalogue |
| `GET /api/cart`, `POST /api/cart/items`, `PATCH /api/cart/items/{sku}`, `DELETE /api/cart/items/{sku}`, `POST /api/cart/merge` | Cart |
| `GET /api/profile`, `PUT /api/profile` | Profile and address |
| `POST /api/checkout` | Create order + PayFlow payment → `{orderId, checkoutUrl, total, currency}` |
| `GET /api/orders`, `GET /api/orders/{orderId}` | Orders (pending orders are synced with PayFlow first) |
| `POST /api/orders/{orderId}/retry-payment` | New PayFlow payment for a failed / cancelled / expired order |
| `POST /api/webhooks/payflow` | PayFlow webhook receiver (signature required) |
| `GET /actuator/health`, `GET /actuator/prometheus` | Health and metrics |

---

## 6. Tests

```powershell
cd C:\Projects\july\galaxyhub
.\scripts\test-all.ps1          # API (mvn verify) + web (eslint, Vitest)
.\scripts\test-all.ps1 -E2E     # + Playwright end-to-end (PayFlow and GalaxyHub must be running, seed-demo done)
```

| Suite | Covers | Result (15 Dec 2026) |
|---|---|---|
| API – JUnit/MockMvc on `galaxyhub_test`, PayFlow stubbed in-process | pricing, auth + CSRF, catalogue/cart/merge, checkout request to PayFlow (headers, idempotency key, tampered amounts ignored), stock reservation/release, status sync, retry, reconciler/expiry, webhook signature valid/invalid/stale/replayed, "payments not configured" | 33 tests, all pass |
| web – Vitest + eslint | money formatting, guest cart & merge, redirect guard, order-status messages | 20 tests pass, lint clean |
| e2e – Playwright (Chromium) | UPI purchase → PayFlow success → auto-redirect → *Order confirmed*; declined card → retry offered; non-test card rejected; merchant dashboard with real figures, keys never re-shown; merchant blocked from admin; admin overview, fraud review, ledger | 6 tests, all pass |

Playwright screenshots and an HTML report are written to `e2e/test-results` and `e2e/playwright-report`
(`npx playwright show-report` inside `e2e`). First-time setup in `e2e`: `npm install; npx playwright install chromium`.

---

## 7. Troubleshooting

| Symptom | Fix |
|---|---|
| Checkout: "Payments are not configured yet" | run `payflow\scripts\seed-demo.ps1`, then restart GalaxyHub |
| Checkout: payment provider unavailable | PayFlow gateway (8100) is not running – `payflow\scripts\start-all.ps1` |
| Checkout: 401 from PayFlow | PayFlow's secrets were regenerated – run `seed-demo.ps1` again and restart GalaxyHub |
| Order stays "Confirming your payment…" | PENDING test payments settle after ~30 s; check PayFlow's payment-service window |
| Page shows "can't reach the GalaxyHub service" | galaxyhub-api (8080) is not running or still starting |
| `port … already in use` | already running, or free it: `.\scripts\stop-all.ps1 -ByPort` |
| Need a clean store | stop, `.\database\setup-database.ps1 -Reset`, start again (catalogue is re-seeded automatically) |

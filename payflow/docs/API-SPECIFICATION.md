# PayFlow API specification (Stage I)

Base URL (local): `http://localhost:8100` – the **gateway** is the only public entry point.
Interactive per-service OpenAPI: Java services `http://localhost:810X/v3/api-docs` (where enabled),
FastAPI services `http://localhost:8104/docs`, `http://localhost:8105/docs` (direct calls need the internal token).

## 1. Conventions

| Topic | Rule |
|---|---|
| JSON | `snake_case` field names |
| Money | integer **paise** in `amount` (₹1,39,999.00 = `13999900`), `currency` = `"INR"` |
| Time | UTC ISO-8601 (`2026-12-15T10:15:30Z`); dashboards display Asia/Kolkata |
| Pages | `?page=0&size=20` → `{"data":[…], "page":0, "size":20, "total":57}` |
| Request id | send `X-Request-Id` (optional); it is echoed in the response and in every log line |
| Errors | `application/problem+json` (below) |

```json
{ "type": "about:blank", "title": "Unprocessable Content", "status": 422,
  "code": "idempotency_key_reuse", "detail": "Idempotency-Key was already used with a different request body",
  "request_id": "27e26836-667f-4a2c-b931-64019b985f6d" }
```

Common `code` values: `validation_error` (400), `unauthorized` (401), `forbidden` (403),
`merchant_not_active` (403), `not_found` (404), `conflict` / `order_already_paid` /
`invalid_state_transition` / `insufficient_balance` (409), `idempotency_key_reuse` (422),
`rate_limited` (429), `internal_error` (500), `service_unavailable` (503).

## 2. Authentication

| Type | How | Used for |
|---|---|---|
| **Secret API key** | `Authorization: Bearer sk_test_…` | Merchant servers (create/read/cancel payments). Never in a browser. |
| **Portal session** | `pf_session` HttpOnly cookie set by login (or `Authorization: Bearer <access_token>`) | Merchant dashboard and admin portal |
| CSRF rule | cookie-authenticated POST/PUT/PATCH/DELETE must send `X-Requested-With: payflow-web` | Browser requests |
| Public | none | registration, login, hosted checkout (opaque `cs_test_…` token in the path) |

Rate limits (per gateway instance): 300 requests/min per key or user (per IP when anonymous); 30/min per IP
on login and registration. Exceeding returns `429 rate_limited` with `Retry-After`.

## 3. Payments API (secret key)

### Create a payment – `POST /api/v1/payments`

Headers: `Authorization: Bearer sk_test_…`, **`Idempotency-Key`** (required, ≤ 255 chars).

```json
{ "order_id": "GH-ORD-10001", "amount": 13999900, "currency": "INR", "customer_id": "GH-CUST-000001",
  "description": "GalaxyHub order GH-ORD-10001 – 1 item(s)",
  "return_url": "http://localhost:3000/orders/GH-ORD-10001/result",
  "cancel_url": "http://localhost:3000/orders/GH-ORD-10001/result?cancelled=1",
  "metadata": { "source": "galaxyhub" } }
```

Response `201`:

```json
{ "payment_id": "PAY-DBE9VMZR50PY", "object": "payment", "merchant_id": "MER-RC8HZ1Q3",
  "order_id": "GH-ORD-10001", "customer_id": "GH-CUST-000001", "amount": 13999900, "currency": "INR",
  "description": "…", "status": "REQUIRES_PAYMENT_METHOD",
  "checkout_url": "http://localhost:3100/checkout/cs_test_Cq6tF6Qvy267Y7QMB4ce3VDWapmIsZLA",
  "expires_at": "…", "created_at": "…" }
```

Rules: amount 100 – 100000000 paise; currency INR; merchant must be ACTIVE; `return_url`/`cancel_url` origins
must be in the merchant's allowed redirect origins; a second payment for an order that already has a
SUCCEEDED payment → `409 order_already_paid`.

**Idempotency**: same key + same body → the same payment and status code (header `Idempotent-Replayed: true`).
The stored response never contains the checkout token, so a replay returns a **fresh** `checkout_url`
(older links stop working; `null` if the payment can no longer be paid). Same key + different body →
`422 idempotency_key_reuse`.

### Read / cancel

| Endpoint | Auth | Notes |
|---|---|---|
| `GET /api/v1/payments/{payment_id}` | key or merchant session | another merchant's payment → 404 |
| `POST /api/v1/payments/{payment_id}/cancel` | key or merchant session | only from `REQUIRES_PAYMENT_METHOD` |

Payment object:

```json
{ "payment_id": "PAY-…", "object": "payment", "merchant_id": "MER-…", "order_id": "…", "customer_id": "…",
  "amount": 42199800, "currency": "INR", "description": "…", "status": "SUCCEEDED",
  "payment_method": "UPI", "failure_code": null, "failure_message": null, "cancellation_reason": null,
  "fraud": { "decision": "REVIEW", "risk_score": 60, "risk_level": "MEDIUM", "fraud_status": "HELD",
             "assessment_id": "FRA-…", "reason_codes": ["HIGH_AMOUNT", "NEW_CUSTOMER_HIGH_VALUE"] },
  "metadata": {}, "created_at": "…", "updated_at": "…", "succeeded_at": "…", "expires_at": "…" }
```

Statuses: `CREATED → REQUIRES_PAYMENT_METHOD → PROCESSING → SUCCEEDED | FAILED | PENDING | CANCELLED`,
`PENDING → SUCCEEDED | FAILED`, `REQUIRES_PAYMENT_METHOD → CANCELLED` (customer cancel or expiry after 15 min).
Any other transition → `409 invalid_state_transition`.

## 4. Hosted checkout (public, token = `cs_test_…`)

| Endpoint | Purpose |
|---|---|
| `GET /api/v1/checkout/sessions/{token}` | `{payment_id, merchant_name, order_id, description, amount, currency, status, expires_at, expired, return_url, cancel_url, redirect_url, test_mode, failure_message}` |
| `POST /api/v1/checkout/sessions/{token}/confirm` | pay – body below |
| `POST /api/v1/checkout/sessions/{token}/cancel` | cancel → `{payment_id, status:"CANCELLED", redirect_url}` |

Confirm body: `{"payment_method":"UPI"|"CARD"|"NETBANKING", "upi_id", "card_number", "card_expiry", "card_cvc",
"bank_code", "simulated_outcome": "SUCCESS"|"FAILURE"|"PENDING"|"TIMEOUT"|"CANCELLED"}` (fields per method;
`simulated_outcome` optional and overrides the test value). Response:
`{payment_id, status, failure_code, failure_message, redirect_url}` – `redirect_url` is the merchant's
`return_url` + `?payment_id=…&status=…` (or `cancel_url` when cancelled). **Merchants must not trust these
query parameters**; always read the payment with the secret key.

Test values:

| Method | Value | Outcome |
|---|---|---|
| UPI | `success@payflow` / any other `x@y` | SUCCESS |
| UPI | `failure@payflow`, `pending@payflow`, `timeout@payflow` | FAILURE, PENDING, TIMEOUT |
| Card | `4242424242424242` | SUCCESS |
| Card | `4000000000000002`, `4000000000000259`, `4000000000000119` | FAILURE, PENDING, TIMEOUT |
| Card | anything else | `400 validation_error` "Use a PayFlow test card" |
| Net banking | `HDFC`, `ICICI`, `SBIN`, `AXIS`, `KKBK` | `simulated_outcome`, default SUCCESS |

PENDING settles to SUCCEEDED and TIMEOUT to FAILED (`PROCESSOR_TIMEOUT`) after `PENDING_RESOLVE_SECONDS` (30).
Only the last 4 card digits are kept; card number and CVC are discarded.

## 5. Webhooks

Configure endpoints in *Dashboard → Developers* (`POST /api/v1/webhook-endpoints {"url"}` returns the
`signing_secret` `whsec_…` **once**). Events: `payment.succeeded`, `payment.failed`, `payment.pending`,
`payment.cancelled`. Delivery: at-least-once via the transactional outbox, exponential backoff, up to 10 attempts.

```
POST <your url>
PayFlow-Event-Id: <event_id>
PayFlow-Signature: t=1765788000,v1=5f2c…   (hex HMAC-SHA256(signing_secret, "<t>.<raw body>"))

{ "event_id": "…", "type": "payment.succeeded", "created_at": "…", "data": { "payment": { …payment object… } } }
```

Verification (Java, as GalaxyHub does it):

```java
String[] parts = header.split(",");                       // t=...,v1=...
long t = Long.parseLong(parts[0].substring(2));
String sig = parts[1].substring(3);
if (Math.abs(Instant.now().getEpochSecond() - t) > 300) throw new SecurityException("stale");
Mac mac = Mac.getInstance("HmacSHA256");
mac.init(new SecretKeySpec(secret.getBytes(UTF_8), "HmacSHA256"));
byte[] expected = HexFormat.of().formatHex(mac.doFinal((t + "." + rawBody).getBytes(UTF_8))).getBytes(UTF_8);
if (!MessageDigest.isEqual(expected, sig.getBytes(UTF_8))) throw new SecurityException("bad signature");
// then de-duplicate on event_id and re-fetch the payment with GET /api/v1/payments/{id}
```

## 6. Merchant portal API (merchant session)

| Endpoint | Purpose |
|---|---|
| `POST /api/v1/auth/register` | `{business_name, business_type, owner_name, email, mobile, website, country, default_currency, password}` → `{merchant_id, status:"PENDING_VERIFICATION", dev_verification_url}` |
| `POST /api/v1/auth/verify-email` `{token}` | → `ACTIVE`, publishable key created |
| `POST /api/v1/auth/login` `{email, password}` | → `{access_token, token_type, expires_in, user}` + `pf_session` cookie; 5 failures → 5-minute lock |
| `POST /api/v1/auth/logout`, `GET /api/v1/auth/me` | session |
| `GET /api/v1/auth/dev-mailbox?email=` | simulated inbox (dev mode only) |
| `GET`/`PATCH /api/v1/merchants/me` | profile, `allowed_redirect_origins` |
| `GET /api/v1/api-keys`, `POST /api/v1/api-keys {type:"SECRET"}`, `POST /api/v1/api-keys/{key_id}/revoke` | keys; the full secret appears only in the create response |
| `GET`/`POST /api/v1/webhook-endpoints`, `DELETE /api/v1/webhook-endpoints/{id}` | webhooks |
| `GET /api/v1/payments?status=&q=&from=&to=&page=&size=` | payment list/search |
| `GET /api/v1/payments/{id}/history`, `/attempts` | status timeline, attempts |
| `GET /api/v1/transactions?status=&method=&q=&from=&to=`, `GET /api/v1/transactions/{txn_id}` | transactions (attempts) |
| `GET /api/v1/balance` | `{merchant_id, currency, available, held, paid_out, total_received}` |
| `GET /api/v1/ledger/entries` | journal entries with postings |
| `POST /api/v1/payouts {amount}`, `GET /api/v1/payouts` | simulated instant settlement (`409 insufficient_balance` if amount > available) |
| `GET /api/v1/analytics/summary`, `/revenue?granularity=day\|week\|month`, `/status-breakdown`, `/fraud-stats`, `/recent`, `/export.csv` | dashboard data, CSV export |

## 7. Admin API (admin session)

| Endpoint | Purpose |
|---|---|
| `GET /api/v1/admin/merchants?status=&q=`, `GET /api/v1/admin/merchants/{id}`, `GET /api/v1/admin/merchants/stats` | merchants |
| `POST /api/v1/admin/merchants/{id}/status {status:"ACTIVE"\|"SUSPENDED", reason}` | activate / suspend (suspended keys stop working) |
| `GET /api/v1/admin/audit-logs`, `GET /api/v1/admin/users` | audit trail, users |
| `GET /api/v1/admin/payments`, `/{id}`, `/{id}/history`, `/{id}/attempts`; `GET /api/v1/admin/transactions` | platform-wide payments |
| `GET /api/v1/admin/payments/outbox?status=`, `POST /api/v1/admin/payments/outbox/{id}/retry` | outbox delivery health |
| `GET /api/v1/admin/fraud/assessments?decision=&risk_level=&review_status=`, `/{id}`, `GET /api/v1/admin/fraud/stats` | fraud assessments, AI analytics |
| `POST /api/v1/admin/fraud/assessments/{id}/review {action:"APPROVE"\|"REJECT", note}` | approve → ledger releases held funds; reject → reversal |
| `GET /api/v1/admin/ledger/summary` (`trial_balance_ok`), `GET /api/v1/admin/ledger/entries` | ledger |
| `GET /api/v1/admin/analytics/summary` … `/merchants` | platform analytics |

## 8. Internal service-to-service API (not reachable through the gateway)

Called directly on the service port with `X-Internal-Token`; the gateway returns 404 for `/internal/**`.

| Endpoint | Caller → callee |
|---|---|
| `POST /internal/v1/api-keys/verify {api_key}` | gateway → merchant |
| `GET /internal/v1/merchants/{id}` (name, allowed origins, webhook endpoints) | payment → merchant |
| `POST /internal/v1/assessments` | payment → fraud |
| `POST /internal/v1/ledger/payment-credits` `{event_id, payment_id, merchant_id, amount, currency, hold}` → `{entry_id, duplicate}` | payment outbox → ledger |
| `POST /internal/v1/ledger/holds/{payment_id}/release` / `reverse` | fraud review → ledger |
| `POST /internal/v1/payments/{payment_id}/fraud-status {fraud_status}` | fraud review → payment |
| `POST /internal/v1/events` | payment outbox → analytics |
| `GET /internal/v1/balances/{merchant_id}` | analytics → ledger |

Trusted identity headers set by the gateway (any client-supplied copies are stripped first):
`X-PF-Auth-Type` (`API_KEY` / `JWT` / `NONE`), `X-PF-Merchant-Id`, `X-PF-User-Id`, `X-PF-Role`
(`MERCHANT` / `ADMIN`), `X-Internal-Token`, `X-Request-Id`, `X-Forwarded-For`.

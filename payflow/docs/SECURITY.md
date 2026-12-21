# PayFlow – Security

This page lists the controls that are **implemented in Stage I** and the DevSecOps controls **planned** for
later stages. It is part of the teaching material: each control names *what* and *why*.

## 1. Implemented controls

### Identity and access
| Control | Implementation | Why |
|---|---|---|
| Password storage | BCrypt (strength 12) for portal users | slow, salted hashes resist offline cracking |
| Login protection | 5 failed attempts → account locked 5 minutes; unknown e-mails take the same time as wrong passwords; 30 logins/min per IP at the gateway | brute force and account enumeration |
| Portal sessions | HS256 JWT (8 h) in an `HttpOnly; SameSite=Lax` cookie `pf_session` | JavaScript cannot read the token (XSS), cookie not sent cross-site |
| CSRF | cookie-authenticated POST/PUT/PATCH/DELETE require `X-Requested-With: payflow-web` | a foreign site cannot set that header without CORS permission |
| Roles | `MERCHANT` and `ADMIN`, checked at the gateway **and** again in each service | defence in depth |
| API keys | `sk_test_` + 32 random base62 chars; stored only as HMAC-SHA256 with a server-side pepper plus prefix/last-4; shown **once**; revocable; constant-time comparison | a database leak does not reveal usable keys |
| Publishable keys | identify the merchant only; cannot create or read payments | safe to expose |
| Merchant isolation | merchant id is taken from the verified key/session, never from the request; every query filters by it; foreign resources return 404 | multi-tenant data separation (covered by tests) |
| Suspension | suspended merchants' keys are rejected at the gateway (`merchant_not_active`) | immediate kill switch |

### Service-to-service (zero trust)
| Control | Implementation |
|---|---|
| Single entry point | only the gateway is meant to be called by clients; services bind to `127.0.0.1` |
| Internal token | every `/api/**` and `/internal/**` request must carry `X-Internal-Token` (constant-time check) |
| Header stripping | the gateway deletes any client-supplied `X-PF-*`, `X-Internal-Token`, `Authorization`, `Cookie` before adding its own trusted headers |
| Path hygiene | gateway rejects `..`, `//`, encoded dots/slashes, `;` and `\` in paths; `/internal/**` is never routed |
| Database isolation | one PostgreSQL schema and login role per service; a role cannot read other schemas |

### Payments and data
| Control | Implementation |
|---|---|
| Card data | only PayFlow test cards are accepted; card number and CVC are discarded after the outcome is derived; only last 4 digits are stored |
| Checkout links | opaque random `cs_test_…` token; only its SHA-256 is stored; payment ids are random, not sequential |
| Open-redirect protection | `return_url` / `cancel_url` must match the merchant's allowed origins; the web app validates `next=` redirects |
| Webhook secrets | `whsec_…` encrypted at rest with AES-256-GCM (`PAYFLOW_DATA_KEY`) |
| Webhook authenticity | `PayFlow-Signature` HMAC-SHA256 over `timestamp.body`; receivers check a 5-minute window and de-duplicate |
| Never trust the redirect | merchants must re-fetch the payment server-side (GalaxyHub does) |
| Money integrity | integer paise; idempotency keys; state machine with optimistic locking; ledger entries balanced in code and unique per source (exactly-once credit) |
| AI data minimisation | the AI receives only derived numbers (amount, method, hour bucket, counts, rule hits) – no names, e-mails, phones, customer ids, card data or keys; customer refs are stored only as SHA-256 in the fraud schema |
| AI cannot approve or block alone | decisions come from deterministic `policy.py`; failures never silently approve |

### Web and transport hygiene
* Gateway: `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer`,
  `Cache-Control: no-store` on `/api`; CORS allows only `http://localhost:3100` with credentials.
* Web app: security headers incl. X-Frame-Options, nosniff, Permissions-Policy; checkout page uses
  `Referrer-Policy: no-referrer` so the token cannot leak to the merchant; no `dangerouslySetInnerHTML`.
* Input validation on every endpoint (Bean Validation / Pydantic); parameterised queries only (JPA, SQLAlchemy).
* Errors never include stack traces; problem+json with a request id for support.
* CSV export neutralises spreadsheet formulas (`=`, `+`, `-`, `@` prefixed with `'`).

### Secrets and logging
* All secrets live in a gitignored `.env`, generated randomly per machine by `scripts/init-env.ps1`.
  `.env.example` contains placeholders only.
* `.gitignore` excludes `.env*`, keys/certificates, Terraform state, build output, logs.
* Logs never contain API keys, passwords, tokens or full card numbers; every line carries a request id.
* Demo passwords (`Admin@12345`, `Merchant@12345`, database `*_dev` roles) are for local use only.

## 2. Known limitations (accepted for Stage I)
* HTTP on localhost (no TLS); cookies therefore without the `Secure` flag.
* Shared internal token instead of workload identity / mTLS.
* In-memory rate limits and API-key cache (per gateway instance).
* `.env` file instead of a secrets manager; JWT signed with a shared HS256 secret.
* No automated SAST/DAST yet.

## 3. Planned DevSecOps controls (Stage II / III – not implemented yet)
| Area | Tooling |
|---|---|
| Secret scanning | Gitleaks in CI (block on findings) |
| SAST / code quality | SonarQube quality gate |
| Dependency scanning | OWASP Dependency-Check (fail on high/critical CVEs) |
| Container scanning | Trivy on every image before pushing to ACR |
| DAST | OWASP ZAP baseline scan against a deployed test environment |
| Secrets management | Azure Key Vault + managed identities (CSI driver on AKS) |
| Transport | TLS at the ingress, internal mTLS / network policies |
| Runtime | non-root containers, read-only file systems, resource limits, Pod Security |

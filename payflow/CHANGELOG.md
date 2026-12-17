# Changelog

All notable changes to PayFlow are documented here (format: [Keep a Changelog](https://keepachangelog.com)).

## [1.0.0] – 2026-12-15 – Stage I: complete local platform

### Added
- **gateway** (Spring Boot 4): single entry point; secret-key and JWT/cookie authentication; merchant/admin
  roles; CSRF header rule; in-memory rate limits; CORS; security headers; identity-header stripping;
  internal-token propagation; 503 on unavailable services.
- **merchant-service**: merchant registration with simulated e-mail verification, lifecycle
  (REGISTERED → PENDING_VERIFICATION → ACTIVE / SUSPENDED), portal login with lockout, admin bootstrap,
  publishable/secret API keys (HMAC + pepper, shown once, revocable), AES-GCM-encrypted webhook secrets,
  admin merchant management, audit log.
- **payment-service**: idempotent payments API, explicit state machine with history and optimistic
  locking, hosted-checkout sessions, simulated processor (UPI/card/net banking test values), fraud
  integration with fail-safe, expiry job and pending reconciler, transactional outbox delivering to
  ledger, analytics and HMAC-signed merchant webhooks.
- **ledger-service**: double-entry ledger, exactly-once payment credits, fraud holds/releases/reversals,
  simulated instant payouts, trial balance.
- **fraud-service** (FastAPI): deterministic rules, risk scoring, policy, providers `rules`, `mock`,
  `openai`, `azure_openai` (official SDK, structured outputs), assessment audit, admin review flow,
  labelled synthetic evaluation set.
- **analytics-service** (FastAPI): idempotent event ingestion, KPIs, revenue series (day/week/month, IST),
  status and fraud statistics, CSV export, merchant leaderboard.
- **web** (Next.js 16): landing page, developer docs, hosted checkout with auto-redirect, merchant
  dashboard, admin portal.
- Scripts: database setup, `.env` generation, start/stop, demo seeding, test runner. README and docs.

### Simplifications (by design)
- No processing fees, taxes, delivery charges or refunds; simulated processor, e-mail and payouts; test mode only.

# Changelog

## [1.0.0] – 2026-12-15 – Stage I: store integrated with PayFlow

### Added
- **api** (Spring Boot 4): editable product catalogue seed (Galaxy S26 series, S25 FE, Z Fold7, Z Flip7,
  Z Flip7 FE), customer accounts with session cookie and CSRF header rule, server cart with guest-cart
  merge, server-side pricing, stock reservations, checkout through the PayFlow payments API (secret key,
  idempotency key per attempt), authoritative status sync, retry payment, signed-webhook receiver with
  de-duplication, reconciler and reservation expiry.
- **web** (Next.js 16): home, catalogue with search/filters, product pages with colour/storage selection,
  cart, checkout, payment result page (auto-polling), order history, account; own SVG product images.
- **e2e**: Playwright tests across GalaxyHub and PayFlow.
- Scripts: database setup, `.env` generation, start/stop, test runner. README.

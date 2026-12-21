# payflow-web

PayFlow's web app (Next.js 16, port 3100): marketing site, docs, hosted checkout, merchant dashboard and admin console.

```powershell
npm install
npm run dev      # http://localhost:3100  (expects the gateway on http://localhost:8100)
npm run lint
npm test         # Vitest + React Testing Library
npm run build; npm start
```

`/api/*` is rewritten to the gateway (`PAYFLOW_GATEWAY_URL`, default `http://localhost:8100`), so the browser only ever
talks to its own origin. The `/dashboard` and `/admin` layouts validate the `pf_session` cookie server-side with
`GET /api/v1/auth/me` and check the role; `src/proxy.ts` only redirects requests with no cookie at all.

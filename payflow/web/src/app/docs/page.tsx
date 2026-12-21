import type { Metadata } from "next";
import Link from "next/link";
import { SiteFooter, SiteHeader } from "@/components/marketing/site-chrome";
import { CodeBlock } from "@/components/code-block";
import { StatusBadge } from "@/components/ui/badge";
import { BANKS, TEST_CARDS, TEST_UPI_IDS } from "@/lib/checkout";

export const metadata: Metadata = { title: "Integration guide" };

const SECTIONS = [
  { id: "overview", title: "Overview" },
  { id: "auth", title: "Authentication" },
  { id: "create", title: "Create a payment" },
  { id: "object", title: "The payment object" },
  { id: "statuses", title: "Payment statuses" },
  { id: "checkout", title: "Hosted checkout" },
  { id: "webhooks", title: "Webhooks" },
  { id: "testing", title: "Test values" },
  { id: "errors", title: "Errors" },
];

const AUTH = `curl http://localhost:8100/api/v1/payments/PAY-7KQ2M9XW4D1B \\
  -H "Authorization: Bearer $PAYFLOW_SECRET_KEY"`;

const CREATE = `curl -X POST http://localhost:8100/api/v1/payments \\
  -H "Authorization: Bearer $PAYFLOW_SECRET_KEY" \\
  -H "Idempotency-Key: GH-ORD-10001-1" \\
  -H "Content-Type: application/json" \\
  -d '{
    "order_id": "GH-ORD-10001",
    "amount": 13999900,
    "currency": "INR",
    "customer_id": "GH-CUST-000042",
    "description": "GalaxyHub order GH-ORD-10001 – 1 item(s)",
    "return_url": "http://localhost:3000/orders/GH-ORD-10001/result",
    "cancel_url": "http://localhost:3000/orders/GH-ORD-10001/result?cancelled=1",
    "metadata": { "source": "galaxyhub" }
  }'`;

const CREATE_RESPONSE = `HTTP/1.1 201 Created
{
  "payment_id": "PAY-7KQ2M9XW4D1B",
  "object": "payment",
  "merchant_id": "MER-8F2K1Q9Z",
  "order_id": "GH-ORD-10001",
  "customer_id": "GH-CUST-000042",
  "amount": 13999900,
  "currency": "INR",
  "description": "GalaxyHub order GH-ORD-10001 – 1 item(s)",
  "status": "REQUIRES_PAYMENT_METHOD",
  "checkout_url": "http://localhost:3100/checkout/cs_test_9a1f…",
  "expires_at": "2026-12-14T10:30:30Z",
  "created_at": "2026-12-14T10:15:30Z"
}`;

const OBJECT = `{
  "payment_id": "PAY-7KQ2M9XW4D1B",
  "object": "payment",
  "merchant_id": "MER-8F2K1Q9Z",
  "order_id": "GH-ORD-10001",
  "customer_id": "GH-CUST-000042",
  "amount": 13999900,
  "currency": "INR",
  "description": "GalaxyHub order GH-ORD-10001 – 1 item(s)",
  "status": "SUCCEEDED",
  "payment_method": "UPI",
  "failure_code": null,
  "failure_message": null,
  "cancellation_reason": null,
  "fraud": { "decision": "ALLOW", "risk_score": 12, "risk_level": "LOW", "fraud_status": "NONE" },
  "created_at": "2026-12-14T10:15:30Z",
  "updated_at": "2026-12-14T10:16:02Z",
  "succeeded_at": "2026-12-14T10:16:02Z",
  "expires_at": "2026-12-14T10:30:30Z"
}`;

const RETURN = `// The customer comes back to:
//   http://localhost:3000/orders/GH-ORD-10001/result?payment_id=PAY-7KQ2M9XW4D1B&status=SUCCEEDED
// Never trust the query string. Ask PayFlow from your server:
const res = await fetch(\`\${PAYFLOW_API}/api/v1/payments/\${paymentId}\`, {
  headers: { Authorization: \`Bearer \${process.env.PAYFLOW_SECRET_KEY}\` },
});
const payment = await res.json();
if (payment.status === "SUCCEEDED") markOrderPaid(payment.order_id);`;

const WEBHOOK_HEADERS = `POST /api/webhooks/payflow
Content-Type: application/json
PayFlow-Event-Id: 3f1c2a9e-5d1b-4f7a-9a43-0f3e6b1c8d21
PayFlow-Signature: t=1765707362,v1=<hex hmac-sha256>

{"event_id":"3f1c2a9e-…","type":"payment.succeeded","created_at":"2026-12-14T10:16:02Z","data":{"payment":{…}}}`;

const WEBHOOK_VERIFY = `import crypto from "node:crypto";

const TOLERANCE_SECONDS = 300;

export function verifyPayFlowSignature(rawBody, header, secret) {
  // header: "t=<unix seconds>,v1=<hex hmac>"
  const parts = Object.fromEntries(header.split(",").map((p) => p.split("=")));
  const t = Number(parts.t);
  if (!t || !parts.v1) return false;
  if (Math.abs(Date.now() / 1000 - t) > TOLERANCE_SECONDS) return false; // replay protection

  const expected = crypto
    .createHmac("sha256", secret)              // secret = whsec_... from the dashboard
    .update(\`\${t}.\${rawBody}\`)              // sign the RAW body, not re-serialised JSON
    .digest("hex");

  const a = Buffer.from(expected, "hex");
  const b = Buffer.from(parts.v1, "hex");
  return a.length === b.length && crypto.timingSafeEqual(a, b);   // constant-time compare
}`;

const WEBHOOK_JAVA = `byte[] key = webhookSecret.getBytes(StandardCharsets.UTF_8);
Mac mac = Mac.getInstance("HmacSHA256");
mac.init(new SecretKeySpec(key, "HmacSHA256"));
String expected = HexFormat.of().formatHex(
    mac.doFinal((t + "." + rawBody).getBytes(StandardCharsets.UTF_8)));
boolean valid = MessageDigest.isEqual(
    expected.getBytes(StandardCharsets.UTF_8), v1.getBytes(StandardCharsets.UTF_8));`;

const ERROR = `HTTP/1.1 422 Unprocessable Content
Content-Type: application/problem+json
{
  "type": "about:blank",
  "title": "Unprocessable Content",
  "status": 422,
  "code": "idempotency_key_reuse",
  "detail": "Idempotency-Key was already used with a different request body",
  "request_id": "0f7d9c1e-…"
}`;

const STATUSES: [string, string][] = [
  ["REQUIRES_PAYMENT_METHOD", "Created and waiting for the customer on the checkout page. Expires after 15 minutes."],
  ["PROCESSING", "The customer submitted a payment method; fraud checks and processing are running."],
  ["PENDING", "The bank hasn't answered yet. PayFlow resolves it automatically to SUCCEEDED or FAILED."],
  ["SUCCEEDED", "Money captured. Your balance is credited (or held, if the payment is under fraud review)."],
  ["FAILED", "Declined by the bank, timed out, or blocked by fraud checks. See failure_code."],
  ["CANCELLED", "The customer cancelled, you cancelled it, or it expired (cancellation_reason: EXPIRED)."],
];

const ERRORS: [string, string, string][] = [
  ["400", "validation_error", "A field is missing or invalid."],
  ["401", "unauthorized", "Missing, invalid or revoked API key."],
  ["403", "merchant_not_active", "Your merchant account isn't active (pending or suspended)."],
  ["404", "not_found", "The resource doesn't exist or belongs to another merchant."],
  ["409", "conflict / order_already_paid", "The order already has a successful payment."],
  ["409", "invalid_state_transition", "The payment can't move to that status (e.g. cancelling a paid payment)."],
  ["422", "idempotency_key_reuse", "Same Idempotency-Key, different body."],
  ["429", "rate_limited", "More than 120 requests a minute for this key."],
  ["503", "service_unavailable", "A PayFlow service is temporarily down. Retry with the same Idempotency-Key."],
];

function H2({ id, children }: { id: string; children: React.ReactNode }) {
  return (
    <h2 id={id} className="scroll-mt-24 text-2xl font-semibold tracking-tight text-ink">
      {children}
    </h2>
  );
}

function P({ children }: { children: React.ReactNode }) {
  return <p className="mt-3 max-w-[70ch] text-[15px] leading-relaxed text-slate-600">{children}</p>;
}

function C({ children }: { children: React.ReactNode }) {
  return <code className="rounded bg-slate-100 px-1.5 py-0.5 font-mono text-[0.85em] text-ink">{children}</code>;
}

function Table({ head, rows }: { head: string[]; rows: React.ReactNode[][] }) {
  return (
    <div className="mt-4 overflow-x-auto rounded-xl border border-slate-200">
      <table className="w-full text-sm">
        <thead className="bg-slate-50 text-left text-xs text-slate-500">
          <tr>
            {head.map((h) => (
              <th key={h} className="px-4 py-2.5 font-medium">
                {h}
              </th>
            ))}
          </tr>
        </thead>
        <tbody className="divide-y divide-slate-100">
          {rows.map((r, i) => (
            <tr key={i}>
              {r.map((c, j) => (
                <td key={j} className="px-4 py-2.5 align-top text-slate-700">
                  {c}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

export default function DocsPage() {
  return (
    <div className="bg-white">
      <div className="border-b border-slate-200">
        <SiteHeader />
      </div>
      <div className="mx-auto grid max-w-6xl gap-10 px-5 py-12 sm:px-8 lg:grid-cols-[200px_minmax(0,1fr)]">
        <aside className="hidden lg:block">
          <nav className="sticky top-8 space-y-1 text-sm" aria-label="On this page">
            {SECTIONS.map((s) => (
              <a key={s.id} href={`#${s.id}`} className="block rounded-md px-2 py-1.5 text-slate-600 hover:bg-slate-50 hover:text-ink">
                {s.title}
              </a>
            ))}
          </nav>
        </aside>

        <article className="min-w-0 space-y-14">
          <section>
            <h1 id="overview" className="scroll-mt-24 text-4xl font-bold tracking-tight text-ink">
              Integration guide
            </h1>
            <P>
              Accept a payment in three steps: create a payment from your server, redirect the customer to PayFlow&apos;s hosted
              checkout, then confirm the result from your server or a webhook. Everything here runs in test mode – no real money
              moves.
            </P>
            <P>
              All amounts are integers in <strong>paise</strong> (₹1,39,999.00 = <C>13999900</C>), currency is <C>INR</C>, JSON
              fields are <C>snake_case</C> and timestamps are UTC ISO-8601. The API base URL is <C>http://localhost:8100</C>.
            </P>
          </section>

          <section>
            <H2 id="auth">Authentication</H2>
            <P>
              Authenticate server-to-server requests with your <strong>secret key</strong> as a bearer token. Create one under{" "}
              <Link href="/dashboard/developers" className="font-medium text-brand-600 hover:text-brand-700">
                Developers
              </Link>
              . It is shown once – store it in your server&apos;s environment, never in browser code or Git.
            </P>
            <CodeBlock className="mt-4" title="Bearer authentication" code={AUTH} />
          </section>

          <section>
            <H2 id="create">Create a payment</H2>
            <P>
              <C>POST /api/v1/payments</C> requires an <C>Idempotency-Key</C> header (up to 255 characters). Retrying with the same
              key and body returns the original response, so a network retry can never charge twice. Reusing a key with a
              different body returns <C>422 idempotency_key_reuse</C>.
            </P>
            <P>
              <C>amount</C> must be between <C>100</C> (₹1) and <C>100000000</C> (₹10,00,000). <C>return_url</C> and{" "}
              <C>cancel_url</C> must be on one of your allowed redirect origins (Settings).
            </P>
            <div className="mt-4 grid gap-4 xl:grid-cols-2">
              <CodeBlock title="Request" code={CREATE} />
              <CodeBlock title="Response" code={CREATE_RESPONSE} />
            </div>
          </section>

          <section>
            <H2 id="object">The payment object</H2>
            <P>
              Fetch any payment with <C>GET /api/v1/payments/:payment_id</C>. The <C>fraud</C> block shows the risk assessment
              made at checkout.
            </P>
            <CodeBlock className="mt-4" title="payment" code={OBJECT} />
          </section>

          <section>
            <H2 id="statuses">Payment statuses</H2>
            <Table head={["Status", "Meaning"]} rows={STATUSES.map(([s, m]) => [<StatusBadge key={s} status={s} />, m])} />
            <P>
              <strong>SUCCEEDED</strong>, <strong>FAILED</strong> and <strong>CANCELLED</strong> are final. Only a payment awaiting a
              payment method can be cancelled.
            </P>
          </section>

          <section>
            <H2 id="checkout">Hosted checkout</H2>
            <P>
              Redirect the customer to <C>checkout_url</C>. After paying they are sent back to your <C>return_url</C> with{" "}
              <C>payment_id</C> and <C>status</C> query parameters (or to <C>cancel_url</C> if they cancel). The query string is a
              hint for your UI – always confirm the status from your server before fulfilling the order.
            </P>
            <CodeBlock className="mt-4" title="Confirm on return (Node.js)" code={RETURN} />
          </section>

          <section>
            <H2 id="webhooks">Webhooks</H2>
            <P>
              Add an endpoint under Developers to receive <C>payment.succeeded</C>, <C>payment.failed</C>, <C>payment.pending</C>{" "}
              and <C>payment.cancelled</C> events. Respond with any 2xx status. Failed deliveries are retried with exponential
              backoff, so handle duplicates by storing <C>event_id</C>.
            </P>
            <CodeBlock className="mt-4" title="Delivery" code={WEBHOOK_HEADERS} />
            <P>
              Verify every request before trusting it: compute HMAC-SHA256 of <C>{"<t>.<raw body>"}</C> with your endpoint&apos;s
              signing secret, compare it with <C>v1</C> in constant time, and reject timestamps older than five minutes.
            </P>
            <div className="mt-4 grid gap-4 xl:grid-cols-2">
              <CodeBlock title="Verify the signature (Node.js)" code={WEBHOOK_VERIFY} />
              <CodeBlock title="Verify the signature (Java)" code={WEBHOOK_JAVA} />
            </div>
          </section>

          <section>
            <H2 id="testing">Test values</H2>
            <P>
              Use these on the checkout page. Card expiry can be any future date (e.g. <C>12/30</C>) and CVC any 3 digits. Other
              card numbers are rejected. Any other UPI ID in the form <C>name@bank</C> succeeds. On the checkout page you can also
              force an outcome with the <strong>Test outcome</strong> selector.
            </P>
            <div className="mt-2 grid gap-6 lg:grid-cols-2">
              <Table head={["UPI ID", "Result"]} rows={TEST_UPI_IDS.map((u) => [<C key={u.value}>{u.value}</C>, u.outcome])} />
              <Table
                head={["Card number", "Result"]}
                rows={TEST_CARDS.map((c) => [<C key={c.number}>{c.number.replace(/(\d{4})(?=\d)/g, "$1 ")}</C>, c.outcome])}
              />
            </div>
            <Table
              head={["Net banking bank code", "Bank"]}
              rows={BANKS.map((b) => [<C key={b.code}>{b.code}</C>, `${b.name} – succeeds unless a test outcome is chosen`])}
            />
            <P>
              Fraud demo: amounts above ₹2,00,000 are sent for review (held balance); above ₹5,00,000 they are blocked. Several
              attempts by the same customer within an hour also raise the risk score.
            </P>
          </section>

          <section>
            <H2 id="errors">Errors</H2>
            <P>
              Errors use <C>application/problem+json</C>. Branch on <C>code</C>, show <C>detail</C> to developers, and quote{" "}
              <C>request_id</C> when asking for help.
            </P>
            <CodeBlock className="mt-4" title="Error body" code={ERROR} />
            <Table head={["Status", "Code", "When"]} rows={ERRORS.map(([s, c, w]) => [s, <C key={c + s}>{c}</C>, w])} />
          </section>
        </article>
      </div>
      <SiteFooter />
    </div>
  );
}

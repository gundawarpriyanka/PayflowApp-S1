import Link from "next/link";
import { Bot, Building2, CreditCard, Landmark, LineChart, Smartphone, Webhook, ShieldCheck } from "lucide-react";
import { SiteFooter, SiteHeader } from "@/components/marketing/site-chrome";
import { CodeBlock } from "@/components/code-block";
import { buttonClass } from "@/components/ui/primitives";

const QUICKSTART = `curl http://localhost:8100/api/v1/payments \\
  -H "Authorization: Bearer sk_test_..." \\
  -H "Idempotency-Key: order-10001-1" \\
  -H "Content-Type: application/json" \\
  -d '{
    "order_id": "ORD-10001",
    "amount": 13999900,
    "currency": "INR",
    "customer_id": "CUST-42",
    "description": "Galaxy S26 Ultra 256GB",
    "return_url": "https://shop.example/orders/10001/result",
    "cancel_url": "https://shop.example/cart"
  }'`;

const RESPONSE = `{
  "payment_id": "PAY-7KQ2M9XW4D1B",
  "status": "REQUIRES_PAYMENT_METHOD",
  "amount": 13999900,
  "checkout_url": "http://localhost:3100/checkout/cs_test_…"
}`;

const FEATURES = [
  {
    icon: CreditCard,
    title: "Hosted checkout",
    body: "Redirect customers to a checkout page that handles UPI, cards and net banking, then sends them straight back to your store.",
  },
  {
    icon: Bot,
    title: "AI fraud detection",
    body: "Every payment is scored by deterministic rules plus an AI model. Risky payments are held for review, never silently approved.",
  },
  {
    icon: Landmark,
    title: "Double-entry ledger",
    body: "Each rupee is recorded as balanced debits and credits, so available, held and paid-out balances always reconcile.",
  },
  {
    icon: Webhook,
    title: "Signed webhooks",
    body: "Get told the moment a payment succeeds or fails. Every event is signed with HMAC-SHA256 so you can trust it.",
  },
  {
    icon: LineChart,
    title: "Live analytics",
    body: "Volume, success rate and fraud trends by day, week or month, with one-click CSV export for your accountant.",
  },
  {
    icon: ShieldCheck,
    title: "Safe by default",
    body: "Idempotency keys stop double charges, secret keys are hashed at rest, and card numbers are never stored.",
  },
];

const FLOW = [
  { title: "Create a payment", body: "Your server calls the API with an order ID, amount and return URL." },
  { title: "Redirect to checkout", body: "Send the customer to the checkout_url from the response." },
  { title: "Customer pays", body: "PayFlow scores the payment for fraud and processes it." },
  { title: "Get notified", body: "A signed webhook arrives and the ledger credits your balance." },
];

export default function LandingPage() {
  return (
    <div className="bg-white">
      <div className="relative overflow-hidden">
        {/* angled brand band: covers the whole hero, cut diagonally at the bottom */}
        <div
          className="pointer-events-none absolute inset-0 bg-[linear-gradient(115deg,#a960ee_0%,#635bff_32%,#4f8bff_62%,#7fe0ff_100%)] [clip-path:polygon(0_0,100%_0,100%_72%,0_100%)]"
          aria-hidden
        />
        <div className="relative">
          <SiteHeader onBrand />

          <section className="mx-auto grid max-w-6xl items-center gap-12 px-5 pt-14 pb-32 sm:px-8 lg:grid-cols-[minmax(0,1.05fr)_minmax(0,1fr)] lg:pt-20 lg:pb-40">
            <div className="text-white">
              <p className="inline-flex items-center gap-2 rounded-full bg-white/15 px-3 py-1 text-sm font-medium ring-1 ring-white/25">
                UPI, cards and net banking in one integration
              </p>
              <h1 className="mt-6 text-[2.6rem] leading-[1.05] font-bold tracking-tight sm:text-6xl">
                Payments infrastructure for every business
              </h1>
              <p className="mt-6 max-w-xl text-lg leading-relaxed text-white/85">
                PayFlow gives you a hosted checkout, an AI fraud engine and a real double-entry ledger behind a single,
                friendly API. Start accepting test payments in minutes.
              </p>
              <div className="mt-8 flex flex-wrap gap-3">
                <Link href="/register" className={buttonClass("primary", "lg", "rounded-full bg-ink! px-7 hover:bg-[#123a63]!")}>
                  Start now
                </Link>
                <Link
                  href="/docs"
                  className="inline-flex h-12 items-center rounded-full bg-white/15 px-7 text-base font-medium text-white ring-1 ring-white/30 hover:bg-white/25"
                >
                  Read the docs
                </Link>
              </div>
            </div>

            <HeroVisual />
          </section>
        </div>
      </div>

      <section className="mx-auto max-w-6xl px-5 py-20 sm:px-8">
        <h2 className="max-w-2xl text-3xl font-semibold tracking-tight text-ink sm:text-4xl">
          Everything you need to get paid, and to trust the numbers
        </h2>
        <p className="mt-4 max-w-2xl text-lg text-slate-600">
          The pieces a payments company runs on, built small enough to read end to end.
        </p>
        <div className="mt-12 grid gap-x-10 gap-y-10 sm:grid-cols-2 lg:grid-cols-3">
          {FEATURES.map((f) => (
            <div key={f.title}>
              <div className="flex size-10 items-center justify-center rounded-xl bg-brand-50 text-brand-600">
                <f.icon className="size-5" />
              </div>
              <h3 className="mt-4 text-base font-semibold text-ink">{f.title}</h3>
              <p className="mt-2 text-[15px] leading-relaxed text-slate-600">{f.body}</p>
            </div>
          ))}
        </div>
      </section>

      <section className="bg-[#0a2540] text-white">
        <div className="mx-auto grid max-w-6xl gap-12 px-5 py-20 sm:px-8 lg:grid-cols-[minmax(0,0.9fr)_minmax(0,1.1fr)]">
          <div>
            <h2 className="text-3xl font-semibold tracking-tight sm:text-4xl">One API call to take a payment</h2>
            <p className="mt-4 text-lg text-slate-300">
              Create a payment from your server with your secret key. Redirect the customer to the checkout URL. That&apos;s the
              whole integration.
            </p>
            <ol className="mt-10 space-y-6">
              {FLOW.map((s, i) => (
                <li key={s.title} className="flex gap-4">
                  <span className="flex size-7 shrink-0 items-center justify-center rounded-full bg-brand-500 text-sm font-semibold">
                    {i + 1}
                  </span>
                  <div>
                    <p className="font-semibold">{s.title}</p>
                    <p className="mt-0.5 text-sm text-slate-400">{s.body}</p>
                  </div>
                </li>
              ))}
            </ol>
            <Link href="/docs" className="mt-10 inline-flex text-sm font-semibold text-[#7fe0ff] hover:text-white">
              Read the integration guide
            </Link>
          </div>
          <div className="min-w-0 space-y-4">
            <CodeBlock title="Create a payment" code={QUICKSTART} className="shadow-2xl" />
            <CodeBlock title="Response · 201 Created" code={RESPONSE} />
          </div>
        </div>
      </section>

      <section className="mx-auto max-w-6xl px-5 py-20 sm:px-8">
        <div className="flex flex-col items-start justify-between gap-8 rounded-3xl bg-canvas p-8 ring-1 ring-slate-200 sm:p-12 lg:flex-row lg:items-center">
          <div>
            <h2 className="text-2xl font-semibold tracking-tight text-ink sm:text-3xl">Ready to take your first test payment?</h2>
            <p className="mt-2 text-slate-600">Create a merchant account, verify your email and grab your API keys.</p>
          </div>
          <div className="flex gap-3">
            <Link href="/register" className={buttonClass("primary", "lg", "rounded-full")}>
              Create account
            </Link>
            <Link href="/login" className={buttonClass("secondary", "lg", "rounded-full")}>
              Sign in
            </Link>
          </div>
        </div>
      </section>

      <SiteFooter />
    </div>
  );
}

/** A still life of the product: the hosted checkout a customer sees. */
function HeroVisual() {
  return (
    <div className="relative mx-auto w-full max-w-md lg:max-w-none" aria-hidden>
      <div className="rounded-2xl bg-white p-6 shadow-[0_30px_60px_-12px_rgba(50,50,93,0.35),0_18px_36px_-18px_rgba(0,0,0,0.4)]">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2">
            <span className="flex size-8 items-center justify-center rounded-lg bg-slate-900 text-xs font-bold text-white">GH</span>
            <span className="text-sm font-semibold text-ink">GalaxyHub</span>
          </div>
          <span className="rounded-full bg-amber-100 px-2 py-0.5 text-[11px] font-semibold text-amber-800">Test mode</span>
        </div>
        <p className="mt-6 text-sm text-slate-500">Galaxy S26 Ultra · 256 GB</p>
        <p className="mt-1 text-4xl font-semibold tracking-tight text-ink tabular">₹1,39,999.00</p>
        <div className="mt-6 grid grid-cols-3 gap-1 rounded-lg bg-slate-100 p-1 text-center text-xs font-medium">
          <span className="flex items-center justify-center gap-1 rounded-md bg-white py-2 text-ink shadow-sm">
            <Smartphone className="size-3.5" /> UPI
          </span>
          <span className="flex items-center justify-center gap-1 py-2 text-slate-500">
            <CreditCard className="size-3.5" /> Card
          </span>
          <span className="flex items-center justify-center gap-1 py-2 text-slate-500">
            <Building2 className="size-3.5" /> Bank
          </span>
        </div>
        <div className="mt-4 rounded-lg border border-slate-300 px-3 py-2.5 text-sm text-ink">success@payflow</div>
        <div className="mt-4 flex h-11 items-center justify-center rounded-lg bg-brand-500 text-sm font-semibold text-white">
          Pay ₹1,39,999.00
        </div>
      </div>
      <div className="absolute -bottom-20 -left-4 hidden w-64 rounded-xl bg-white p-4 shadow-pop ring-1 ring-slate-200 sm:block lg:-left-10">
        <div className="flex items-center justify-between text-xs">
          <span className="font-medium text-slate-500">Fraud check</span>
          <span className="rounded-full bg-emerald-50 px-2 py-0.5 font-semibold text-emerald-700">Allow</span>
        </div>
        <div className="mt-3 h-1.5 overflow-hidden rounded-full bg-slate-100">
          <div className="h-full w-[12%] rounded-full bg-emerald-500" />
        </div>
        <p className="mt-2 text-xs text-slate-500">Risk score 12 · Low</p>
      </div>
    </div>
  );
}

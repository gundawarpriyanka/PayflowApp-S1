"use client";

import { useParams } from "next/navigation";
import { useState } from "react";
import clsx from "clsx";
import { Building2, ChevronDown, Clock, CreditCard, FlaskConical, Lock, Smartphone } from "lucide-react";
import { apiPost, toApiError, safeHttpUrl } from "@/lib/api";
import { useApi, useNow } from "@/lib/hooks";
import {
  BANKS,
  buildConfirmBody,
  formatCardNumber,
  formatExpiry,
  OUTCOME_OPTIONS,
  sessionState,
  TEST_CARDS,
  TEST_UPI_IDS,
  validatePaymentForm,
  withPaymentParams,
  type PaymentForm,
  type SimulatedOutcome,
} from "@/lib/checkout";
import { formatCountdown, formatINR, secondsUntil } from "@/lib/format";
import type { CheckoutSession, ConfirmResult, PaymentMethod } from "@/lib/types";
import { Button, Input, Select, Skeleton } from "@/components/ui/primitives";
import { InlineError } from "@/components/ui/misc";
import { LogoMark } from "@/components/logo";
import { ResultScreen, StaticNotice } from "./result-screen";

const METHODS: { id: PaymentMethod; label: string; icon: React.ComponentType<{ className?: string }> }[] = [
  { id: "UPI", label: "UPI", icon: Smartphone },
  { id: "CARD", label: "Card", icon: CreditCard },
  { id: "NETBANKING", label: "Net banking", icon: Building2 },
];

export function Checkout() {
  const { token } = useParams<{ token: string }>();
  const session = useApi<CheckoutSession>(token ? `/api/v1/checkout/sessions/${encodeURIComponent(token)}` : null);
  const [result, setResult] = useState<ConfirmResult | null>(null);

  if (result) {
    return (
      <Frame testMode>
        <ResultScreen
          status={result.status}
          paymentId={result.payment_id}
          merchantName={session.data?.merchant_name ?? "the store"}
          amount={session.data?.amount}
          failureMessage={result.failure_message}
          redirectUrl={safeHttpUrl(result.redirect_url)}
        />
      </Frame>
    );
  }

  if (session.error && !session.data) {
    const notFound = session.error.status === 404;
    return (
      <Frame>
        <StaticNotice
          tone={notFound ? "neutral" : "error"}
          title={notFound ? "This checkout link isn't valid" : "Checkout is unavailable"}
          body={
            notFound
              ? "Check the link or go back to the store and start the payment again."
              : `${session.error.detail} Your card or account has not been charged.`
          }
          action={notFound ? undefined : { label: "Try again", onClick: session.reload }}
        />
      </Frame>
    );
  }

  if (!session.data) return <CheckoutSkeleton />;

  return <CheckoutBody session={session.data} token={token} onResult={setResult} onStale={session.reload} />;
}

function CheckoutBody({
  session,
  token,
  onResult,
  onStale,
}: {
  session: CheckoutSession;
  token: string;
  onResult: (r: ConfirmResult) => void;
  onStale: () => void;
}) {
  const now = useNow(1000);
  const state = sessionState(session, now);

  if (state.kind === "expired") {
    return (
      <Frame testMode={session.test_mode}>
        <StaticNotice
          tone="neutral"
          icon={Clock}
          title="This checkout has expired"
          body={`Checkout sessions last 15 minutes. Go back to ${session.merchant_name} to start a new payment. You have not been charged.`}
          link={{ label: `Return to ${session.merchant_name}`, href: withPaymentParams(session.cancel_url, session.payment_id, "CANCELLED") }}
        />
      </Frame>
    );
  }

  if (state.kind === "completed") {
    const s = state.status;
    const copy =
      s === "SUCCEEDED"
        ? { tone: "success" as const, title: "This order is already paid", body: "This payment went through. No further action is needed." }
        : s === "FAILED"
          ? { tone: "error" as const, title: "This payment failed", body: session.failure_message ?? "Return to the store to try again." }
          : s === "CANCELLED"
            ? { tone: "neutral" as const, title: "This payment was cancelled", body: "Return to the store to start a new payment." }
            : { tone: "neutral" as const, title: "This payment is being processed", body: "We'll let the store know as soon as the bank confirms it." };
    const target = s === "CANCELLED" ? session.cancel_url : session.return_url;
    return (
      <Frame testMode={session.test_mode}>
        <StaticNotice
          tone={copy.tone}
          title={copy.title}
          body={copy.body}
          meta={`Payment ${session.payment_id}`}
          link={{ label: `Return to ${session.merchant_name}`, href: withPaymentParams(target, session.payment_id, s) }}
        />
      </Frame>
    );
  }

  return (
    <Frame testMode={session.test_mode}>
      <div className="grid overflow-hidden rounded-2xl bg-white shadow-pop ring-1 ring-slate-200/70 md:grid-cols-[minmax(0,1fr)_minmax(0,1.15fr)]">
        <OrderSummary session={session} secondsLeft={secondsUntil(session.expires_at, now)} />
        <PaymentPanel session={session} token={token} onResult={onResult} onStale={onStale} />
      </div>
    </Frame>
  );
}

function OrderSummary({ session, secondsLeft }: { session: CheckoutSession; secondsLeft: number }) {
  const initials = session.merchant_name
    .split(/\s+/)
    .map((w) => w[0])
    .join("")
    .slice(0, 2)
    .toUpperCase();
  return (
    <section className="border-b border-slate-200 bg-slate-50/70 p-6 sm:p-8 md:border-r md:border-b-0" aria-label="Order summary">
      <div className="flex items-center gap-3">
        <span className="flex size-10 items-center justify-center rounded-xl bg-ink text-sm font-bold text-white">{initials || "?"}</span>
        <div className="min-w-0">
          <p className="truncate font-semibold text-ink">{session.merchant_name}</p>
          <p className="text-xs text-slate-500">Secure checkout</p>
        </div>
      </div>

      <p className="mt-8 text-sm text-slate-500">Amount to pay</p>
      <p className="mt-1 text-4xl font-semibold tracking-tight text-ink tabular sm:text-[2.75rem]">{formatINR(session.amount)}</p>

      <dl className="mt-8 space-y-3 text-sm">
        <div className="flex justify-between gap-4">
          <dt className="text-slate-500">Order</dt>
          <dd className="truncate font-mono text-[13px] text-ink">{session.order_id}</dd>
        </div>
        {session.description && (
          <div className="flex justify-between gap-4">
            <dt className="shrink-0 text-slate-500">Description</dt>
            <dd className="text-right text-ink">{session.description}</dd>
          </div>
        )}
        <div className="flex justify-between gap-4 border-t border-slate-200 pt-3">
          <dt className="font-medium text-slate-700">Total</dt>
          <dd className="font-semibold text-ink tabular">{formatINR(session.amount)}</dd>
        </div>
      </dl>

      <p
        className={clsx(
          "mt-8 inline-flex items-center gap-1.5 rounded-full px-2.5 py-1 text-xs font-medium tabular",
          secondsLeft < 120 ? "bg-amber-100 text-amber-800" : "bg-slate-200/60 text-slate-600",
        )}
      >
        <Clock className="size-3.5" /> Session expires in {formatCountdown(secondsLeft)}
      </p>
    </section>
  );
}

function PaymentPanel({
  session,
  token,
  onResult,
  onStale,
}: {
  session: CheckoutSession;
  token: string;
  onResult: (r: ConfirmResult) => void;
  onStale: () => void;
}) {
  const [form, setForm] = useState<PaymentForm>({
    method: "UPI",
    upiId: "",
    cardNumber: "",
    cardExpiry: "",
    cardCvc: "",
    bankCode: "",
  });
  const [outcome, setOutcome] = useState<"" | SimulatedOutcome>("");
  const [error, setError] = useState<string | null>(null);
  const [processing, setProcessing] = useState(false);
  const [cancelling, setCancelling] = useState(false);
  const busy = processing || cancelling;
  const base = `/api/v1/checkout/sessions/${encodeURIComponent(token)}`;

  const update = (patch: Partial<PaymentForm>) => {
    setForm((f) => ({ ...f, ...patch }));
    setError(null);
  };

  async function pay(e: React.FormEvent) {
    e.preventDefault();
    const invalid = validatePaymentForm(form);
    if (invalid) {
      setError(invalid);
      return;
    }
    setProcessing(true);
    setError(null);
    try {
      onResult(await apiPost<ConfirmResult>(`${base}/confirm`, buildConfirmBody(form, outcome)));
    } catch (err) {
      const e2 = toApiError(err);
      setProcessing(false);
      if (e2.status === 409 || e2.status === 404 || e2.status === 410) {
        onStale(); // session moved on (paid elsewhere, expired, cancelled): show its real state
        return;
      }
      setError(e2.detail);
    }
  }

  async function cancel() {
    setCancelling(true);
    setError(null);
    try {
      const r = await apiPost<{ payment_id: string; status: "CANCELLED"; redirect_url: string | null }>(`${base}/cancel`);
      const target = safeHttpUrl(r.redirect_url) ?? withPaymentParams(session.cancel_url, session.payment_id, "CANCELLED");
      if (target) window.location.replace(target);
      else onResult({ payment_id: r.payment_id, status: "CANCELLED", failure_code: null, failure_message: null, redirect_url: null });
    } catch (err) {
      const e2 = toApiError(err);
      setCancelling(false);
      if (e2.status === 409) onStale();
      else setError(e2.detail);
    }
  }

  return (
    <section className="p-6 sm:p-8" aria-label="Payment details">
      <h1 className="text-lg font-semibold text-ink">Pay with</h1>

      <div role="tablist" aria-label="Payment method" className="mt-4 grid grid-cols-3 gap-1 rounded-xl bg-slate-100 p-1">
        {METHODS.map((m) => {
          const active = form.method === m.id;
          return (
            <button
              key={m.id}
              type="button"
              role="tab"
              aria-selected={active}
              disabled={busy}
              onClick={() => update({ method: m.id })}
              className={clsx(
                "flex flex-col items-center justify-center gap-1 rounded-lg px-2 py-2.5 text-xs font-medium transition-all sm:flex-row sm:gap-1.5 sm:text-sm",
                active ? "bg-white text-ink shadow-sm" : "text-slate-500 hover:text-slate-700",
              )}
            >
              <m.icon className={clsx("size-4", active && "text-brand-500")} />
              {m.label}
            </button>
          );
        })}
      </div>

      <form onSubmit={pay} className="mt-6 space-y-4" noValidate>
        <fieldset disabled={busy} className="space-y-4">
          {form.method === "UPI" && (
            <div>
              <label htmlFor="upi" className="mb-1.5 block text-sm font-medium text-slate-700">
                UPI ID
              </label>
              <Input
                id="upi"
                inputMode="email"
                autoComplete="off"
                autoCapitalize="none"
                spellCheck={false}
                placeholder="yourname@bank"
                value={form.upiId}
                onChange={(e) => update({ upiId: e.target.value })}
                className="h-12 text-base"
              />
              <TestChips values={TEST_UPI_IDS.map((u) => ({ value: u.value, label: u.value, hint: u.outcome }))} onPick={(v) => update({ upiId: v })} />
            </div>
          )}

          {form.method === "CARD" && (
            <div>
              <label htmlFor="card" className="mb-1.5 block text-sm font-medium text-slate-700">
                Card information
              </label>
              <div className="overflow-hidden rounded-lg border border-slate-300 shadow-sm focus-within:border-brand-500 focus-within:ring-3 focus-within:ring-brand-500/15">
                <input
                  id="card"
                  inputMode="numeric"
                  autoComplete="cc-number"
                  placeholder="1234 1234 1234 1234"
                  value={form.cardNumber}
                  onChange={(e) => update({ cardNumber: formatCardNumber(e.target.value) })}
                  className="block h-12 w-full border-b border-slate-200 px-3 text-base text-ink tabular placeholder:text-slate-400 focus:outline-none"
                  aria-label="Card number"
                />
                <div className="grid grid-cols-2">
                  <input
                    inputMode="numeric"
                    autoComplete="cc-exp"
                    placeholder="MM / YY"
                    value={form.cardExpiry}
                    onChange={(e) => update({ cardExpiry: formatExpiry(e.target.value) })}
                    className="block h-12 w-full border-r border-slate-200 px-3 text-base text-ink tabular placeholder:text-slate-400 focus:outline-none"
                    aria-label="Expiry date"
                  />
                  <input
                    inputMode="numeric"
                    autoComplete="cc-csc"
                    placeholder="CVC"
                    maxLength={4}
                    value={form.cardCvc}
                    onChange={(e) => update({ cardCvc: e.target.value.replace(/\D/g, "").slice(0, 4) })}
                    className="block h-12 w-full px-3 text-base text-ink tabular placeholder:text-slate-400 focus:outline-none"
                    aria-label="CVC"
                  />
                </div>
              </div>
              <TestChips
                values={TEST_CARDS.map((c) => ({ value: c.number, label: `•••• ${c.number.slice(-4)}`, hint: c.outcome }))}
                onPick={(v) =>
                  update({
                    cardNumber: formatCardNumber(v),
                    cardExpiry: form.cardExpiry || "12/30",
                    cardCvc: form.cardCvc || "123",
                  })
                }
              />
            </div>
          )}

          {form.method === "NETBANKING" && (
            <div>
              <p className="mb-1.5 block text-sm font-medium text-slate-700">Choose your bank</p>
              <div className="grid grid-cols-2 gap-2" role="radiogroup" aria-label="Bank">
                {BANKS.map((b) => (
                  <button
                    key={b.code}
                    type="button"
                    role="radio"
                    aria-checked={form.bankCode === b.code}
                    onClick={() => update({ bankCode: b.code })}
                    className={clsx(
                      "flex items-center gap-2 rounded-lg border px-3 py-2.5 text-left text-sm transition-colors",
                      form.bankCode === b.code
                        ? "border-brand-500 bg-brand-50 text-ink ring-1 ring-brand-500"
                        : "border-slate-300 text-slate-700 hover:border-slate-400",
                    )}
                  >
                    <span className="flex size-7 shrink-0 items-center justify-center rounded-md bg-slate-100 text-[10px] font-bold text-slate-600">
                      {b.code.slice(0, 4)}
                    </span>
                    <span className="truncate">{b.name}</span>
                  </button>
                ))}
              </div>
            </div>
          )}

          {session.test_mode && (
            <div>
              <label htmlFor="outcome" className="mb-1.5 flex items-center gap-1.5 text-sm font-medium text-slate-700">
                <FlaskConical className="size-3.5 text-amber-600" /> Test outcome <span className="font-normal text-slate-400">(optional)</span>
              </label>
              <Select id="outcome" value={outcome} onChange={(e) => setOutcome(e.target.value as "" | SimulatedOutcome)}>
                {OUTCOME_OPTIONS.map((o) => (
                  <option key={o.value} value={o.value}>
                    {o.label}
                  </option>
                ))}
              </Select>
            </div>
          )}
        </fieldset>

        <InlineError message={error} />

        <Button type="submit" size="lg" className="h-13 w-full rounded-xl text-base" loading={processing} disabled={cancelling}>
          {processing ? "Processing payment…" : `Pay ${formatINR(session.amount)}`}
        </Button>
        {processing && <p className="text-center text-xs text-slate-500">Don&apos;t close or refresh this page.</p>}
      </form>

      <div className="mt-5 flex items-center justify-between text-sm">
        <button
          type="button"
          onClick={cancel}
          disabled={busy}
          className="font-medium text-slate-500 hover:text-ink disabled:cursor-not-allowed disabled:opacity-50"
        >
          {cancelling ? "Cancelling…" : `Cancel and return to ${session.merchant_name}`}
        </button>
      </div>
    </section>
  );
}

function TestChips({ values, onPick }: { values: { value: string; label: string; hint: string }[]; onPick: (v: string) => void }) {
  return (
    <div className="mt-2 flex flex-wrap gap-1.5" aria-label="Test values">
      {values.map((v) => (
        <button
          key={v.value}
          type="button"
          title={v.hint}
          onClick={() => onPick(v.value)}
          className="rounded-full border border-dashed border-amber-300 bg-amber-50/60 px-2.5 py-1 font-mono text-[11px] text-amber-900 hover:bg-amber-100"
        >
          {v.label}
        </button>
      ))}
    </div>
  );
}

function TestModeBanner() {
  return (
    <div className="border-b border-amber-200 bg-amber-50">
      <details className="group mx-auto max-w-4xl px-4 py-2.5 text-sm text-amber-900 sm:px-6">
        <summary className="flex cursor-pointer list-none items-center justify-center gap-2 font-medium">
          <FlaskConical className="size-4" />
          Test mode – no real money moves. Use the test values.
          <ChevronDown className="size-4 transition-transform group-open:rotate-180" />
        </summary>
        <div className="mt-3 grid gap-4 pb-1 text-xs sm:grid-cols-3">
          <div>
            <p className="mb-1 font-semibold">UPI</p>
            <ul className="space-y-0.5">
              {TEST_UPI_IDS.map((u) => (
                <li key={u.value}>
                  <span className="font-mono">{u.value}</span> – {u.outcome.toLowerCase()}
                </li>
              ))}
            </ul>
          </div>
          <div>
            <p className="mb-1 font-semibold">Cards (any future expiry, any CVC)</p>
            <ul className="space-y-0.5">
              {TEST_CARDS.map((c) => (
                <li key={c.number}>
                  <span className="font-mono">{c.number}</span> – {c.outcome.toLowerCase()}
                </li>
              ))}
            </ul>
          </div>
          <div>
            <p className="mb-1 font-semibold">Net banking</p>
            <p>Any bank succeeds. Pick a test outcome to simulate failure, pending or timeout.</p>
          </div>
        </div>
      </details>
    </div>
  );
}

function Frame({ children, testMode = true }: { children: React.ReactNode; testMode?: boolean }) {
  return (
    <div className="flex min-h-screen flex-col bg-canvas">
      {testMode && <TestModeBanner />}
      <main className="mx-auto flex w-full max-w-4xl flex-1 flex-col justify-center px-3 py-6 sm:px-6 sm:py-12">{children}</main>
      <footer className="flex items-center justify-center gap-2 pb-8 text-xs text-slate-500">
        <Lock className="size-3.5" /> Secured by
        <span className="inline-flex items-center gap-1 font-semibold text-slate-700">
          <LogoMark className="size-4" /> PayFlow
        </span>
      </footer>
    </div>
  );
}

export function CheckoutSkeleton() {
  return (
    <div className="flex min-h-screen flex-col bg-canvas">
      <main className="mx-auto w-full max-w-4xl px-3 py-6 sm:px-6 sm:py-12">
        <div className="grid overflow-hidden rounded-2xl bg-white shadow-pop ring-1 ring-slate-200/70 md:grid-cols-[minmax(0,1fr)_minmax(0,1.15fr)]">
          <div className="space-y-4 border-b border-slate-200 bg-slate-50/70 p-8 md:border-r md:border-b-0">
            <Skeleton className="h-10 w-40" />
            <Skeleton className="mt-6 h-4 w-24" />
            <Skeleton className="h-11 w-56" />
            <Skeleton className="mt-6 h-4 w-full" />
            <Skeleton className="h-4 w-3/4" />
          </div>
          <div className="space-y-4 p-8">
            <Skeleton className="h-6 w-24" />
            <Skeleton className="h-12 w-full" />
            <Skeleton className="h-12 w-full" />
            <Skeleton className="h-12 w-full" />
          </div>
        </div>
      </main>
    </div>
  );
}

"use client";

import clsx from "clsx";
import { ArrowRight, Bot, CircleCheck, CircleDot, CircleX, Hourglass, Search } from "lucide-react";
import { formatDateTime, formatINR, formatMethod, humanize } from "@/lib/format";
import type { Granularity, Payment, PaymentFact, StatusHistoryItem, Transaction } from "@/lib/types";
import { StatusBadge } from "./ui/badge";
import type { Column } from "./ui/data-table";
import { Input, Mono, Select } from "./ui/primitives";

export const PAYMENT_STATUSES = ["REQUIRES_PAYMENT_METHOD", "PROCESSING", "PENDING", "SUCCEEDED", "FAILED", "CANCELLED"];

export function paymentColumns(opts: { showMerchant?: boolean } = {}): Column<Payment>[] {
  const cols: Column<Payment>[] = [
    { header: "Amount", cell: (p) => <span className="font-semibold text-ink tabular">{formatINR(p.amount)}</span> },
    { header: "Status", cell: (p) => <StatusBadge status={p.status} /> },
    { header: "Payment ID", cell: (p) => <Mono className="text-slate-600">{p.payment_id}</Mono> },
    { header: "Order", cell: (p) => <span className="text-slate-700">{p.order_id}</span>, hideOnMobile: true },
    { header: "Customer", cell: (p) => <span className="text-slate-600">{p.customer_id}</span>, hideOnMobile: true },
    {
      header: "Risk",
      cell: (p) => (p.fraud?.risk_level ? <StatusBadge status={p.fraud.risk_level} /> : <span className="text-slate-400">—</span>),
      hideOnMobile: true,
    },
    { header: "Created", cell: (p) => <span className="text-slate-500">{formatDateTime(p.created_at)}</span>, align: "right" },
  ];
  if (opts.showMerchant) {
    cols.splice(3, 0, { header: "Merchant", cell: (p) => <Mono className="text-slate-600">{p.merchant_id}</Mono>, hideOnMobile: true });
  }
  return cols;
}

export const factColumns: Column<PaymentFact>[] = [
  { header: "Amount", cell: (p) => <span className="font-semibold text-ink tabular">{formatINR(p.amount)}</span> },
  { header: "Status", cell: (p) => <StatusBadge status={p.status} /> },
  { header: "Payment ID", cell: (p) => <Mono className="text-slate-600">{p.payment_id}</Mono> },
  { header: "Method", cell: (p) => <span className="text-slate-600">{formatMethod(p.payment_method)}</span>, hideOnMobile: true },
  { header: "Risk", cell: (p) => <StatusBadge status={p.risk_level} />, hideOnMobile: true },
  { header: "Created", cell: (p) => <span className="text-slate-500">{formatDateTime(p.created_at)}</span>, align: "right" },
];

export function transactionColumns(opts: { showMerchant?: boolean } = {}): Column<Transaction>[] {
  const cols: Column<Transaction>[] = [
    { header: "Amount", cell: (t) => <span className="font-semibold text-ink tabular">{formatINR(t.amount)}</span> },
    { header: "Status", cell: (t) => <StatusBadge status={t.status} /> },
    { header: "Transaction", cell: (t) => <Mono className="text-slate-600">{t.txn_id}</Mono> },
    {
      header: "Method",
      cell: (t) => (
        <span className="text-slate-700">
          {formatMethod(t.payment_method)}
          {t.method_detail && <span className="ml-1.5 text-slate-400">{t.method_detail}</span>}
        </span>
      ),
    },
    { header: "Payment", cell: (t) => <Mono className="text-slate-500">{t.payment_id}</Mono>, hideOnMobile: true },
    { header: "Failure", cell: (t) => <span className="text-slate-500">{t.failure_code ? humanize(t.failure_code) : "—"}</span>, hideOnMobile: true },
    { header: "Created", cell: (t) => <span className="text-slate-500">{formatDateTime(t.created_at)}</span>, align: "right" },
  ];
  if (opts.showMerchant) cols.splice(4, 0, { header: "Merchant", cell: (t) => <Mono className="text-slate-600">{t.merchant_id}</Mono>, hideOnMobile: true });
  return cols;
}

export function SearchInput({ value, onChange, placeholder }: { value: string; onChange: (v: string) => void; placeholder: string }) {
  return (
    <div className="relative min-w-[220px] flex-1">
      <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-slate-400" />
      <Input value={value} onChange={(e) => onChange(e.target.value)} placeholder={placeholder} className="pl-9" aria-label={placeholder} />
    </div>
  );
}

export function StatusSelect({
  value,
  onChange,
  options = PAYMENT_STATUSES,
  allLabel = "All statuses",
  label = "Status",
}: {
  value: string;
  onChange: (v: string) => void;
  options?: string[];
  allLabel?: string;
  label?: string;
}) {
  return (
    <Select value={value} onChange={(e) => onChange(e.target.value)} className="w-auto min-w-[170px]" aria-label={label}>
      <option value="">{allLabel}</option>
      {options.map((s) => (
        <option key={s} value={s}>
          {s === "REQUIRES_PAYMENT_METHOD" ? "Awaiting payment" : humanize(s)}
        </option>
      ))}
    </Select>
  );
}

export function DateRange({
  from,
  to,
  onChange,
}: {
  from: string;
  to: string;
  onChange: (r: { from: string; to: string }) => void;
}) {
  return (
    <div className="flex items-center gap-2">
      <Input type="date" value={from} max={to || undefined} onChange={(e) => onChange({ from: e.target.value, to })} className="w-auto" aria-label="From date" />
      <span className="text-sm text-slate-400">to</span>
      <Input type="date" value={to} min={from || undefined} onChange={(e) => onChange({ from, to: e.target.value })} className="w-auto" aria-label="To date" />
    </div>
  );
}

export function FilterBar({ children }: { children: React.ReactNode }) {
  return <div className="flex flex-wrap items-center gap-2 border-b border-slate-100 px-5 py-3">{children}</div>;
}

export function GranularityToggle({ value, onChange }: { value: Granularity; onChange: (g: Granularity) => void }) {
  const opts: { v: Granularity; label: string }[] = [
    { v: "day", label: "Day" },
    { v: "week", label: "Week" },
    { v: "month", label: "Month" },
  ];
  return (
    <div className="inline-flex rounded-lg bg-slate-100 p-0.5" role="group" aria-label="Group revenue by">
      {opts.map((o) => (
        <button
          key={o.v}
          type="button"
          aria-pressed={value === o.v}
          onClick={() => onChange(o.v)}
          className={clsx(
            "rounded-md px-3 py-1 text-xs font-medium transition-colors",
            value === o.v ? "bg-white text-ink shadow-sm" : "text-slate-500 hover:text-slate-700",
          )}
        >
          {o.label}
        </button>
      ))}
    </div>
  );
}

const ACTOR_LABEL: Record<string, string> = {
  SYSTEM: "PayFlow",
  CUSTOMER: "Customer",
  MERCHANT: "Merchant",
  ADMIN: "Admin",
  RECONCILER: "Reconciler",
};

function timelineIcon(status: string) {
  if (status === "SUCCEEDED") return <CircleCheck className="size-4 text-emerald-600" />;
  if (status === "FAILED") return <CircleX className="size-4 text-rose-600" />;
  if (status === "PENDING") return <Hourglass className="size-4 text-amber-600" />;
  if (status === "CANCELLED") return <CircleX className="size-4 text-slate-400" />;
  return <CircleDot className="size-4 text-sky-600" />;
}

export function StatusTimeline({ items }: { items: StatusHistoryItem[] }) {
  if (!items.length) return <p className="px-5 py-6 text-sm text-slate-400">No status changes recorded yet.</p>;
  const sorted = [...items].sort((a, b) => Date.parse(a.created_at) - Date.parse(b.created_at));
  return (
    <ol className="px-5 py-4">
      {sorted.map((h, i) => (
        <li key={i} className="relative flex gap-3 pb-5 last:pb-0">
          {i < sorted.length - 1 && <span className="absolute top-6 bottom-0 left-[9px] w-px bg-slate-200" aria-hidden />}
          <span className="relative mt-0.5 flex size-5 items-center justify-center rounded-full bg-white">{timelineIcon(h.to_status)}</span>
          <div className="min-w-0 flex-1">
            <div className="flex flex-wrap items-center gap-x-2 gap-y-1 text-sm">
              {h.from_status ? (
                <>
                  <span className="text-slate-500">{humanize(h.from_status)}</span>
                  <ArrowRight className="size-3.5 text-slate-400" />
                </>
              ) : null}
              <span className="font-medium text-ink">{humanize(h.to_status)}</span>
            </div>
            <p className="mt-0.5 text-xs text-slate-500">
              {formatDateTime(h.created_at)} · {ACTOR_LABEL[h.actor] ?? humanize(h.actor)}
              {h.reason ? ` · ${humanize(h.reason)}` : ""}
            </p>
          </div>
        </li>
      ))}
    </ol>
  );
}

export function RiskMeter({ score }: { score: number | null | undefined }) {
  const s = typeof score === "number" ? Math.max(0, Math.min(100, score)) : null;
  const color = s === null ? "bg-slate-300" : s >= 75 ? "bg-rose-500" : s >= 40 ? "bg-amber-500" : "bg-emerald-500";
  return (
    <div>
      <div className="flex items-baseline justify-between">
        <span className="text-3xl font-semibold text-ink tabular">{s ?? "—"}</span>
        <span className="text-xs text-slate-400">of 100</span>
      </div>
      <div className="mt-2 h-2 overflow-hidden rounded-full bg-slate-100">
        <div className={clsx("h-full rounded-full", color)} style={{ width: `${s ?? 0}%` }} />
      </div>
      <div className="mt-1 flex justify-between text-[11px] text-slate-400">
        <span>Low</span>
        <span>Medium 40</span>
        <span>High 75</span>
      </div>
    </div>
  );
}

export function FraudPanel({ payment }: { payment: Payment }) {
  const f = payment.fraud;
  return (
    <div className="space-y-5 px-5 py-4">
      <div className="flex items-start gap-3 rounded-lg bg-brand-50/60 p-3 text-xs text-brand-900 ring-1 ring-brand-100">
        <Bot className="mt-0.5 size-4 shrink-0 text-brand-500" />
        Scored at checkout by PayFlow rules plus an AI model. The AI can only raise a score; the decision is always made by
        deterministic policy.
      </div>
      <RiskMeter score={f?.risk_score} />
      <dl className="grid grid-cols-2 gap-3 text-sm">
        <div>
          <dt className="text-xs text-slate-500">Risk level</dt>
          <dd className="mt-1">
            <StatusBadge status={f?.risk_level} />
          </dd>
        </div>
        <div>
          <dt className="text-xs text-slate-500">Decision</dt>
          <dd className="mt-1">
            <StatusBadge status={f?.decision} />
          </dd>
        </div>
        <div className="col-span-2">
          <dt className="text-xs text-slate-500">Funds</dt>
          <dd className="mt-1 flex items-center gap-2">
            {f?.fraud_status && f.fraud_status !== "NONE" && <StatusBadge status={f.fraud_status} />}
            <span className="text-xs text-slate-500">
              {f?.fraud_status === "HELD" && "Held until a PayFlow analyst reviews this payment."}
              {f?.fraud_status === "APPROVED" && "Released to your available balance after review."}
              {f?.fraud_status === "REJECTED" && "Reversed after review. Not paid out."}
              {(!f?.fraud_status || f.fraud_status === "NONE") && (payment.status === "SUCCEEDED" ? "Credited to your available balance." : "No funds moved.")}
            </span>
          </dd>
        </div>
      </dl>
    </div>
  );
}

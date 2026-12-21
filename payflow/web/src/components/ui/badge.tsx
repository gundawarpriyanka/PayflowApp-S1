import clsx from "clsx";
import { humanize } from "@/lib/format";

export type Tone = "green" | "red" | "amber" | "gray" | "blue" | "violet";

const toneClass: Record<Tone, string> = {
  green: "bg-emerald-50 text-emerald-700 ring-emerald-600/20",
  red: "bg-rose-50 text-rose-700 ring-rose-600/20",
  amber: "bg-amber-50 text-amber-800 ring-amber-600/25",
  gray: "bg-slate-100 text-slate-600 ring-slate-500/20",
  blue: "bg-sky-50 text-sky-700 ring-sky-600/20",
  violet: "bg-brand-50 text-brand-700 ring-brand-500/25",
};

const dotClass: Record<Tone, string> = {
  green: "bg-emerald-500",
  red: "bg-rose-500",
  amber: "bg-amber-500",
  gray: "bg-slate-400",
  blue: "bg-sky-500",
  violet: "bg-brand-500",
};

/** One mapping for every status-like value in PayFlow (payments, fraud, merchants, keys…). */
const STATUS_TONES: Record<string, Tone> = {
  // payments / attempts
  SUCCEEDED: "green",
  FAILED: "red",
  PENDING: "amber",
  CANCELLED: "gray",
  REQUIRES_PAYMENT_METHOD: "blue",
  PROCESSING: "blue",
  CREATED: "blue",
  // fraud decisions & levels
  ALLOW: "green",
  REVIEW: "amber",
  BLOCK: "red",
  LOW: "green",
  MEDIUM: "amber",
  HIGH: "red",
  UNKNOWN: "gray",
  // fraud status / review status
  NONE: "gray",
  HELD: "amber",
  APPROVED: "green",
  REJECTED: "red",
  // merchants
  ACTIVE: "green",
  PENDING_VERIFICATION: "amber",
  REGISTERED: "blue",
  SUSPENDED: "red",
  // keys / webhooks / payouts
  REVOKED: "gray",
  DISABLED: "gray",
  PAID: "green",
  // ledger entry types
  PAYMENT_CREDIT: "green",
  HOLD_RELEASE: "blue",
  HOLD_REVERSAL: "red",
  PAYOUT: "violet",
  // AI status
  OK: "green",
  TIMEOUT: "amber",
  ERROR: "red",
  SKIPPED: "gray",
};

export function toneFor(status: string | null | undefined): Tone {
  if (!status) return "gray";
  return STATUS_TONES[status.toUpperCase()] ?? "gray";
}

const LABELS: Record<string, string> = {
  REQUIRES_PAYMENT_METHOD: "Awaiting payment",
  SUCCEEDED: "Succeeded",
  NETBANKING: "Net banking",
  UPI: "UPI",
};

export function statusLabel(status: string): string {
  return LABELS[status] ?? humanize(status);
}

export function Badge({ tone = "gray", children, dot = true, className }: { tone?: Tone; children: React.ReactNode; dot?: boolean; className?: string }) {
  return (
    <span
      className={clsx(
        "inline-flex items-center gap-1.5 rounded-full px-2 py-0.5 text-xs font-medium whitespace-nowrap ring-1 ring-inset",
        toneClass[tone],
        className,
      )}
    >
      {dot && <span className={clsx("size-1.5 rounded-full", dotClass[tone])} aria-hidden />}
      {children}
    </span>
  );
}

export function StatusBadge({ status, className }: { status: string | null | undefined; className?: string }) {
  if (!status) return <span className="text-slate-400">—</span>;
  return (
    <Badge tone={toneFor(status)} className={className}>
      {statusLabel(status)}
    </Badge>
  );
}

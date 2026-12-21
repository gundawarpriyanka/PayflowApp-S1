"use client";

import { useEffect, useState } from "react";
import clsx from "clsx";
import { CircleCheck, CircleX, Clock, Hourglass } from "lucide-react";
import { resultViewFor } from "@/lib/checkout";
import { formatINR } from "@/lib/format";
import { useNow } from "@/lib/hooks";
import type { PaymentStatus } from "@/lib/types";
import { Button, Spinner } from "@/components/ui/primitives";

function SuccessCheck() {
  return (
    <svg viewBox="0 0 52 52" className="check-badge size-20" aria-hidden>
      <circle cx="26" cy="26" r="25" fill="#ecfdf5" />
      <circle className="check-circle" cx="26" cy="26" r="25" fill="none" stroke="#10b981" strokeWidth="2" />
      <path className="check-mark" fill="none" stroke="#10b981" strokeWidth="3.5" strokeLinecap="round" strokeLinejoin="round" d="M15 27l7 7 15-15" />
    </svg>
  );
}

function replaceLocation(url: string) {
  window.location.replace(url);
}

/** The screen shown after confirm: outcome + visible countdown + automatic return to the merchant. */
export function ResultScreen({
  status,
  paymentId,
  merchantName,
  amount,
  failureMessage,
  redirectUrl,
  navigate = replaceLocation,
}: {
  status: PaymentStatus;
  paymentId: string;
  merchantName: string;
  amount?: number;
  failureMessage?: string | null;
  redirectUrl: string | null;
  /** Injected in tests; defaults to a full-page redirect that replaces the checkout in history. */
  navigate?: (url: string) => void;
}) {
  const view = resultViewFor(status);
  const [deadline] = useState(() => Date.now() + view.redirectAfter * 1000);
  const now = useNow(200);
  const remaining = Math.max(0, Math.ceil((deadline - now) / 1000));

  useEffect(() => {
    if (!redirectUrl) return;
    const t = setTimeout(() => navigate(redirectUrl), view.redirectAfter * 1000);
    return () => clearTimeout(t);
  }, [redirectUrl, view.redirectAfter, navigate]);

  const goNow = () => redirectUrl && navigate(redirectUrl);

  return (
    <div className="mx-auto w-full max-w-md animate-pop-in rounded-2xl bg-white p-8 text-center shadow-pop ring-1 ring-slate-200/70" role="status" aria-live="polite">
      <div className="flex justify-center">
        {view.kind === "success" && <SuccessCheck />}
        {view.kind === "failed" && (
          <div className="flex size-20 items-center justify-center rounded-full bg-rose-50 text-rose-500">
            <CircleX className="size-10" strokeWidth={1.6} />
          </div>
        )}
        {view.kind === "pending" && (
          <div className="flex size-20 items-center justify-center rounded-full bg-amber-50 text-amber-500">
            <Hourglass className="size-9" strokeWidth={1.6} />
          </div>
        )}
        {view.kind === "cancelled" && (
          <div className="flex size-20 items-center justify-center rounded-full bg-slate-100 text-slate-500">
            <Clock className="size-9" strokeWidth={1.6} />
          </div>
        )}
      </div>

      <h1 className="mt-5 text-2xl font-semibold tracking-tight text-ink">{view.title}</h1>
      {amount !== undefined && view.kind === "success" && (
        <p className="mt-1 text-lg font-medium text-slate-700 tabular">{formatINR(amount)} paid to {merchantName}</p>
      )}
      <p className="mt-2 text-sm text-slate-500">
        {view.kind === "success" && "Your payment went through. A confirmation is on its way from the store."}
        {view.kind === "failed" && (failureMessage || "Your payment was declined. You have not been charged.")}
        {view.kind === "pending" && "Your bank hasn't confirmed the payment yet. The store will update your order once it does."}
        {view.kind === "cancelled" && "You cancelled the payment. You have not been charged."}
      </p>

      <div className="mt-5 inline-flex items-center gap-2 rounded-lg bg-slate-50 px-3 py-1.5 text-xs text-slate-500 ring-1 ring-slate-200">
        Payment ID <span className="font-mono text-ink">{paymentId}</span>
      </div>

      {redirectUrl ? (
        <div className="mt-8">
          <div className="flex items-center justify-center gap-2 text-sm text-slate-600">
            <Spinner className="size-4" />
            <span className="tabular">
              {remaining > 0 ? `Returning to ${merchantName} in ${remaining}s…` : `Returning to ${merchantName}…`}
            </span>
          </div>
          <div className="mx-auto mt-3 h-1 w-48 overflow-hidden rounded-full bg-slate-100">
            <div
              className={clsx("countdown-bar h-full rounded-full", view.kind === "success" ? "bg-emerald-500" : "bg-brand-500")}
              style={{ animationDuration: `${Math.max(view.redirectAfter, 0.1)}s` }}
            />
          </div>
          <Button size="lg" variant={view.kind === "success" ? "primary" : "secondary"} className="mt-6 w-full" onClick={goNow}>
            Return now
          </Button>
        </div>
      ) : (
        <p className="mt-8 text-sm text-slate-500">You can close this window.</p>
      )}
    </div>
  );
}

/** Non-interactive outcome for sessions that can't be paid (invalid, expired, already completed). */
export function StaticNotice({
  tone,
  title,
  body,
  meta,
  icon: Icon,
  link,
  action,
}: {
  tone: "success" | "error" | "neutral";
  title: string;
  body: string;
  meta?: string;
  icon?: React.ComponentType<{ className?: string }>;
  link?: { label: string; href: string | null };
  action?: { label: string; onClick: () => void };
}) {
  const DefaultIcon = tone === "success" ? CircleCheck : tone === "error" ? CircleX : Clock;
  const I = Icon ?? DefaultIcon;
  return (
    <div className="mx-auto w-full max-w-md rounded-2xl bg-white p-8 text-center shadow-pop ring-1 ring-slate-200/70">
      <div
        className={clsx(
          "mx-auto flex size-14 items-center justify-center rounded-full",
          tone === "success" && "bg-emerald-50 text-emerald-600",
          tone === "error" && "bg-rose-50 text-rose-600",
          tone === "neutral" && "bg-slate-100 text-slate-500",
        )}
      >
        <I className="size-7" />
      </div>
      <h1 className="mt-4 text-xl font-semibold text-ink">{title}</h1>
      <p className="mt-2 text-sm text-slate-500">{body}</p>
      {meta && <p className="mt-3 font-mono text-xs text-slate-400">{meta}</p>}
      {link?.href && (
        <a
          href={link.href}
          className="mt-6 inline-flex h-11 w-full items-center justify-center rounded-lg bg-brand-500 px-5 text-sm font-medium text-white hover:bg-brand-600"
        >
          {link.label}
        </a>
      )}
      {action && (
        <Button className="mt-6 w-full" size="lg" variant="secondary" onClick={action.onClick}>
          {action.label}
        </Button>
      )}
    </div>
  );
}

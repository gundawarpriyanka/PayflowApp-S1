"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { CircleCheck, CircleX, MailCheck } from "lucide-react";
import { apiPost, toApiError } from "@/lib/api";
import { buttonClass, Spinner } from "@/components/ui/primitives";

type State = { kind: "verifying" } | { kind: "done"; merchantId: string } | { kind: "error"; message: string };

export function VerifyEmail() {
  const token = useSearchParams().get("token");
  const [state, setState] = useState<State>({ kind: "verifying" });
  const started = useRef(false);

  useEffect(() => {
    if (!token || started.current) return; // tokens are single-use: never send twice (React dev double effects)
    started.current = true;
    apiPost<{ merchant_id: string; status: string }>("/api/v1/auth/verify-email", { token }).then(
      (r) => setState({ kind: "done", merchantId: r.merchant_id }),
      (err) => {
        const e = toApiError(err);
        setState({
          kind: "error",
          message:
            e.status === 400 || e.status === 404 || e.status === 409
              ? "This verification link is invalid, expired or already used."
              : e.detail,
        });
      },
    );
  }, [token]);

  const view: State = token ? state : { kind: "error", message: "This page needs the link from your verification email." };

  return (
    <div className="rounded-2xl bg-white p-8 text-center shadow-pop ring-1 ring-slate-200/60">
      {view.kind === "verifying" && (
        <>
          <div className="mx-auto flex size-12 items-center justify-center rounded-full bg-brand-50">
            <Spinner />
          </div>
          <h1 className="mt-4 text-xl font-semibold text-ink">Verifying your email…</h1>
          <p className="mt-1 text-sm text-slate-500">This only takes a second.</p>
        </>
      )}
      {view.kind === "done" && (
        <>
          <div className="mx-auto flex size-12 items-center justify-center rounded-full bg-emerald-50 text-emerald-600">
            <CircleCheck className="size-6" />
          </div>
          <h1 className="mt-4 text-xl font-semibold text-ink">Your account is active</h1>
          <p className="mt-1 text-sm text-slate-500">
            Merchant <span className="font-mono text-ink">{view.merchantId}</span> is verified. Sign in to get your API keys.
          </p>
          <Link href="/login?next=/dashboard/developers" className={buttonClass("primary", "lg", "mt-6 w-full")}>
            Sign in
          </Link>
        </>
      )}
      {view.kind === "error" && (
        <>
          <div className="mx-auto flex size-12 items-center justify-center rounded-full bg-rose-50 text-rose-600">
            {token ? <CircleX className="size-6" /> : <MailCheck className="size-6" />}
          </div>
          <h1 className="mt-4 text-xl font-semibold text-ink">We couldn&apos;t verify your email</h1>
          <p className="mt-1 text-sm text-slate-500">{view.message}</p>
          <div className="mt-6 flex justify-center gap-2">
            <Link href="/login" className={buttonClass("secondary")}>
              Sign in
            </Link>
            <Link href="/register" className={buttonClass("primary")}>
              Create an account
            </Link>
          </div>
        </>
      )}
    </div>
  );
}

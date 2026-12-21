"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useState } from "react";
import { apiPost, safeNextPath, toApiError } from "@/lib/api";
import type { LoginResult } from "@/lib/types";
import { Button, Field, Input } from "@/components/ui/primitives";
import { InlineError } from "@/components/ui/misc";

export function LoginForm() {
  const params = useSearchParams();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function onSubmit(e: React.FormEvent) {
    e.preventDefault();
    setError(null);
    setSubmitting(true);
    try {
      const res = await apiPost<LoginResult>("/api/v1/auth/login", { email: email.trim(), password });
      const area = res.user.role === "ADMIN" ? "/admin" : "/dashboard";
      // Full navigation so the server layouts see the new pf_session cookie.
      window.location.assign(safeNextPath(params.get("next"), area));
    } catch (err) {
      const e2 = toApiError(err);
      setError(
        e2.status === 401
          ? "That email and password don't match an account."
          : e2.code === "rate_limited"
            ? "Too many sign-in attempts. Wait a minute and try again."
            : e2.detail,
      );
      setSubmitting(false);
    }
  }

  return (
    <div className="rounded-2xl bg-white p-8 shadow-pop ring-1 ring-slate-200/60">
      <h1 className="text-2xl font-semibold tracking-tight text-ink">Sign in to PayFlow</h1>
      <p className="mt-1 text-sm text-slate-500">Merchants and PayFlow admins sign in here.</p>
      <form onSubmit={onSubmit} className="mt-6 space-y-4" noValidate>
        <Field label="Email" htmlFor="email">
          <Input id="email" type="email" autoComplete="email" required value={email} onChange={(e) => setEmail(e.target.value)} />
        </Field>
        <Field label="Password" htmlFor="password">
          <Input
            id="password"
            type="password"
            autoComplete="current-password"
            required
            value={password}
            onChange={(e) => setPassword(e.target.value)}
          />
        </Field>
        <InlineError message={error} />
        <Button type="submit" size="lg" className="w-full" loading={submitting} disabled={!email || !password}>
          {submitting ? "Signing in…" : "Sign in"}
        </Button>
      </form>
      <p className="mt-6 text-center text-sm text-slate-500">
        New to PayFlow?{" "}
        <Link href="/register" className="font-medium text-brand-600 hover:text-brand-700">
          Create an account
        </Link>
      </p>
    </div>
  );
}

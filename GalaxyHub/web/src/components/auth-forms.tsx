"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import { errorMessage } from "@/lib/api";
import { safeNext } from "@/lib/safe-redirect";
import { isIndianMobile, normaliseMobile } from "@/lib/validation";
import { useAuth } from "./providers/auth-provider";
import { FormError, Spinner } from "./ui";

function AuthShell({ title, subtitle, children }: { title: string; subtitle: React.ReactNode; children: React.ReactNode }) {
  return (
    <div className="container-page flex justify-center pt-12 sm:pt-20">
      <div className="w-full max-w-md">
        <h1 className="text-3xl font-semibold tracking-tight sm:text-4xl">{title}</h1>
        <p className="mt-2 text-ink-soft">{subtitle}</p>
        <div className="mt-8">{children}</div>
      </div>
    </div>
  );
}

function useRedirectWhenSignedIn(next: string) {
  const { status } = useAuth();
  const router = useRouter();
  useEffect(() => {
    if (status === "authenticated") router.replace(next);
  }, [status, next, router]);
}

export function LoginForm() {
  const params = useSearchParams();
  const next = safeNext(params.get("next"));
  const { login } = useAuth();
  const router = useRouter();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  useRedirectWhenSignedIn(next);

  async function onSubmit(e: React.FormEvent) {
    e.preventDefault();
    setError(null);
    setBusy(true);
    try {
      const user = await login(email.trim(), password);
      if (!user) throw new Error("Signed in, but the session could not be confirmed. Please try again.");
      router.replace(next);
    } catch (err) {
      setError(errorMessage(err, "Email or password is incorrect."));
      setBusy(false);
    }
  }

  const registerHref = next !== "/" ? `/register?next=${encodeURIComponent(next)}` : "/register";

  return (
    <AuthShell
      title="Sign in"
      subtitle={
        <>
          New to GalaxyHub?{" "}
          <Link href={registerHref} className="font-semibold text-accent hover:underline">
            Create an account
          </Link>
        </>
      }
    >
      <form onSubmit={onSubmit} className="space-y-5" noValidate>
        <FormError message={error} />
        <div>
          <label htmlFor="email" className="field-label">Email</label>
          <input id="email" type="email" autoComplete="email" required className="field" value={email} onChange={(e) => setEmail(e.target.value)} />
        </div>
        <div>
          <label htmlFor="password" className="field-label">Password</label>
          <input id="password" type="password" autoComplete="current-password" required className="field" value={password} onChange={(e) => setPassword(e.target.value)} />
        </div>
        <button type="submit" className="btn btn-primary w-full" disabled={busy || !email || !password}>
          {busy && <Spinner className="size-4" />} Sign in
        </button>
        {next === "/checkout" && (
          <p className="text-center text-sm text-ink-soft">Your cart is saved and will be added to your account.</p>
        )}
      </form>
    </AuthShell>
  );
}

interface RegisterFields {
  name: string;
  email: string;
  mobile: string;
  password: string;
}

export function validateRegister(f: RegisterFields): Partial<Record<keyof RegisterFields, string>> {
  const errors: Partial<Record<keyof RegisterFields, string>> = {};
  if (f.name.trim().length < 2) errors.name = "Enter your full name.";
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(f.email.trim())) errors.email = "Enter a valid email address.";
  if (!isIndianMobile(f.mobile)) errors.mobile = "Enter a 10-digit Indian mobile number.";
  if (f.password.length < 8) errors.password = "Use at least 8 characters.";
  return errors;
}

export function RegisterForm() {
  const params = useSearchParams();
  const next = safeNext(params.get("next"));
  const { register } = useAuth();
  const router = useRouter();
  const [fields, setFields] = useState<RegisterFields>({ name: "", email: "", mobile: "", password: "" });
  const [touched, setTouched] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  useRedirectWhenSignedIn(next);

  const errors = validateRegister(fields);
  const show = (k: keyof RegisterFields) => (touched ? errors[k] : undefined);
  const set = (k: keyof RegisterFields) => (e: React.ChangeEvent<HTMLInputElement>) =>
    setFields((f) => ({ ...f, [k]: e.target.value }));

  async function onSubmit(e: React.FormEvent) {
    e.preventDefault();
    setTouched(true);
    setError(null);
    if (Object.keys(errors).length > 0) return;
    setBusy(true);
    try {
      const user = await register({
        name: fields.name.trim(),
        email: fields.email.trim(),
        mobile: normaliseMobile(fields.mobile),
        password: fields.password,
      });
      if (!user) {
        router.replace(`/login?next=${encodeURIComponent(next)}`);
        return;
      }
      router.replace(next);
    } catch (err) {
      setError(errorMessage(err, "Your account could not be created."));
      setBusy(false);
    }
  }

  const loginHref = next !== "/" ? `/login?next=${encodeURIComponent(next)}` : "/login";
  const field = (id: keyof RegisterFields, label: string, props: React.InputHTMLAttributes<HTMLInputElement>, hint?: string) => (
    <div>
      <label htmlFor={id} className="field-label">{label}</label>
      <input
        id={id}
        className="field"
        value={fields[id]}
        onChange={set(id)}
        aria-invalid={!!show(id)}
        aria-describedby={`${id}-msg`}
        {...props}
      />
      <p id={`${id}-msg`} className={`mt-1.5 text-xs ${show(id) ? "text-danger" : "text-ink-faint"}`}>
        {show(id) ?? hint ?? ""}
      </p>
    </div>
  );

  return (
    <AuthShell
      title="Create your account"
      subtitle={
        <>
          Already have one?{" "}
          <Link href={loginHref} className="font-semibold text-accent hover:underline">
            Sign in
          </Link>
        </>
      }
    >
      <form onSubmit={onSubmit} className="space-y-3" noValidate>
        <FormError message={error} />
        {field("name", "Full name", { autoComplete: "name" })}
        {field("email", "Email", { type: "email", autoComplete: "email" })}
        {field("mobile", "Mobile number", { type: "tel", autoComplete: "tel", inputMode: "numeric", placeholder: "98765 43210" })}
        {field("password", "Password", { type: "password", autoComplete: "new-password" }, "At least 8 characters.")}
        <button type="submit" className="btn btn-primary mt-2 w-full" disabled={busy}>
          {busy && <Spinner className="size-4" />} Create account
        </button>
      </form>
    </AuthShell>
  );
}

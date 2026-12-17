"use client";

import Link from "next/link";
import { useState } from "react";
import { CircleCheck, MailCheck } from "lucide-react";
import { apiPost, safeHttpUrl, toApiError } from "@/lib/api";
import type { RegisterResult } from "@/lib/types";
import { Button, buttonClass, Field, Input, Select } from "@/components/ui/primitives";
import { InlineError } from "@/components/ui/misc";

const BUSINESS_TYPES = [
  "E-commerce",
  "Retail",
  "Electronics",
  "Food & beverage",
  "Education",
  "Travel & hospitality",
  "Software & SaaS",
  "Services",
  "Other",
];

interface FormState {
  business_name: string;
  business_type: string;
  owner_name: string;
  email: string;
  mobile: string;
  website: string;
  country: string;
  default_currency: string;
  password: string;
}

const EMPTY: FormState = {
  business_name: "",
  business_type: "E-commerce",
  owner_name: "",
  email: "",
  mobile: "",
  website: "",
  country: "IN",
  default_currency: "INR",
  password: "",
};

export function validateRegistration(f: FormState): Partial<Record<keyof FormState, string>> {
  const e: Partial<Record<keyof FormState, string>> = {};
  if (f.business_name.trim().length < 2) e.business_name = "Enter your business name.";
  if (f.owner_name.trim().length < 2) e.owner_name = "Enter the owner's full name.";
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(f.email.trim())) e.email = "Enter a valid email address.";
  if (!/^\d{10,15}$/.test(f.mobile.replace(/[\s+-]/g, ""))) e.mobile = "Enter 10–15 digits.";
  if (!safeHttpUrl(f.website.trim())) e.website = "Enter a full URL, like https://shop.example.com.";
  if (f.password.length < 8 || !/[A-Za-z]/.test(f.password) || !/\d/.test(f.password))
    e.password = "Use at least 8 characters with a letter and a number.";
  return e;
}

export function RegisterForm() {
  const [form, setForm] = useState<FormState>(EMPTY);
  const [touched, setTouched] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [result, setResult] = useState<RegisterResult | null>(null);

  const errors = touched ? validateRegistration(form) : {};
  const set = (k: keyof FormState) => (e: React.ChangeEvent<HTMLInputElement | HTMLSelectElement>) =>
    setForm((f) => ({ ...f, [k]: e.target.value }));

  async function onSubmit(e: React.FormEvent) {
    e.preventDefault();
    setTouched(true);
    if (Object.keys(validateRegistration(form)).length) return;
    setSubmitting(true);
    setError(null);
    try {
      const body = {
        ...form,
        business_name: form.business_name.trim(),
        owner_name: form.owner_name.trim(),
        email: form.email.trim(),
        mobile: form.mobile.replace(/[\s+-]/g, ""),
        website: form.website.trim(),
      };
      setResult(await apiPost<RegisterResult>("/api/v1/auth/register", body));
    } catch (err) {
      const e2 = toApiError(err);
      setError(e2.status === 409 ? "An account with this email already exists. Sign in instead." : e2.detail);
    } finally {
      setSubmitting(false);
    }
  }

  if (result) {
    const devLink = safeHttpUrl(result.dev_verification_url);
    return (
      <div className="mx-auto max-w-md rounded-2xl bg-white p-8 text-center shadow-pop ring-1 ring-slate-200/60">
        <div className="mx-auto flex size-12 items-center justify-center rounded-full bg-emerald-50 text-emerald-600">
          <CircleCheck className="size-6" />
        </div>
        <h1 className="mt-4 text-xl font-semibold text-ink">Check your email</h1>
        <p className="mt-2 text-sm text-slate-500">
          We created merchant <span className="font-mono text-ink">{result.merchant_id}</span> and sent a verification link to{" "}
          <span className="font-medium text-ink">{form.email}</span>. Verify it to activate your account.
        </p>
        {devLink && (
          <div className="mt-6 rounded-xl border border-dashed border-amber-300 bg-amber-50 p-4 text-left">
            <p className="flex items-center gap-2 text-sm font-semibold text-amber-900">
              <MailCheck className="size-4" /> Dev mode: no real email is sent
            </p>
            <p className="mt-1 text-xs text-amber-800">Open the verification link directly.</p>
            <a href={devLink} className={buttonClass("primary", "md", "mt-3 w-full")}>
              Verify email now
            </a>
          </div>
        )}
        <Link href="/login" className="mt-6 inline-flex text-sm font-medium text-brand-600 hover:text-brand-700">
          Go to sign in
        </Link>
      </div>
    );
  }

  return (
    <div className="rounded-2xl bg-white p-6 shadow-pop ring-1 ring-slate-200/60 sm:p-8">
      <h1 className="text-2xl font-semibold tracking-tight text-ink">Create your PayFlow account</h1>
      <p className="mt-1 text-sm text-slate-500">Start in test mode. You can accept your first test payment today.</p>
      <form onSubmit={onSubmit} className="mt-6 grid gap-4 sm:grid-cols-2" noValidate>
        <Field label="Business name" htmlFor="business_name" error={errors.business_name}>
          <Input id="business_name" value={form.business_name} onChange={set("business_name")} autoComplete="organization" aria-invalid={!!errors.business_name} />
        </Field>
        <Field label="Business type" htmlFor="business_type">
          <Select id="business_type" value={form.business_type} onChange={set("business_type")}>
            {BUSINESS_TYPES.map((t) => (
              <option key={t}>{t}</option>
            ))}
          </Select>
        </Field>
        <Field label="Owner name" htmlFor="owner_name" error={errors.owner_name}>
          <Input id="owner_name" value={form.owner_name} onChange={set("owner_name")} autoComplete="name" aria-invalid={!!errors.owner_name} />
        </Field>
        <Field label="Mobile" htmlFor="mobile" error={errors.mobile}>
          <Input id="mobile" type="tel" inputMode="numeric" value={form.mobile} onChange={set("mobile")} autoComplete="tel" placeholder="9876543210" aria-invalid={!!errors.mobile} />
        </Field>
        <Field label="Work email" htmlFor="email" error={errors.email} className="sm:col-span-2">
          <Input id="email" type="email" value={form.email} onChange={set("email")} autoComplete="email" aria-invalid={!!errors.email} />
        </Field>
        <Field
          label="Website"
          htmlFor="website"
          error={errors.website}
          hint="Customers return here after checkout. We allow redirects to this site's origin."
          className="sm:col-span-2"
        >
          <Input id="website" type="url" value={form.website} onChange={set("website")} placeholder="https://shop.example.com" aria-invalid={!!errors.website} />
        </Field>
        <Field label="Country" htmlFor="country">
          <Select id="country" value={form.country} onChange={set("country")}>
            <option value="IN">India</option>
          </Select>
        </Field>
        <Field label="Currency" htmlFor="default_currency">
          <Select id="default_currency" value={form.default_currency} onChange={set("default_currency")}>
            <option value="INR">INR – Indian rupee</option>
          </Select>
        </Field>
        <Field
          label="Password"
          htmlFor="password"
          error={errors.password}
          hint="At least 8 characters with a letter and a number."
          className="sm:col-span-2"
        >
          <Input id="password" type="password" value={form.password} onChange={set("password")} autoComplete="new-password" aria-invalid={!!errors.password} />
        </Field>
        <div className="space-y-4 sm:col-span-2">
          <InlineError message={error} />
          <Button type="submit" size="lg" className="w-full" loading={submitting}>
            {submitting ? "Creating account…" : "Create account"}
          </Button>
          <p className="text-center text-sm text-slate-500">
            Already have an account?{" "}
            <Link href="/login" className="font-medium text-brand-600 hover:text-brand-700">
              Sign in
            </Link>
          </p>
        </div>
      </form>
    </div>
  );
}

"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { Package } from "lucide-react";
import { api, errorMessage } from "@/lib/api";
import { normaliseMobile } from "@/lib/validation";
import { useAuth } from "@/components/providers/auth-provider";
import { useToast } from "@/components/providers/toast-provider";
import { AddressFields, EMPTY_ADDRESS, validateAddress, type AddressValue } from "@/components/address-fields";
import { ErrorNotice, FormError, PageTitle, Spinner } from "@/components/ui";

export function AccountView() {
  const { user, refresh } = useAuth();
  const { toast } = useToast();
  const [form, setForm] = useState<AddressValue>(EMPTY_ADDRESS);
  const [email, setEmail] = useState(user?.email ?? "");
  const [loaded, setLoaded] = useState(false);
  const [loadError, setLoadError] = useState<unknown>(null);
  const [touched, setTouched] = useState(false);
  const [saving, setSaving] = useState(false);
  const [saveError, setSaveError] = useState<string | null>(null);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let active = true;
    api.profile().then(
      (p) => {
        if (!active) return;
        setForm({
          name: p.name ?? "",
          mobile: p.mobile ?? "",
          addressLine1: p.addressLine1 ?? "",
          addressLine2: p.addressLine2 ?? "",
          city: p.city ?? "",
          state: p.state ?? "",
          pincode: p.pincode ?? "",
        });
        if (p.email) setEmail(p.email);
        setLoadError(null);
        setLoaded(true);
      },
      (err) => active && setLoadError(err),
    );
    return () => {
      active = false;
    };
  }, [attempt]);

  // A brand-new account may have no address yet: only require the address block once any of it is filled.
  const hasAddress = [form.addressLine1, form.city, form.state, form.pincode].some((v) => v.trim());
  const allErrors = validateAddress(form);
  const errors = Object.fromEntries(
    Object.entries(allErrors).filter(([k]) => hasAddress || k === "name" || k === "mobile"),
  );
  const shown = touched ? errors : {};

  async function save(e: React.FormEvent) {
    e.preventDefault();
    setTouched(true);
    setSaveError(null);
    if (Object.keys(errors).length > 0) return;
    setSaving(true);
    try {
      await api.updateProfile({
        name: form.name.trim(),
        mobile: normaliseMobile(form.mobile),
        addressLine1: form.addressLine1.trim(),
        addressLine2: form.addressLine2.trim(),
        city: form.city.trim(),
        state: form.state.trim(),
        pincode: form.pincode.trim(),
      });
      void refresh();
      toast({ title: "Profile saved" });
    } catch (err) {
      setSaveError(errorMessage(err, "Your changes weren't saved."));
    } finally {
      setSaving(false);
    }
  }

  return (
    <div className="container-page max-w-3xl! pt-10 sm:pt-14">
      <PageTitle
        title="Account"
        subtitle={
          <>
            Signed in as <span className="font-medium text-ink">{email || user?.email}</span>
            {user?.customerRef && <span className="text-ink-faint"> ({user.customerRef})</span>}
          </>
        }
      />

      <Link href="/orders" className="mb-8 flex items-center gap-4 rounded-3xl border border-line p-5 transition hover:border-ink/25">
        <span className="flex size-11 items-center justify-center rounded-full bg-accent-soft text-accent">
          <Package className="size-5" aria-hidden />
        </span>
        <span>
          <span className="block font-semibold">Your orders</span>
          <span className="text-sm text-ink-soft">Payment status and delivery details</span>
        </span>
      </Link>

      {loadError ? (
        <ErrorNotice title="Your profile couldn't be loaded" message={errorMessage(loadError)} onRetry={() => setAttempt((a) => a + 1)} />
      ) : !loaded ? (
        <div className="space-y-4">
          <div className="skeleton h-12 w-full" />
          <div className="skeleton h-12 w-full" />
          <div className="skeleton h-12 w-full" />
        </div>
      ) : (
        <form onSubmit={save} noValidate className="card p-6 sm:p-8">
          <h2 className="text-lg font-semibold">Profile and delivery address</h2>
          <p className="mt-1 text-sm text-ink-soft">We&apos;ll use this to fill in checkout for you.</p>
          <div className="mt-6">
            <AddressFields value={form} onChange={setForm} errors={shown} />
          </div>
          <div className="mt-6">
            <FormError message={saveError} />
          </div>
          <div className="mt-2 flex justify-end">
            <button type="submit" className="btn btn-primary" disabled={saving}>
              {saving && <Spinner className="size-4" />} Save changes
            </button>
          </div>
        </form>
      )}
    </div>
  );
}

"use client";

import { useRouter } from "next/navigation";
import { useState } from "react";
import { Globe, Plus, X } from "lucide-react";
import { apiPatch, toApiError, toOrigin } from "@/lib/api";
import { useApi } from "@/lib/hooks";
import { formatDate } from "@/lib/format";
import type { Merchant } from "@/lib/types";
import { StatusBadge } from "@/components/ui/badge";
import { ErrorState, InlineError } from "@/components/ui/misc";
import { Button, Card, CardHeader, Field, Input, KeyValue, Mono, PageHeader, Skeleton } from "@/components/ui/primitives";
import { useToast } from "@/components/ui/toast";

export default function SettingsPage() {
  const merchant = useApi<Merchant>("/api/v1/merchants/me");
  const m = merchant.data;
  return (
    <>
      <PageHeader title="Settings" description="Your business profile and checkout redirect rules." />
      {merchant.error && !m ? (
        <Card>
          <ErrorState error={merchant.error} onRetry={merchant.reload} />
        </Card>
      ) : !m ? (
        <div className="grid gap-6 lg:grid-cols-[minmax(0,1.4fr)_minmax(0,1fr)]">
          <Skeleton className="h-96" />
          <Skeleton className="h-64" />
        </div>
      ) : (
        <SettingsForms key={m.updated_at ?? m.created_at} merchant={m} onSaved={merchant.reload} />
      )}
    </>
  );
}

function SettingsForms({ merchant, onSaved }: { merchant: Merchant; onSaved: () => void }) {
  const toast = useToast();
  const router = useRouter();
  const canWrite = merchant.status !== "SUSPENDED";
  const [profile, setProfile] = useState({
    business_name: merchant.business_name ?? "",
    business_type: merchant.business_type ?? "",
    owner_name: merchant.owner_name ?? "",
    mobile: merchant.mobile ?? "",
    website: merchant.website ?? "",
  });
  const [origins, setOrigins] = useState<string[]>(merchant.allowed_redirect_origins ?? []);
  const [newOrigin, setNewOrigin] = useState("");
  const [originError, setOriginError] = useState<string | null>(null);
  const [profileError, setProfileError] = useState<string | null>(null);
  const [savingProfile, setSavingProfile] = useState(false);
  const [savingOrigins, setSavingOrigins] = useState(false);

  const set = (k: keyof typeof profile) => (e: React.ChangeEvent<HTMLInputElement>) => setProfile((p) => ({ ...p, [k]: e.target.value }));

  async function saveProfile(e: React.FormEvent) {
    e.preventDefault();
    if (!/^\d{10,15}$/.test(profile.mobile.replace(/[\s+-]/g, ""))) return setProfileError("Mobile must be 10–15 digits.");
    if (profile.website && !toOrigin(profile.website)) return setProfileError("Website must be a full http(s) URL.");
    setSavingProfile(true);
    setProfileError(null);
    try {
      await apiPatch<Merchant>("/api/v1/merchants/me", { ...profile, mobile: profile.mobile.replace(/[\s+-]/g, "") });
      toast.success("Profile saved");
      onSaved();
      router.refresh(); // refresh the business name in the top bar
    } catch (err) {
      setProfileError(toApiError(err).detail);
    } finally {
      setSavingProfile(false);
    }
  }

  function addOrigin(e: React.FormEvent) {
    e.preventDefault();
    const o = toOrigin(newOrigin);
    if (!o) return setOriginError("Enter an origin like https://shop.example.com or http://localhost:3000.");
    if (origins.includes(o)) return setOriginError("That origin is already allowed.");
    setOrigins((list) => [...list, o]);
    setNewOrigin("");
    setOriginError(null);
  }

  async function saveOrigins() {
    setSavingOrigins(true);
    try {
      await apiPatch<Merchant>("/api/v1/merchants/me", { allowed_redirect_origins: origins });
      toast.success("Redirect origins saved");
      onSaved();
    } catch (err) {
      toast.error("Couldn't save redirect origins", toApiError(err).detail);
    } finally {
      setSavingOrigins(false);
    }
  }

  const originsChanged = JSON.stringify(origins) !== JSON.stringify(merchant.allowed_redirect_origins ?? []);

  return (
    <div className="grid items-start gap-6 lg:grid-cols-[minmax(0,1.4fr)_minmax(0,1fr)]">
      <div className="space-y-6">
        <Card>
          <CardHeader title="Business profile" />
          <form onSubmit={saveProfile} className="grid gap-4 p-5 sm:grid-cols-2">
            <Field label="Business name" htmlFor="s-bn">
              <Input id="s-bn" value={profile.business_name} onChange={set("business_name")} disabled={!canWrite} />
            </Field>
            <Field label="Business type" htmlFor="s-bt">
              <Input id="s-bt" value={profile.business_type} onChange={set("business_type")} disabled={!canWrite} />
            </Field>
            <Field label="Owner name" htmlFor="s-on">
              <Input id="s-on" value={profile.owner_name} onChange={set("owner_name")} disabled={!canWrite} />
            </Field>
            <Field label="Mobile" htmlFor="s-mo">
              <Input id="s-mo" type="tel" value={profile.mobile} onChange={set("mobile")} disabled={!canWrite} />
            </Field>
            <Field label="Website" htmlFor="s-web" className="sm:col-span-2">
              <Input id="s-web" type="url" value={profile.website} onChange={set("website")} disabled={!canWrite} />
            </Field>
            <div className="space-y-3 sm:col-span-2">
              <InlineError message={profileError} />
              <div className="flex justify-end">
                <Button type="submit" loading={savingProfile} disabled={!canWrite}>
                  Save profile
                </Button>
              </div>
            </div>
          </form>
        </Card>

        <Card>
          <CardHeader
            title="Allowed redirect origins"
            description="return_url and cancel_url in API requests must start with one of these origins. This stops anyone using your keys to send customers to another site."
          />
          <ul className="divide-y divide-slate-100">
            {origins.length === 0 && <li className="px-5 py-4 text-sm text-slate-400">No origins yet. Payments can&apos;t be created until you add one.</li>}
            {origins.map((o) => (
              <li key={o} className="flex items-center gap-3 px-5 py-2.5">
                <Globe className="size-4 text-slate-400" />
                <Mono className="flex-1 text-ink">{o}</Mono>
                <Button
                  variant="ghost"
                  size="sm"
                  aria-label={`Remove ${o}`}
                  onClick={() => setOrigins((list) => list.filter((x) => x !== o))}
                  disabled={!canWrite}
                >
                  <X className="size-4" />
                </Button>
              </li>
            ))}
          </ul>
          <form onSubmit={addOrigin} className="flex flex-wrap gap-2 border-t border-slate-100 px-5 py-4">
            <Input
              value={newOrigin}
              onChange={(e) => {
                setNewOrigin(e.target.value);
                setOriginError(null);
              }}
              placeholder="https://shop.example.com"
              className="min-w-[220px] flex-1"
              aria-label="New origin"
              disabled={!canWrite}
            />
            <Button type="submit" variant="secondary" disabled={!canWrite || !newOrigin}>
              <Plus className="size-4" /> Add
            </Button>
            <Button onClick={saveOrigins} loading={savingOrigins} disabled={!canWrite || !originsChanged}>
              Save origins
            </Button>
            {originError && <p className="w-full text-xs text-rose-600">{originError}</p>}
          </form>
        </Card>
      </div>

      <Card>
        <CardHeader title="Account" />
        <KeyValue
          items={[
            ["Merchant ID", <Mono key="id">{merchant.merchant_id}</Mono>],
            ["Status", <StatusBadge key="s" status={merchant.status} />],
            ["Email", merchant.email],
            ["Country", merchant.country === "IN" ? "India" : merchant.country],
            ["Currency", merchant.default_currency],
            ["Mode", "Test"],
            ["Joined", formatDate(merchant.created_at)],
          ]}
        />
      </Card>
    </div>
  );
}

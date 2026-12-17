"use client";

import { useParams } from "next/navigation";
import { useState } from "react";
import { Ban, CircleCheck } from "lucide-react";
import { ApiError, apiPost, toApiError } from "@/lib/api";
import { useApi } from "@/lib/hooks";
import { formatDateTime, formatINRShort, formatNumber, formatPercent } from "@/lib/format";
import type { AnalyticsSummary, Merchant } from "@/lib/types";
import { AuditLogTable } from "@/components/audit-log-ui";
import { KpiCard, KpiGrid } from "@/components/kpi";
import { PaymentsList } from "@/components/payment-views";
import { StatusBadge } from "@/components/ui/badge";
import { Modal } from "@/components/ui/modal";
import { CopyButton, ErrorState, InlineError } from "@/components/ui/misc";
import { Button, Card, CardHeader, Field, KeyValue, Mono, PageHeader, Skeleton, Textarea } from "@/components/ui/primitives";
import { Tabs } from "@/components/ui/tabs";
import { useToast } from "@/components/ui/toast";

export default function AdminMerchantDetailPage() {
  const { id } = useParams<{ id: string }>();
  const merchant = useApi<Merchant>(`/api/v1/admin/merchants/${encodeURIComponent(id)}`);
  const summary = useApi<AnalyticsSummary>(`/api/v1/admin/analytics/summary?merchant_id=${encodeURIComponent(id)}`);
  const [tab, setTab] = useState<"payments" | "audit">("payments");
  const [target, setTarget] = useState<"ACTIVE" | "SUSPENDED" | null>(null);
  const m = merchant.data;
  const s = summary.data;
  const back = { href: "/admin/merchants", label: "Merchants" };

  if (merchant.error && !m) {
    return (
      <>
        <PageHeader title="Merchant" back={back} />
        <Card>
          <ErrorState
            error={merchant.error.status === 404 ? new ApiError(404, "not_found", `No merchant ${id} exists.`) : merchant.error}
            onRetry={merchant.error.status === 404 ? undefined : merchant.reload}
          />
        </Card>
      </>
    );
  }

  return (
    <>
      <PageHeader
        back={back}
        title={
          m ? (
            <span className="flex flex-wrap items-center gap-3">
              {m.business_name} <StatusBadge status={m.status} className="text-sm" />
            </span>
          ) : (
            <Skeleton className="h-8 w-64" />
          )
        }
        description={
          <span className="inline-flex items-center gap-2">
            <Mono>{id}</Mono>
            <CopyButton value={id} label="Copy ID" />
          </span>
        }
        actions={
          m && (
            <>
              {m.status !== "ACTIVE" && (
                <Button variant="success" onClick={() => setTarget("ACTIVE")}>
                  <CircleCheck className="size-4" /> Activate
                </Button>
              )}
              {m.status !== "SUSPENDED" && (
                <Button variant="danger" onClick={() => setTarget("SUSPENDED")}>
                  <Ban className="size-4" /> Suspend
                </Button>
              )}
            </>
          )
        }
      />

      <KpiGrid className="mb-6">
        <KpiCard label="Volume" loading={!s && !summary.error} value={formatINRShort(s?.total_volume)} />
        <KpiCard label="Payments" loading={!s && !summary.error} value={formatNumber(s?.total_payments)} />
        <KpiCard label="Success rate" loading={!s && !summary.error} value={formatPercent(s?.success_rate)} />
        <KpiCard label="Available / held" loading={!s && !summary.error} value={formatINRShort(s?.available_balance)} hint={s ? `${formatINRShort(s.held_balance)} held` : undefined} />
      </KpiGrid>

      <div className="mb-6 grid gap-6 lg:grid-cols-2">
        <Card>
          <CardHeader title="Business" />
          {!m ? (
            <Skeleton className="m-5 h-40" />
          ) : (
            <KeyValue
              items={[
                ["Business type", m.business_type],
                ["Owner", m.owner_name],
                ["Email", m.user_email ?? m.email],
                ["Mobile", m.mobile],
                ["Website", m.website],
              ]}
            />
          )}
        </Card>
        <Card>
          <CardHeader title="Account" />
          {!m ? (
            <Skeleton className="m-5 h-40" />
          ) : (
            <KeyValue
              items={[
                ["Country / currency", `${m.country} · ${m.default_currency}`],
                ["Registered", formatDateTime(m.created_at)],
                ["Last updated", formatDateTime(m.updated_at)],
                [
                  "Redirect origins",
                  m.allowed_redirect_origins?.length ? (
                    <span className="flex flex-col gap-0.5">
                      {m.allowed_redirect_origins.map((o) => (
                        <Mono key={o}>{o}</Mono>
                      ))}
                    </span>
                  ) : (
                    "None"
                  ),
                ],
              ]}
            />
          )}
        </Card>
      </div>

      <Tabs
        value={tab}
        onChange={setTab}
        items={[
          { value: "payments", label: "Payments" },
          { value: "audit", label: "Audit log" },
        ]}
      />
      {tab === "payments" ? (
        <PaymentsList admin merchantId={id} />
      ) : (
        <Card>
          <AuditLogTable merchantId={id} />
        </Card>
      )}

      {m && target && (
        <StatusDialog
          merchant={m}
          target={target}
          onClose={() => setTarget(null)}
          onDone={() => {
            setTarget(null);
            merchant.reload();
          }}
        />
      )}
    </>
  );
}

function StatusDialog({
  merchant,
  target,
  onClose,
  onDone,
}: {
  merchant: Merchant;
  target: "ACTIVE" | "SUSPENDED";
  onClose: () => void;
  onDone: () => void;
}) {
  const toast = useToast();
  const [reason, setReason] = useState("");
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const suspend = target === "SUSPENDED";

  async function submit() {
    if (reason.trim().length < 3) return setError("Add a short reason. It's saved in the audit log.");
    setSaving(true);
    setError(null);
    try {
      await apiPost<Merchant>(`/api/v1/admin/merchants/${encodeURIComponent(merchant.merchant_id)}/status`, { status: target, reason: reason.trim() });
      toast.success(suspend ? "Merchant suspended" : "Merchant activated", merchant.business_name);
      onDone();
    } catch (err) {
      setError(toApiError(err).detail);
    } finally {
      setSaving(false);
    }
  }

  return (
    <Modal
      open
      onClose={onClose}
      size="sm"
      title={suspend ? `Suspend ${merchant.business_name}?` : `Activate ${merchant.business_name}?`}
      description={
        suspend
          ? "Their API keys stop working immediately and they can't create payments or payouts. They can still sign in and view their data."
          : "Their API keys start working again and they can accept payments."
      }
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Cancel
          </Button>
          <Button variant={suspend ? "danger" : "success"} loading={saving} onClick={submit}>
            {suspend ? "Suspend merchant" : "Activate merchant"}
          </Button>
        </>
      }
    >
      <div className="space-y-3">
        <Field label="Reason" htmlFor="status-reason">
          <Textarea id="status-reason" rows={3} value={reason} onChange={(e) => setReason(e.target.value)} placeholder={suspend ? "e.g. Chargeback investigation" : "e.g. KYC documents verified"} />
        </Field>
        <InlineError message={error} />
      </div>
    </Modal>
  );
}

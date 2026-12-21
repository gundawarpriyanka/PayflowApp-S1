"use client";

import Link from "next/link";
import { useState } from "react";
import { AlertTriangle, CircleCheck, Gauge, IndianRupee, Scale, ShieldAlert, Store, Timer } from "lucide-react";
import { useApi } from "@/lib/hooks";
import { formatINRShort, formatNumber, formatPercent } from "@/lib/format";
import type {
  AdminFraudStats,
  AnalyticsSummary,
  DataList,
  Granularity,
  LedgerSummary,
  MerchantAnalyticsRow,
  MerchantStats,
  RevenueSeries,
  StatusBreakdown,
} from "@/lib/types";
import { KpiCard, KpiGrid } from "@/components/kpi";
import { BarList, RevenueChart, StatusDonut } from "@/components/charts";
import { GranularityToggle } from "@/components/payments-ui";
import { Badge } from "@/components/ui/badge";
import { DataTable } from "@/components/ui/data-table";
import { ErrorState } from "@/components/ui/misc";
import { Card, CardHeader, KeyValue, Mono, PageHeader, Skeleton } from "@/components/ui/primitives";

export default function AdminOverview() {
  const [granularity, setGranularity] = useState<Granularity>("day");
  const summary = useApi<AnalyticsSummary>("/api/v1/admin/analytics/summary");
  const revenue = useApi<RevenueSeries>(`/api/v1/admin/analytics/revenue?granularity=${granularity}`);
  const breakdown = useApi<StatusBreakdown>("/api/v1/admin/analytics/status-breakdown");
  const merchantStats = useApi<MerchantStats>("/api/v1/admin/merchants/stats");
  const merchants = useApi<DataList<MerchantAnalyticsRow>>("/api/v1/admin/analytics/merchants");
  const ledger = useApi<LedgerSummary>("/api/v1/admin/ledger/summary");
  const fraud = useApi<AdminFraudStats>("/api/v1/admin/fraud/stats");
  const s = summary.data;
  const ms = merchantStats.data;
  const l = ledger.data;
  const f = fraud.data;

  return (
    <>
      <PageHeader title="Platform overview" description="All merchants, all payments. Times in IST." />

      {summary.error && !s ? (
        <Card className="mb-6">
          <ErrorState error={summary.error} onRetry={summary.reload} compact />
        </Card>
      ) : (
        <KpiGrid className="mb-6">
          <KpiCard label="Total volume" icon={IndianRupee} loading={!s} value={formatINRShort(s?.total_volume)} hint="Successful payments" />
          <KpiCard
            label="Payments"
            icon={CircleCheck}
            tone="good"
            loading={!s}
            value={formatNumber(s?.total_payments)}
            hint={s ? `${formatNumber(s.successful_payments)} succeeded · ${formatNumber(s.failed_payments)} failed` : undefined}
          />
          <KpiCard label="Success rate" icon={Gauge} loading={!s} value={formatPercent(s?.success_rate)} />
          <KpiCard
            label="Flagged"
            icon={AlertTriangle}
            tone="warn"
            loading={!s}
            value={formatNumber(s?.flagged_transactions)}
            hint={s ? `${formatNumber(s.blocked_transactions)} blocked` : undefined}
          />
        </KpiGrid>
      )}

      <div className="mb-6 grid grid-cols-2 gap-3 lg:grid-cols-4">
        <KpiCard
          label="Merchants"
          icon={Store}
          loading={!ms && !merchantStats.error}
          value={merchantStats.error ? "—" : formatNumber(ms?.total)}
          hint={ms ? `${formatNumber(ms.active)} active · ${formatNumber(ms.pending_verification)} pending · ${formatNumber(ms.suspended)} suspended` : undefined}
        />
        <KpiCard
          label="Pending reviews"
          icon={ShieldAlert}
          tone="warn"
          loading={!f && !fraud.error}
          value={fraud.error ? "—" : formatNumber(f?.pending_reviews)}
          hint={<Link href="/admin/fraud" className="text-brand-600 hover:underline">Open review queue</Link>}
        />
        <KpiCard
          label="AI latency"
          icon={Timer}
          loading={!f && !fraud.error}
          value={f?.avg_ai_latency_ms != null ? `${Math.round(f.avg_ai_latency_ms)} ms` : "—"}
          hint={f ? `${formatNumber(f.ai_failures)} AI failures · ${f.provider_configured}` : undefined}
        />
        <KpiCard
          label="Held funds"
          icon={Scale}
          tone="warn"
          loading={!l && !ledger.error}
          value={ledger.error ? "—" : formatINRShort(l?.total_held)}
          hint="Across all merchants"
        />
      </div>

      <Card className="mb-6">
        <CardHeader title="Platform revenue" description="Successful payment volume" action={<GranularityToggle value={granularity} onChange={setGranularity} />} />
        <div className="p-5">
          {revenue.error && !revenue.data ? (
            <ErrorState error={revenue.error} onRetry={revenue.reload} compact />
          ) : !revenue.data ? (
            <Skeleton className="h-72" />
          ) : (
            <RevenueChart data={revenue.data.data} granularity={revenue.data.granularity ?? granularity} />
          )}
        </div>
      </Card>

      <div className="mb-6 grid gap-6 lg:grid-cols-3">
        <Card>
          <CardHeader title="Payments by status" />
          <div className="p-5">
            {breakdown.error && !breakdown.data ? (
              <ErrorState error={breakdown.error} onRetry={breakdown.reload} compact />
            ) : !breakdown.data ? (
              <Skeleton className="h-44" />
            ) : (
              <StatusDonut centerLabel="payments" slices={breakdown.data.data.map((d) => ({ key: d.status, value: d.count }))} />
            )}
          </div>
        </Card>

        <Card>
          <CardHeader
            title="Ledger"
            action={
              l ? (
                l.trial_balance_ok ? (
                  <Badge tone="green">Trial balance OK</Badge>
                ) : (
                  <Badge tone="red">Trial balance off</Badge>
                )
              ) : undefined
            }
          />
          {ledger.error && !l ? (
            <ErrorState error={ledger.error} onRetry={ledger.reload} compact />
          ) : !l ? (
            <Skeleton className="m-5 h-40" />
          ) : (
            <KeyValue
              items={[
                ["Total received", formatINRShort(l.total_received)],
                ["Available", formatINRShort(l.total_available)],
                ["Held", formatINRShort(l.total_held)],
                ["Paid out", formatINRShort(l.total_paid_out)],
                ["Reversed", formatINRShort(l.total_reversed)],
                ["Journal entries", formatNumber(l.entries)],
              ]}
            />
          )}
        </Card>

        <Card>
          <CardHeader title="Fraud decisions" description={f ? `${formatNumber(f.total)} assessments` : undefined} />
          <div className="p-5">
            {fraud.error && !f ? (
              <ErrorState error={fraud.error} onRetry={fraud.reload} compact />
            ) : !f ? (
              <Skeleton className="h-40" />
            ) : (
              <BarList
                items={(["ALLOW", "REVIEW", "BLOCK"] as const).map((d) => ({ key: d, value: f.by_decision?.[d] ?? 0 }))}
              />
            )}
          </div>
        </Card>
      </div>

      <Card>
        <CardHeader title="Top merchants" description="By successful volume" />
        <DataTable
          rows={merchants.data ? [...merchants.data.data].sort((a, b) => b.total_volume - a.total_volume) : undefined}
          columns={[
            { header: "Merchant", cell: (m) => <Mono className="text-ink">{m.merchant_id}</Mono> },
            { header: "Volume", cell: (m) => <span className="font-semibold text-ink">{formatINRShort(m.total_volume)}</span>, align: "right" },
            { header: "Payments", cell: (m) => formatNumber(m.payments), align: "right" },
            { header: "Success rate", cell: (m) => formatPercent(m.success_rate), align: "right" },
            { header: "Flagged", cell: (m) => formatNumber(m.flagged), align: "right" },
          ]}
          rowKey={(m) => m.merchant_id}
          rowHref={(m) => `/admin/merchants/${m.merchant_id}`}
          loading={merchants.loading}
          error={merchants.error}
          onRetry={merchants.reload}
          emptyTitle="No merchant activity yet"
        />
      </Card>
    </>
  );
}

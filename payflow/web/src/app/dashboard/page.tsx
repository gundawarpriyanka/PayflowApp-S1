"use client";

import Link from "next/link";
import { useState } from "react";
import { AlertTriangle, CircleCheck, CircleX, Download, Gauge, IndianRupee, Lock, Receipt, Wallet } from "lucide-react";
import { useApi } from "@/lib/hooks";
import { formatINR, formatINRShort, formatNumber, formatPercent } from "@/lib/format";
import type { AnalyticsFraudStats, AnalyticsSummary, DataList, Granularity, PaymentFact, RevenueSeries, StatusBreakdown } from "@/lib/types";
import { useSession } from "@/components/app-shell";
import { KpiCard, KpiGrid } from "@/components/kpi";
import { BarList, RevenueChart, StatusDonut } from "@/components/charts";
import { factColumns, GranularityToggle } from "@/components/payments-ui";
import { DataTable } from "@/components/ui/data-table";
import { ErrorState } from "@/components/ui/misc";
import { buttonClass, Card, CardHeader, PageHeader, Skeleton } from "@/components/ui/primitives";

export default function DashboardHome() {
  const me = useSession();
  const [granularity, setGranularity] = useState<Granularity>("day");
  const summary = useApi<AnalyticsSummary>("/api/v1/analytics/summary");
  const revenue = useApi<RevenueSeries>(`/api/v1/analytics/revenue?granularity=${granularity}`);
  const breakdown = useApi<StatusBreakdown>("/api/v1/analytics/status-breakdown");
  const fraud = useApi<AnalyticsFraudStats>("/api/v1/analytics/fraud-stats");
  const recent = useApi<DataList<PaymentFact>>("/api/v1/analytics/recent?limit=10");
  const s = summary.data;
  const firstName = me.user.name?.split(" ")[0];

  return (
    <>
      <PageHeader
        title={firstName ? `Welcome back, ${firstName}` : "Home"}
        description="Your payments at a glance. Times are shown in IST."
        actions={
          <a href="/api/v1/analytics/export.csv" download="payments.csv" className={buttonClass("secondary")}>
            <Download className="size-4" /> Export CSV
          </a>
        }
      />

      {summary.error && !s ? (
        <Card className="mb-6">
          <ErrorState error={summary.error} onRetry={summary.reload} compact />
        </Card>
      ) : (
        <KpiGrid className="mb-6">
          <KpiCard label="Total volume" icon={IndianRupee} loading={!s} value={formatINRShort(s?.total_volume)} hint="Successful payments" />
          <KpiCard
            label="Successful"
            icon={CircleCheck}
            tone="good"
            loading={!s}
            value={formatNumber(s?.successful_payments)}
            hint={s ? `of ${formatNumber(s.total_payments)} payments` : undefined}
          />
          <KpiCard
            label="Failed"
            icon={CircleX}
            tone="bad"
            loading={!s}
            value={formatNumber(s?.failed_payments)}
            hint={s ? `${formatNumber(s.pending_payments)} pending · ${formatNumber(s.cancelled_payments)} cancelled` : undefined}
          />
          <KpiCard label="Success rate" icon={Gauge} loading={!s} value={formatPercent(s?.success_rate)} hint="Succeeded ÷ (succeeded + failed)" />
          <KpiCard label="Average payment" icon={Receipt} loading={!s} value={formatINRShort(s?.average_transaction_value)} />
          <KpiCard label="Available balance" icon={Wallet} tone="good" loading={!s} value={formatINRShort(s?.available_balance)} hint="Ready to pay out" />
          <KpiCard label="Held balance" icon={Lock} tone="warn" loading={!s} value={formatINRShort(s?.held_balance)} hint="Under fraud review" />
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

      <Card className="mb-6">
        <CardHeader
          title="Revenue"
          description="Volume of successful payments"
          action={<GranularityToggle value={granularity} onChange={setGranularity} />}
        />
        <div className="p-5">
          {revenue.error && !revenue.data ? (
            <ErrorState error={revenue.error} onRetry={revenue.reload} compact />
          ) : !revenue.data ? (
            <Skeleton className="h-72" />
          ) : (
            <div className={revenue.loading ? "opacity-60 transition-opacity" : undefined}>
              <RevenueChart data={revenue.data.data} granularity={revenue.data.granularity ?? granularity} />
            </div>
          )}
        </div>
      </Card>

      <div className="mb-6 grid gap-6 lg:grid-cols-2">
        <Card>
          <CardHeader title="Payments by status" description="All payments to date" />
          <div className="p-5">
            {breakdown.error && !breakdown.data ? (
              <ErrorState error={breakdown.error} onRetry={breakdown.reload} compact />
            ) : !breakdown.data ? (
              <Skeleton className="h-44" />
            ) : (
              <StatusDonut
                centerLabel="payments"
                slices={breakdown.data.data.map((d) => ({ key: d.status, value: d.count, sub: formatINRShort(d.volume) }))}
              />
            )}
          </div>
        </Card>
        <Card>
          <CardHeader
            title="Fraud checks"
            description={fraud.data ? `${formatINR(fraud.data.flagged_volume)} in flagged payments` : "Risk scoring on your payments"}
          />
          <div className="grid gap-6 p-5 sm:grid-cols-2">
            {fraud.error && !fraud.data ? (
              <div className="sm:col-span-2">
                <ErrorState error={fraud.error} onRetry={fraud.reload} compact />
              </div>
            ) : !fraud.data ? (
              <>
                <Skeleton className="h-36" />
                <Skeleton className="h-36" />
              </>
            ) : (
              <>
                <div>
                  <p className="mb-3 text-xs font-medium text-slate-500">Risk level</p>
                  <BarList items={fraud.data.by_risk_level.map((r) => ({ key: r.risk_level, value: r.count }))} />
                </div>
                <div>
                  <p className="mb-3 text-xs font-medium text-slate-500">Decision</p>
                  <BarList items={fraud.data.by_decision.map((r) => ({ key: r.decision, value: r.count }))} />
                </div>
              </>
            )}
          </div>
        </Card>
      </div>

      <Card>
        <CardHeader
          title="Recent payments"
          action={
            <Link href="/dashboard/payments" className="text-sm font-medium text-brand-600 hover:text-brand-700">
              View all
            </Link>
          }
        />
        <DataTable
          rows={recent.data?.data}
          columns={factColumns}
          rowKey={(p) => p.payment_id}
          rowHref={(p) => `/dashboard/payments/${p.payment_id}`}
          loading={recent.loading}
          error={recent.error}
          onRetry={recent.reload}
          emptyTitle="No payments yet"
          emptyDescription="Create a payment with your secret key and it will show up here."
          emptyAction={
            <Link href="/docs#create" className={buttonClass("secondary", "sm")}>
              See how to create a payment
            </Link>
          }
        />
      </Card>
    </>
  );
}

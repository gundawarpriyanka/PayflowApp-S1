"use client";

import { useState } from "react";
import { Banknote, CircleCheck, Lock, RotateCcw, TrendingUp, Wallet } from "lucide-react";
import { useApi, useDebounced } from "@/lib/hooks";
import { formatINRShort, formatNumber } from "@/lib/format";
import type { LedgerSummary } from "@/lib/types";
import { KpiCard } from "@/components/kpi";
import { LedgerEntries } from "@/components/ledger-ui";
import { Badge } from "@/components/ui/badge";
import { ErrorState } from "@/components/ui/misc";
import { Card, CardHeader, Input, PageHeader } from "@/components/ui/primitives";

export default function AdminLedgerPage() {
  const summary = useApi<LedgerSummary>("/api/v1/admin/ledger/summary");
  const [merchant, setMerchant] = useState("");
  const dm = useDebounced(merchant.trim());
  const l = summary.data;

  return (
    <>
      <PageHeader
        title="Ledger"
        description="Platform-wide double-entry ledger. Every journal entry must balance."
        actions={
          l ? (
            l.trial_balance_ok ? (
              <Badge tone="green" className="px-3 py-1 text-sm">
                <CircleCheck className="size-4" /> Trial balance OK – debits equal credits
              </Badge>
            ) : (
              <Badge tone="red" className="px-3 py-1 text-sm">
                Trial balance does not balance
              </Badge>
            )
          ) : undefined
        }
      />
      {summary.error && !l ? (
        <Card className="mb-6">
          <ErrorState error={summary.error} onRetry={summary.reload} compact />
        </Card>
      ) : (
        <div className="mb-6 grid grid-cols-2 gap-3 md:grid-cols-3 xl:grid-cols-6">
          <KpiCard label="Total received" icon={TrendingUp} loading={!l} value={formatINRShort(l?.total_received)} />
          <KpiCard label="Available" icon={Wallet} tone="good" loading={!l} value={formatINRShort(l?.total_available)} />
          <KpiCard label="Held" icon={Lock} tone="warn" loading={!l} value={formatINRShort(l?.total_held)} />
          <KpiCard label="Paid out" icon={Banknote} loading={!l} value={formatINRShort(l?.total_paid_out)} />
          <KpiCard label="Reversed" icon={RotateCcw} tone="bad" loading={!l} value={formatINRShort(l?.total_reversed)} />
          <KpiCard label="Entries" loading={!l} value={formatNumber(l?.entries)} />
        </div>
      )}
      <Card>
        <CardHeader
          title="Journal entries"
          action={<Input value={merchant} onChange={(e) => setMerchant(e.target.value)} placeholder="Filter by merchant ID" className="w-52" aria-label="Merchant ID" />}
        />
        <LedgerEntries key={dm} basePath="/api/v1/admin/ledger/entries" merchantId={dm || undefined} showMerchant />
      </Card>
    </>
  );
}

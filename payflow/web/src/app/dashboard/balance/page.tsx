"use client";

import { useState } from "react";
import { ArrowUpRight, Banknote, Lock, Wallet, TrendingUp } from "lucide-react";
import { apiPost, toApiError } from "@/lib/api";
import { useApi } from "@/lib/hooks";
import { formatDateTime, formatINR, formatINRShort, rupeesToPaise } from "@/lib/format";
import type { Balance, DataList, Payout } from "@/lib/types";
import { useCanWrite } from "@/components/app-shell";
import { KpiCard, KpiGrid } from "@/components/kpi";
import { LedgerEntries } from "@/components/ledger-ui";
import { StatusBadge } from "@/components/ui/badge";
import { DataTable } from "@/components/ui/data-table";
import { Modal } from "@/components/ui/modal";
import { ErrorState, InlineError } from "@/components/ui/misc";
import { Button, Card, CardHeader, Field, Input, Mono, PageHeader } from "@/components/ui/primitives";
import { useToast } from "@/components/ui/toast";

export default function BalancePage() {
  const balance = useApi<Balance>("/api/v1/balance");
  const payouts = useApi<DataList<Payout>>("/api/v1/payouts");
  const [open, setOpen] = useState(false);
  const [ledgerKey, setLedgerKey] = useState(0);
  const canWrite = useCanWrite();
  const b = balance.data;

  return (
    <>
      <PageHeader
        title="Balance"
        description="Funds from successful payments. No fees are deducted – you receive the full amount."
        actions={
          <Button onClick={() => setOpen(true)} disabled={!b || b.available <= 0 || !canWrite}>
            <ArrowUpRight className="size-4" /> Pay out
          </Button>
        }
      />

      {balance.error && !b ? (
        <Card className="mb-6">
          <ErrorState error={balance.error} onRetry={balance.reload} compact />
        </Card>
      ) : (
        <KpiGrid className="mb-6">
          <KpiCard label="Available" icon={Wallet} tone="good" loading={!b} value={formatINRShort(b?.available)} hint="Ready to pay out" />
          <KpiCard label="Held" icon={Lock} tone="warn" loading={!b} value={formatINRShort(b?.held)} hint="Waiting for fraud review" />
          <KpiCard label="Paid out" icon={Banknote} loading={!b} value={formatINRShort(b?.paid_out)} hint="Sent to your bank" />
          <KpiCard label="Total received" icon={TrendingUp} loading={!b} value={formatINRShort(b?.total_received)} hint="All successful payments" />
        </KpiGrid>
      )}

      <div className="grid gap-6 xl:grid-cols-[minmax(0,1.6fr)_minmax(0,1fr)]">
        <Card>
          <CardHeader title="Ledger" description="Double-entry journal: every entry's debits equal its credits." />
          <LedgerEntries key={ledgerKey} basePath="/api/v1/ledger/entries" />
        </Card>
        <Card className="self-start">
          <CardHeader title="Payouts" />
          <DataTable
            rows={payouts.data?.data}
            columns={[
              { header: "Amount", cell: (p) => <span className="font-semibold text-ink tabular">{formatINR(p.amount)}</span> },
              { header: "Status", cell: (p) => <StatusBadge status={p.status} /> },
              { header: "Payout", cell: (p) => <Mono className="text-slate-500">{p.payout_id}</Mono>, hideOnMobile: true },
              { header: "Date", cell: (p) => <span className="text-slate-500">{formatDateTime(p.created_at)}</span>, align: "right" },
            ]}
            rowKey={(p) => p.payout_id}
            loading={payouts.loading}
            error={payouts.error}
            onRetry={payouts.reload}
            emptyTitle="No payouts yet"
            emptyDescription="Pay out your available balance to your bank account at any time."
          />
        </Card>
      </div>

      {b && (
        <PayoutDialog
          open={open}
          available={b.available}
          onClose={() => setOpen(false)}
          onDone={() => {
            setOpen(false);
            balance.reload();
            payouts.reload();
            setLedgerKey((k) => k + 1);
          }}
        />
      )}
    </>
  );
}

function PayoutDialog({ open, available, onClose, onDone }: { open: boolean; available: number; onClose: () => void; onDone: () => void }) {
  const toast = useToast();
  const [value, setValue] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const paise = rupeesToPaise(value);
  const tooMuch = paise !== null && paise > available;

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    if (paise === null) return setError("Enter an amount in rupees, like 1500 or 1500.50.");
    if (tooMuch) return setError(`You can pay out at most ${formatINR(available)}.`);
    setSaving(true);
    setError(null);
    try {
      await apiPost<Payout>("/api/v1/payouts", { amount: paise });
      toast.success("Payout sent", `${formatINR(paise)} is on its way to your bank.`);
      setValue("");
      onDone();
    } catch (err) {
      setError(toApiError(err).detail);
    } finally {
      setSaving(false);
    }
  }

  return (
    <Modal
      open={open}
      onClose={onClose}
      title="Pay out to your bank"
      description="Test mode settles instantly. The amount moves from your available balance to payouts."
      size="sm"
    >
      <form onSubmit={submit} className="space-y-4">
        <Field label="Amount (₹)" htmlFor="payout-amount" hint={`Available: ${formatINR(available)}`}>
          <div className="flex gap-2">
            <Input
              id="payout-amount"
              inputMode="decimal"
              placeholder="0.00"
              value={value}
              onChange={(e) => {
                setValue(e.target.value);
                setError(null);
              }}
              aria-invalid={tooMuch}
            />
            <Button variant="secondary" onClick={() => setValue((available / 100).toFixed(2))}>
              Max
            </Button>
          </div>
        </Field>
        <InlineError message={error} />
        <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
          <Button variant="secondary" onClick={onClose}>
            Cancel
          </Button>
          <Button type="submit" loading={saving} disabled={!value}>
            {paise ? `Pay out ${formatINR(paise)}` : "Pay out"}
          </Button>
        </div>
      </form>
    </Modal>
  );
}

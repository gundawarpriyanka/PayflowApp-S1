"use client";

import { useState } from "react";
import { BookOpen } from "lucide-react";
import { useApi } from "@/lib/hooks";
import { qs } from "@/lib/api";
import { formatDateTime, formatINR, humanize } from "@/lib/format";
import type { LedgerEntry, Paged } from "@/lib/types";
import { StatusBadge } from "./ui/badge";
import { ErrorState, Pagination, TableSkeleton } from "./ui/misc";
import { EmptyState, Mono } from "./ui/primitives";

const ACCOUNT_LABEL: Record<string, string> = {
  CUSTOMER_FUNDS_CLEARING: "Customer funds clearing",
  MERCHANT_AVAILABLE: "Merchant available",
  MERCHANT_HELD: "Merchant held",
  PAYOUT_CLEARING: "Payout clearing",
  REFUND_CLEARING: "Reversal clearing",
};

/** Journal entries with their balanced postings (debits left, credits right). */
export function LedgerEntries({ basePath, merchantId, showMerchant }: { basePath: string; merchantId?: string; showMerchant?: boolean }) {
  const [page, setPage] = useState(0);
  const res = useApi<Paged<LedgerEntry>>(basePath + qs({ merchant_id: merchantId, page, size: 20 }));
  const rows = res.data?.data;

  if (res.error && !rows) return <ErrorState error={res.error} onRetry={res.reload} />;
  if (!rows) return <TableSkeleton cols={4} />;
  if (!rows.length)
    return <EmptyState icon={BookOpen} title="No ledger entries yet" description="Entries are written when payments succeed, holds are released or reversed, and payouts are made." />;

  return (
    <>
      <ul className={res.loading ? "divide-y divide-slate-100 opacity-60" : "divide-y divide-slate-100"}>
        {rows.map((e) => (
          <li key={e.entry_id} className="grid gap-3 px-5 py-4 md:grid-cols-[minmax(0,1fr)_minmax(0,1.3fr)]">
            <div className="min-w-0">
              <div className="flex flex-wrap items-center gap-2">
                <StatusBadge status={e.entry_type} />
                <span className="font-semibold text-ink tabular">{formatINR(e.amount)}</span>
              </div>
              <p className="mt-1 truncate text-sm text-slate-600">{e.description || humanize(e.entry_type)}</p>
              <p className="mt-0.5 text-xs text-slate-400">
                <Mono>{e.entry_id}</Mono> · {e.source_id} · {formatDateTime(e.created_at)}
                {showMerchant && e.merchant_id ? ` · ${e.merchant_id}` : ""}
              </p>
            </div>
            <table className="w-full self-center text-xs">
              <thead className="sr-only">
                <tr>
                  <th>Account</th>
                  <th>Debit</th>
                  <th>Credit</th>
                </tr>
              </thead>
              <tbody>
                {(e.postings ?? []).map((p, i) => (
                  <tr key={i} className="text-slate-600">
                    <td className="py-0.5 pr-3">
                      <span className={p.direction === "DEBIT" ? "" : "pl-4"}>{ACCOUNT_LABEL[p.account_type] ?? humanize(p.account_type)}</span>
                    </td>
                    <td className="w-28 py-0.5 text-right tabular">{p.direction === "DEBIT" ? <span className="text-ink">DR {formatINR(p.amount)}</span> : ""}</td>
                    <td className="w-28 py-0.5 text-right tabular">{p.direction === "CREDIT" ? <span className="text-ink">CR {formatINR(p.amount)}</span> : ""}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </li>
        ))}
      </ul>
      <Pagination page={res.data?.page ?? page} size={res.data?.size ?? 20} total={res.data?.total ?? rows.length} onPage={setPage} />
    </>
  );
}

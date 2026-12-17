"use client";

import { useState } from "react";
import { ScrollText } from "lucide-react";
import { qs } from "@/lib/api";
import { useApi, useDebounced } from "@/lib/hooks";
import { formatDateTime, humanize } from "@/lib/format";
import type { AuditLog, Paged } from "@/lib/types";
import { FilterBar, StatusSelect } from "./payments-ui";
import { Badge } from "./ui/badge";
import { ErrorState, Pagination, TableSkeleton } from "./ui/misc";
import { EmptyState, Input, Mono } from "./ui/primitives";

export const AUDIT_ACTIONS = [
  "MERCHANT_REGISTERED",
  "EMAIL_VERIFIED",
  "LOGIN_SUCCESS",
  "LOGIN_FAILED",
  "API_KEY_CREATED",
  "API_KEY_REVOKED",
  "WEBHOOK_ENDPOINT_CREATED",
  "WEBHOOK_ENDPOINT_DELETED",
  "MERCHANT_STATUS_CHANGED",
  "PROFILE_UPDATED",
];

function actionTone(a: string) {
  if (a.includes("FAILED") || a.includes("REVOKED") || a.includes("DELETED")) return "red" as const;
  if (a.includes("STATUS")) return "amber" as const;
  if (a.includes("CREATED") || a.includes("VERIFIED") || a.includes("REGISTERED")) return "green" as const;
  return "gray" as const;
}

function DetailsCell({ details }: { details: unknown }) {
  if (details === null || details === undefined || (typeof details === "object" && Object.keys(details as object).length === 0))
    return <span className="text-slate-400">—</span>;
  if (typeof details !== "object") return <span className="text-slate-600">{String(details)}</span>;
  return (
    <span className="flex flex-wrap gap-1">
      {Object.entries(details as Record<string, unknown>).map(([k, v]) => (
        <span key={k} className="rounded bg-slate-100 px-1.5 py-0.5 font-mono text-[11px] text-slate-600">
          {k}={typeof v === "object" ? JSON.stringify(v) : String(v)}
        </span>
      ))}
    </span>
  );
}

export function AuditLogTable({ merchantId }: { merchantId?: string }) {
  const [action, setAction] = useState("");
  const [merchant, setMerchant] = useState("");
  const [page, setPage] = useState(0);
  const dm = useDebounced(merchant.trim());
  const res = useApi<Paged<AuditLog>>(
    "/api/v1/admin/audit-logs" + qs({ merchant_id: merchantId ?? dm, action, page, size: 25 }),
  );
  const rows = res.data?.data;

  return (
    <>
      <FilterBar>
        {!merchantId && (
          <Input
            value={merchant}
            onChange={(e) => {
              setMerchant(e.target.value);
              setPage(0);
            }}
            placeholder="Merchant ID"
            className="w-48"
            aria-label="Merchant ID"
          />
        )}
        <StatusSelect
          value={action}
          onChange={(v) => {
            setAction(v);
            setPage(0);
          }}
          options={AUDIT_ACTIONS}
          allLabel="All actions"
          label="Action"
        />
      </FilterBar>
      {res.error && !rows ? (
        <ErrorState error={res.error} onRetry={res.reload} />
      ) : !rows ? (
        <TableSkeleton cols={4} />
      ) : rows.length === 0 ? (
        <EmptyState icon={ScrollText} title="No audit events" description="Sign-ins, key changes and status changes are recorded here." />
      ) : (
        <div className={res.loading ? "overflow-x-auto opacity-60" : "overflow-x-auto"}>
          <table className="w-full text-sm">
            <thead>
              <tr className="border-b border-slate-100 bg-slate-50/60 text-left text-xs text-slate-500">
                <th className="px-5 py-2.5 font-medium">When</th>
                <th className="px-5 py-2.5 font-medium">Action</th>
                <th className="px-5 py-2.5 font-medium">Actor</th>
                {!merchantId && <th className="px-5 py-2.5 font-medium">Merchant</th>}
                <th className="px-5 py-2.5 font-medium">Details</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {rows.map((r) => (
                <tr key={String(r.id)} className="align-top">
                  <td className="px-5 py-3 whitespace-nowrap text-slate-500">{formatDateTime(r.created_at)}</td>
                  <td className="px-5 py-3 whitespace-nowrap">
                    <Badge tone={actionTone(r.action)}>{humanize(r.action)}</Badge>
                  </td>
                  <td className="px-5 py-3 whitespace-nowrap text-slate-600">
                    {r.actor_role ? humanize(r.actor_role) : "System"}
                    {r.actor_user_id && <span className="block font-mono text-[11px] text-slate-400">{r.actor_user_id.slice(0, 8)}…</span>}
                  </td>
                  {!merchantId && <td className="px-5 py-3 whitespace-nowrap">{r.merchant_id ? <Mono className="text-slate-600">{r.merchant_id}</Mono> : "—"}</td>}
                  <td className="max-w-md px-5 py-3">
                    <DetailsCell details={r.details} />
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {res.data && res.data.total > 0 && <Pagination page={res.data.page ?? page} size={res.data.size ?? 25} total={res.data.total} onPage={setPage} />}
    </>
  );
}

"use client";

import { useState } from "react";
import { qs } from "@/lib/api";
import { useApi, useDebounced } from "@/lib/hooks";
import { formatDate, formatNumber } from "@/lib/format";
import type { Merchant, MerchantStats, Paged } from "@/lib/types";
import { FilterBar, SearchInput, StatusSelect } from "@/components/payments-ui";
import { StatusBadge } from "@/components/ui/badge";
import { DataTable } from "@/components/ui/data-table";
import { Pagination } from "@/components/ui/misc";
import { Card, Mono, PageHeader } from "@/components/ui/primitives";
import { Tabs } from "@/components/ui/tabs";

export default function AdminMerchantsPage() {
  const [status, setStatus] = useState("");
  const [q, setQ] = useState("");
  const [page, setPage] = useState(0);
  const dq = useDebounced(q.trim());
  const stats = useApi<MerchantStats>("/api/v1/admin/merchants/stats");
  const res = useApi<Paged<Merchant>>("/api/v1/admin/merchants" + qs({ status, q: dq, page, size: 20 }));
  const st = stats.data;

  return (
    <>
      <PageHeader title="Merchants" description="Businesses using PayFlow. Activate or suspend accounts from the merchant's page." />
      <Tabs
        value={status}
        onChange={(v) => {
          setStatus(v);
          setPage(0);
        }}
        items={[
          { value: "", label: "All", count: st?.total },
          { value: "ACTIVE", label: "Active", count: st?.active },
          { value: "PENDING_VERIFICATION", label: "Pending verification", count: st?.pending_verification },
          { value: "SUSPENDED", label: "Suspended", count: st?.suspended },
        ]}
      />
      <Card>
        <FilterBar>
          <SearchInput
            value={q}
            onChange={(v) => {
              setQ(v);
              setPage(0);
            }}
            placeholder="Search name, email or merchant ID"
          />
          <StatusSelect
            value={status}
            onChange={(v) => {
              setStatus(v);
              setPage(0);
            }}
            options={["REGISTERED", "PENDING_VERIFICATION", "ACTIVE", "SUSPENDED"]}
          />
        </FilterBar>
        <DataTable
          rows={res.data?.data}
          columns={[
            {
              header: "Business",
              cell: (m) => (
                <div>
                  <p className="font-medium text-ink">{m.business_name}</p>
                  <p className="text-xs text-slate-500">{m.user_email ?? m.email}</p>
                </div>
              ),
            },
            { header: "Merchant ID", cell: (m) => <Mono className="text-slate-600">{m.merchant_id}</Mono> },
            { header: "Status", cell: (m) => <StatusBadge status={m.status} /> },
            { header: "Type", cell: (m) => <span className="text-slate-600">{m.business_type}</span>, hideOnMobile: true },
            { header: "Owner", cell: (m) => <span className="text-slate-600">{m.owner_name}</span>, hideOnMobile: true },
            { header: "Joined", cell: (m) => <span className="text-slate-500">{formatDate(m.created_at)}</span>, align: "right" },
          ]}
          rowKey={(m) => m.merchant_id}
          rowHref={(m) => `/admin/merchants/${m.merchant_id}`}
          loading={res.loading}
          error={res.error}
          onRetry={res.reload}
          emptyTitle={q || status ? "No merchants match" : "No merchants yet"}
          emptyDescription={q || status ? "Try another search or status." : "Merchants appear here after they register."}
        />
        {res.data && res.data.total > 0 && <Pagination page={res.data.page ?? page} size={res.data.size ?? 20} total={res.data.total} onPage={setPage} />}
      </Card>
      {st && <p className="mt-3 text-xs text-slate-400">{formatNumber(st.total)} merchants in total.</p>}
    </>
  );
}

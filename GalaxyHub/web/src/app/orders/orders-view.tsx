"use client";

import Link from "next/link";
import { ChevronRight, Package } from "lucide-react";
import { api, errorMessage } from "@/lib/api";
import { formatPaise } from "@/lib/money";
import { formatDateTime, orderItemCount } from "@/lib/order-utils";
import { useAsync } from "@/lib/use-async";
import { ErrorNotice, PageTitle, StatusBadge } from "@/components/ui";

export function OrdersView() {
  const { data, error, loading, reload } = useAsync(() => api.orders(), []);
  const orders = [...(data ?? [])].sort((a, b) => (b.createdAt ?? "").localeCompare(a.createdAt ?? ""));

  return (
    <div className="container-page max-w-4xl! pt-10 sm:pt-14">
      <PageTitle title="Orders" subtitle="Track payments and deliveries for everything you've ordered." />
      {error ? (
        <ErrorNotice title="Your orders couldn't be loaded" message={errorMessage(error)} onRetry={reload} />
      ) : loading ? (
        <div className="space-y-3">
          {Array.from({ length: 3 }, (_, i) => (
            <div key={i} className="skeleton h-24 w-full rounded-3xl" />
          ))}
        </div>
      ) : orders.length === 0 ? (
        <div className="flex flex-col items-center rounded-3xl bg-mist/60 px-6 py-16 text-center">
          <Package className="size-8 text-ink-soft" aria-hidden />
          <p className="mt-4 text-lg font-semibold">No orders yet</p>
          <p className="mt-1 text-ink-soft">When you buy a phone, it will appear here.</p>
          <Link href="/phones" className="btn btn-primary mt-6">Browse phones</Link>
        </div>
      ) : (
        <ul className="space-y-3">
          {orders.map((o) => {
            const count = orderItemCount(o);
            const names = o.items?.map((i) => i.productName) ?? [];
            return (
              <li key={o.orderId}>
                <Link
                  href={`/orders/${o.orderId}`}
                  className="group flex items-center gap-4 rounded-3xl border border-line bg-white p-5 transition hover:border-ink/25 sm:p-6"
                >
                  <div className="min-w-0 flex-1">
                    <div className="flex flex-wrap items-center gap-3">
                      <p className="font-semibold">{o.orderId}</p>
                      <StatusBadge status={o.status} />
                    </div>
                    <p className="mt-1.5 truncate text-sm text-ink-soft">
                      {names.length > 0 ? [...new Set(names)].join(", ") : `${count} ${count === 1 ? "item" : "items"}`}
                    </p>
                    <p className="mt-1 text-xs text-ink-faint">Placed {formatDateTime(o.createdAt)}</p>
                  </div>
                  <p className="font-semibold tabular-nums">{formatPaise(o.total)}</p>
                  <ChevronRight className="size-5 text-ink-faint transition group-hover:translate-x-0.5 group-hover:text-ink" aria-hidden />
                </Link>
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}

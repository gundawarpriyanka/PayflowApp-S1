"use client";

import { useRouter } from "next/navigation";
import clsx from "clsx";
import { Inbox } from "lucide-react";
import type { ApiError } from "@/lib/api";
import { EmptyState } from "./primitives";
import { ErrorState, TableSkeleton } from "./misc";

export interface Column<T> {
  header: React.ReactNode;
  cell: (row: T) => React.ReactNode;
  align?: "left" | "right";
  className?: string;
  /** Hide on small screens to keep tables readable on phones. */
  hideOnMobile?: boolean;
}

export function DataTable<T>({
  rows,
  columns,
  rowKey,
  rowHref,
  onRowClick,
  loading,
  error,
  onRetry,
  emptyTitle = "Nothing here yet",
  emptyDescription,
  emptyAction,
}: {
  rows: T[] | undefined;
  columns: Column<T>[];
  rowKey: (row: T) => string;
  rowHref?: (row: T) => string;
  onRowClick?: (row: T) => void;
  loading?: boolean;
  error?: ApiError;
  onRetry?: () => void;
  emptyTitle?: string;
  emptyDescription?: React.ReactNode;
  emptyAction?: React.ReactNode;
}) {
  const router = useRouter();
  if (error && !rows?.length) return <ErrorState error={error} onRetry={onRetry} />;
  if (loading && !rows) return <TableSkeleton cols={Math.min(columns.length, 6)} />;
  if (!rows || rows.length === 0)
    return <EmptyState icon={Inbox} title={emptyTitle} description={emptyDescription} action={emptyAction} />;

  return (
    <div className={clsx("overflow-x-auto transition-opacity", loading && "opacity-60")}>
      <table className="w-full min-w-full text-sm">
        <thead>
          <tr className="border-b border-slate-100 bg-slate-50/60">
            {columns.map((c, i) => (
              <th
                key={i}
                scope="col"
                className={clsx(
                  "px-5 py-2.5 text-xs font-medium whitespace-nowrap text-slate-500",
                  c.align === "right" ? "text-right" : "text-left",
                  c.hideOnMobile && "hidden md:table-cell",
                )}
              >
                {c.header}
              </th>
            ))}
          </tr>
        </thead>
        <tbody className="divide-y divide-slate-100">
          {rows.map((row) => {
            const href = rowHref?.(row);
            const open = href ? () => router.push(href) : onRowClick ? () => onRowClick(row) : undefined;
            return (
              <tr
                key={rowKey(row)}
                onClick={open}
                onKeyDown={open ? (e) => e.key === "Enter" && open() : undefined}
                tabIndex={open ? 0 : undefined}
                className={clsx(open && "cursor-pointer hover:bg-slate-50 focus-visible:bg-brand-50/40")}
              >
                {columns.map((c, i) => (
                  <td
                    key={i}
                    className={clsx(
                      "px-5 py-3 align-middle whitespace-nowrap",
                      c.align === "right" ? "text-right tabular" : "text-left",
                      c.hideOnMobile && "hidden md:table-cell",
                      c.className,
                    )}
                  >
                    {c.cell(row)}
                  </td>
                ))}
              </tr>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}

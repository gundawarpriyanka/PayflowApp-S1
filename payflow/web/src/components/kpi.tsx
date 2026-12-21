import clsx from "clsx";
import { Skeleton } from "./ui/primitives";

export function KpiCard({
  label,
  value,
  hint,
  icon: Icon,
  tone = "default",
  loading,
}: {
  label: string;
  value: React.ReactNode;
  hint?: React.ReactNode;
  icon?: React.ComponentType<{ className?: string }>;
  tone?: "default" | "good" | "bad" | "warn";
  loading?: boolean;
}) {
  return (
    <div className="rounded-xl border border-slate-200 bg-white p-4 shadow-card">
      <div className="flex items-center justify-between gap-2">
        <p className="text-sm text-slate-500">{label}</p>
        {Icon && (
          <span
            className={clsx(
              "flex size-7 items-center justify-center rounded-lg",
              tone === "default" && "bg-brand-50 text-brand-600",
              tone === "good" && "bg-emerald-50 text-emerald-600",
              tone === "bad" && "bg-rose-50 text-rose-600",
              tone === "warn" && "bg-amber-50 text-amber-600",
            )}
          >
            <Icon className="size-4" />
          </span>
        )}
      </div>
      {loading ? (
        <Skeleton className="mt-2 h-7 w-28" />
      ) : (
        <p className="mt-1.5 truncate text-[22px] leading-8 font-semibold tracking-tight text-ink tabular">{value}</p>
      )}
      {hint && !loading && <p className="mt-0.5 truncate text-xs text-slate-500">{hint}</p>}
    </div>
  );
}

export function KpiGrid({ children, className }: { children: React.ReactNode; className?: string }) {
  return <div className={clsx("grid grid-cols-2 gap-3 lg:grid-cols-4", className)}>{children}</div>;
}

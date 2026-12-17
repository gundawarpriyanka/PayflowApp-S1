"use client";

import clsx from "clsx";

export function Tabs<T extends string>({
  value,
  onChange,
  items,
  className,
}: {
  value: T;
  onChange: (v: T) => void;
  items: { value: T; label: React.ReactNode; count?: number }[];
  className?: string;
}) {
  return (
    <div role="tablist" className={clsx("mb-4 flex gap-1 overflow-x-auto border-b border-slate-200", className)}>
      {items.map((i) => (
        <button
          key={i.value}
          type="button"
          role="tab"
          aria-selected={value === i.value}
          onClick={() => onChange(i.value)}
          className={clsx(
            "-mb-px flex items-center gap-2 border-b-2 px-3 py-2.5 text-sm font-medium whitespace-nowrap transition-colors",
            value === i.value ? "border-brand-500 text-brand-700" : "border-transparent text-slate-500 hover:text-ink",
          )}
        >
          {i.label}
          {typeof i.count === "number" && (
            <span
              className={clsx(
                "rounded-full px-1.5 py-0.5 text-[11px] font-semibold tabular",
                value === i.value ? "bg-brand-100 text-brand-700" : "bg-slate-100 text-slate-600",
              )}
            >
              {i.count}
            </span>
          )}
        </button>
      ))}
    </div>
  );
}

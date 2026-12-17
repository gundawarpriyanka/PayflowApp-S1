"use client";

import { useState } from "react";
import { AlertCircle, Loader2 } from "lucide-react";
import type { ColourSwatch } from "@/lib/types";
import { presentStatus, type Tone } from "@/lib/order-status";

export const PLACEHOLDER_IMAGE = "/products/placeholder.svg";

/** Product illustration with automatic fallback to the generic placeholder. */
export function ProductImage({
  src,
  alt,
  className = "",
  priority = false,
}: {
  src?: string | null;
  alt: string;
  className?: string;
  priority?: boolean;
}) {
  const wanted = src || PLACEHOLDER_IMAGE;
  // Remember which src failed so a new src (e.g. another colour) gets a fresh attempt.
  const [failedSrc, setFailedSrc] = useState<string | null>(null);
  const shown = failedSrc === wanted ? PLACEHOLDER_IMAGE : wanted;
  return (
    // Plain <img>: local SVG illustrations need no optimisation pipeline.
    // eslint-disable-next-line @next/next/no-img-element
    <img
      src={shown}
      alt={alt}
      className={className}
      loading={priority ? "eager" : "lazy"}
      fetchPriority={priority ? "high" : "auto"}
      draggable={false}
      onError={() => {
        if (shown !== PLACEHOLDER_IMAGE) setFailedSrc(wanted);
      }}
    />
  );
}

export function ColourDots({ colours, max = 5 }: { colours: ColourSwatch[]; max?: number }) {
  if (!colours?.length) return null;
  const shown = colours.slice(0, max);
  return (
    <div className="flex items-center gap-1.5" aria-label={`${colours.length} colours`}>
      {shown.map((c) => (
        <span
          key={c.name}
          title={c.name}
          className="size-3.5 rounded-full ring-1 ring-black/10 ring-offset-1"
          style={{ backgroundColor: c.hex }}
        />
      ))}
      {colours.length > max && <span className="text-xs text-ink-faint">+{colours.length - max}</span>}
    </div>
  );
}

const toneClasses: Record<Tone, string> = {
  success: "bg-success-soft text-success",
  pending: "bg-warning-soft text-warning",
  danger: "bg-danger-soft text-danger",
  neutral: "bg-mist text-ink-soft",
};

export function StatusBadge({ status }: { status: string }) {
  const p = presentStatus(status);
  return (
    <span
      className={`inline-flex items-center gap-1.5 rounded-full px-2.5 py-1 text-xs font-semibold ${toneClasses[p.tone]}`}
    >
      <span className="size-1.5 rounded-full bg-current" aria-hidden />
      {p.label}
    </span>
  );
}

export function Spinner({ className = "size-5" }: { className?: string }) {
  return <Loader2 className={`animate-spin ${className}`} aria-hidden />;
}

export function ErrorNotice({
  title = "Couldn't load this page",
  message,
  onRetry,
}: {
  title?: string;
  message: string;
  onRetry?: () => void;
}) {
  return (
    <div role="alert" className="flex flex-col items-start gap-4 rounded-3xl border border-line bg-mist/60 p-6 sm:flex-row sm:items-center">
      <div className="flex size-11 shrink-0 items-center justify-center rounded-full bg-white text-danger ring-1 ring-line">
        <AlertCircle className="size-5" aria-hidden />
      </div>
      <div className="flex-1">
        <p className="font-semibold">{title}</p>
        <p className="mt-0.5 text-sm text-ink-soft">{message}</p>
      </div>
      {onRetry && (
        <button type="button" onClick={onRetry} className="btn btn-outline btn-sm">
          Try again
        </button>
      )}
    </div>
  );
}

export function FormError({ message }: { message: string | null }) {
  if (!message) return null;
  return (
    <div role="alert" className="flex items-start gap-2 rounded-2xl bg-danger-soft px-4 py-3 text-sm text-danger">
      <AlertCircle className="mt-0.5 size-4 shrink-0" aria-hidden />
      <span>{message}</span>
    </div>
  );
}

export function StockLabel({ stock }: { stock: number }) {
  if (stock <= 0)
    return <span className="text-sm font-medium text-danger">Out of stock</span>;
  if (stock <= 5)
    return (
      <span className="inline-flex items-center gap-1.5 text-sm font-medium text-warning">
        <span className="size-1.5 rounded-full bg-current" aria-hidden />
        Only {stock} left
      </span>
    );
  return (
    <span className="inline-flex items-center gap-1.5 text-sm font-medium text-success">
      <span className="size-1.5 rounded-full bg-current" aria-hidden />
      In stock
    </span>
  );
}

export function PageTitle({ title, subtitle }: { title: string; subtitle?: React.ReactNode }) {
  return (
    <div className="mb-8 sm:mb-10">
      <h1 className="text-3xl font-semibold tracking-tight sm:text-4xl">{title}</h1>
      {subtitle && <p className="mt-2 text-ink-soft">{subtitle}</p>}
    </div>
  );
}

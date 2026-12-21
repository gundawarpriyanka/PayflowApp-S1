"use client";

import Link from "next/link";
import { useState } from "react";
import { Minus, Plus, Trash2 } from "lucide-react";
import { formatPaise } from "@/lib/money";
import { MAX_QTY_PER_SKU } from "@/lib/local-cart";
import { errorMessage } from "@/lib/api";
import type { CartItem } from "@/lib/types";
import { ProductImage } from "./ui";
import { useCart } from "./providers/cart-provider";
import { useToast } from "./providers/toast-provider";

export function QuantityStepper({
  value,
  max,
  onChange,
  disabled,
  size = "md",
}: {
  value: number;
  max: number;
  onChange: (v: number) => void;
  disabled?: boolean;
  size?: "sm" | "md";
}) {
  const btn =
    size === "sm"
      ? "size-8 flex items-center justify-center rounded-full text-ink hover:bg-white disabled:opacity-35 disabled:hover:bg-transparent"
      : "size-10 flex items-center justify-center rounded-full text-ink hover:bg-white disabled:opacity-35 disabled:hover:bg-transparent";
  return (
    <div className="inline-flex items-center rounded-full bg-mist p-1">
      <button type="button" className={btn} onClick={() => onChange(value - 1)} disabled={disabled || value <= 1} aria-label="Decrease quantity">
        <Minus className="size-4" />
      </button>
      <span className={`${size === "sm" ? "w-7 text-sm" : "w-9"} text-center font-semibold tabular-nums`} aria-live="polite">
        {value}
      </span>
      <button type="button" className={btn} onClick={() => onChange(value + 1)} disabled={disabled || value >= max} aria-label="Increase quantity">
        <Plus className="size-4" />
      </button>
    </div>
  );
}

export function CartLine({ item, compact = false, onNavigate }: { item: CartItem; compact?: boolean; onNavigate?: () => void }) {
  const { setQuantity, remove } = useCart();
  const { toast } = useToast();
  const [busy, setBusy] = useState(false);
  const max = Math.max(1, Math.min(MAX_QTY_PER_SKU, item.stock ?? MAX_QTY_PER_SKU));

  async function run(fn: () => Promise<void>) {
    setBusy(true);
    try {
      await fn();
    } catch (err) {
      toast({ tone: "error", title: "Cart not updated", description: errorMessage(err) });
    } finally {
      setBusy(false);
    }
  }

  return (
    <li className={`flex gap-4 ${compact ? "py-4" : "py-6"} ${busy ? "opacity-60" : ""} transition-opacity`}>
      <Link
        href={`/phones/${item.slug}`}
        onClick={onNavigate}
        className={`stage flex shrink-0 items-center justify-center rounded-2xl ${compact ? "size-20" : "size-28 sm:size-32"}`}
      >
        <ProductImage src={item.image} alt={item.productName} className="h-[85%] w-[85%] object-contain" />
      </Link>
      <div className="flex min-w-0 flex-1 flex-col">
        <div className="flex items-start justify-between gap-3">
          <div className="min-w-0">
            <Link href={`/phones/${item.slug}`} onClick={onNavigate} className="font-semibold hover:underline">
              {item.productName}
            </Link>
            <p className="mt-0.5 text-sm text-ink-soft">
              {item.colour}, {item.storage}
            </p>
            {!compact && <p className="mt-1 text-sm text-ink-faint">{formatPaise(item.unitPrice)} each</p>}
          </div>
          <p className="shrink-0 font-semibold tabular-nums">{formatPaise(item.lineTotal)}</p>
        </div>
        <div className="mt-auto flex items-center justify-between pt-3">
          <QuantityStepper
            size={compact ? "sm" : "md"}
            value={item.quantity}
            max={max}
            disabled={busy}
            onChange={(q) => run(() => setQuantity(item.sku, q))}
          />
          <button
            type="button"
            onClick={() => run(() => remove(item.sku))}
            disabled={busy}
            className="flex items-center gap-1.5 rounded-full px-3 py-2 text-sm text-ink-soft hover:bg-mist hover:text-danger"
          >
            <Trash2 className="size-4" aria-hidden />
            <span className={compact ? "sr-only" : ""}>Remove</span>
          </button>
        </div>
        {item.quantity >= MAX_QTY_PER_SKU && !compact && (
          <p className="mt-2 text-xs text-ink-faint">Limit of {MAX_QTY_PER_SKU} per customer.</p>
        )}
      </div>
    </li>
  );
}

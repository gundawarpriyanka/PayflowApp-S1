import type { Cart, CartItem } from "./types";

/** Maximum units of one SKU per order (contract §11). */
export const MAX_QTY_PER_SKU = 5;
export const LOCAL_CART_KEY = "galaxyhub.cart.v1";

/** A guest cart line: the SKU + quantity plus a display snapshot. */
export type LocalCartLine = Omit<CartItem, "lineTotal">;

export function clampQuantity(quantity: number, stock?: number): number {
  const cap = Math.min(MAX_QTY_PER_SKU, stock !== undefined && stock >= 0 ? stock : MAX_QTY_PER_SKU);
  if (!Number.isFinite(quantity)) return 0;
  return Math.max(0, Math.min(Math.floor(quantity), cap));
}

/** Adds (or increments) a line. Quantity is clamped to stock and the per-SKU max. */
export function addLine(lines: LocalCartLine[], line: LocalCartLine): LocalCartLine[] {
  const existing = lines.find((l) => l.sku === line.sku);
  if (!existing) {
    const quantity = clampQuantity(line.quantity, line.stock);
    return quantity > 0 ? [...lines, { ...line, quantity }] : lines;
  }
  return lines.map((l) =>
    l.sku === line.sku
      ? { ...l, ...line, quantity: clampQuantity(l.quantity + line.quantity, line.stock) }
      : l,
  );
}

/** Sets the quantity of a line; 0 removes it. */
export function setLineQuantity(lines: LocalCartLine[], sku: string, quantity: number): LocalCartLine[] {
  return lines
    .map((l) => (l.sku === sku ? { ...l, quantity: clampQuantity(quantity, l.stock) } : l))
    .filter((l) => l.quantity > 0);
}

export function removeLine(lines: LocalCartLine[], sku: string): LocalCartLine[] {
  return lines.filter((l) => l.sku !== sku);
}

/** Builds the same Cart shape the API returns. Total = Σ unitPrice × quantity (no tax, no delivery fee). */
export function toCart(lines: LocalCartLine[]): Cart {
  const items: CartItem[] = lines.map((l) => ({ ...l, lineTotal: l.unitPrice * l.quantity }));
  return {
    items,
    itemCount: items.reduce((a, i) => a + i.quantity, 0),
    total: items.reduce((a, i) => a + i.lineTotal, 0),
    currency: "INR",
  };
}

/** Payload for `POST /api/cart/merge`: one entry per SKU, quantities summed and capped. */
export function toMergePayload(lines: LocalCartLine[]): { items: { sku: string; quantity: number }[] } {
  const bySku = new Map<string, number>();
  for (const l of lines) {
    if (!l.sku) continue;
    bySku.set(l.sku, (bySku.get(l.sku) ?? 0) + Math.max(0, Math.floor(l.quantity)));
  }
  return {
    items: [...bySku.entries()]
      .map(([sku, quantity]) => ({ sku, quantity: Math.min(quantity, MAX_QTY_PER_SKU) }))
      .filter((i) => i.quantity > 0),
  };
}

function isLine(v: unknown): v is LocalCartLine {
  if (!v || typeof v !== "object") return false;
  const o = v as Record<string, unknown>;
  return typeof o.sku === "string" && typeof o.quantity === "number" && typeof o.unitPrice === "number";
}

/** Safe parse of whatever is in localStorage. Corrupt data yields an empty cart. */
export function parseLocalCart(raw: string | null): LocalCartLine[] {
  if (!raw) return [];
  try {
    const data: unknown = JSON.parse(raw);
    if (!Array.isArray(data)) return [];
    return data.filter(isLine).map((l) => ({ ...l, quantity: clampQuantity(l.quantity, l.stock) })).filter((l) => l.quantity > 0);
  } catch {
    return [];
  }
}

export function loadLocalCart(): LocalCartLine[] {
  if (typeof window === "undefined") return [];
  try {
    return parseLocalCart(window.localStorage.getItem(LOCAL_CART_KEY));
  } catch {
    return [];
  }
}

export function saveLocalCart(lines: LocalCartLine[]): void {
  if (typeof window === "undefined") return;
  try {
    if (lines.length === 0) window.localStorage.removeItem(LOCAL_CART_KEY);
    else window.localStorage.setItem(LOCAL_CART_KEY, JSON.stringify(lines));
  } catch {
    // Storage full or disabled – the cart simply won't persist.
  }
}

import { formatPaise } from "@/lib/money";
import type { OrderItem } from "@/lib/types";
import { ProductImage } from "./ui";

export function OrderItems({ items, total }: { items: OrderItem[]; total: number }) {
  return (
    <div>
      <ul className="divide-y divide-line">
        {items.map((i) => (
          <li key={i.sku} className="flex items-center gap-4 py-4">
            {i.image && (
              <div className="stage flex size-16 shrink-0 items-center justify-center rounded-xl">
                <ProductImage src={i.image} alt="" className="h-[85%] w-[85%] object-contain" />
              </div>
            )}
            <div className="min-w-0 flex-1">
              <p className="font-semibold">{i.productName}</p>
              <p className="text-sm text-ink-soft">
                {i.colour}, {i.storage} <span className="text-ink-faint">× {i.quantity}</span>
              </p>
            </div>
            <p className="font-medium tabular-nums">{formatPaise(i.lineTotal ?? i.unitPrice * i.quantity)}</p>
          </li>
        ))}
      </ul>
      <div className="flex items-center justify-between border-t border-line pt-4 text-sm">
        <span className="text-ink-soft">Delivery</span>
        <span className="font-medium text-success">Free</span>
      </div>
      <div className="mt-2 flex items-baseline justify-between">
        <span className="font-semibold">Total</span>
        <span className="text-xl font-semibold tabular-nums">{formatPaise(total)}</span>
      </div>
    </div>
  );
}

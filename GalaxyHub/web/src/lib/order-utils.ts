import type { Order, ShippingAddress } from "./types";

/** The API may return the address flat on the order or nested under `shipping`; merge both. */
export function orderAddress(o: Order): ShippingAddress {
  const nested = o.shipping ?? {};
  return {
    shippingName: o.shippingName ?? nested.shippingName,
    mobile: o.mobile ?? nested.mobile,
    addressLine1: o.addressLine1 ?? nested.addressLine1,
    addressLine2: o.addressLine2 ?? nested.addressLine2,
    city: o.city ?? nested.city,
    state: o.state ?? nested.state,
    pincode: o.pincode ?? nested.pincode,
  };
}

export function orderItemCount(o: Order): number {
  if (o.items?.length) return o.items.reduce((a, i) => a + i.quantity, 0);
  return o.itemCount ?? 0;
}

const dateFmt = new Intl.DateTimeFormat("en-IN", {
  day: "numeric",
  month: "short",
  year: "numeric",
  hour: "numeric",
  minute: "2-digit",
  timeZone: "Asia/Kolkata",
});

export function formatDateTime(iso?: string | null): string {
  if (!iso) return "—";
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? "—" : dateFmt.format(d);
}

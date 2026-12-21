import type { Metadata } from "next";
import { Suspense } from "react";
import { OrderDetailPage } from "./order-detail-view";

export const metadata: Metadata = { title: "Order details" };

export default function OrderPage() {
  return (
    <Suspense fallback={null}>
      <OrderDetailPage />
    </Suspense>
  );
}

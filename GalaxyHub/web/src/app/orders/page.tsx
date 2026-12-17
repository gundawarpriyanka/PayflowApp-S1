import type { Metadata } from "next";
import { RequireAuth } from "@/components/require-auth";
import { OrdersView } from "./orders-view";

export const metadata: Metadata = { title: "Orders" };

export default function OrdersPage() {
  return (
    <RequireAuth returnTo="/orders">
      <OrdersView />
    </RequireAuth>
  );
}

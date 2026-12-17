import type { Metadata } from "next";
import { RequireAuth } from "@/components/require-auth";
import { CheckoutView } from "./checkout-view";

export const metadata: Metadata = { title: "Checkout" };

export default function CheckoutPage() {
  return (
    <RequireAuth returnTo="/checkout">
      <CheckoutView />
    </RequireAuth>
  );
}

import { Suspense } from "react";
import type { Metadata } from "next";
import { Checkout, CheckoutSkeleton } from "./checkout";

export const metadata: Metadata = {
  title: "Checkout",
  robots: { index: false, follow: false },
  referrer: "no-referrer", // the session token is in the URL: never leak it to other sites
};

export default function CheckoutPage() {
  return (
    <Suspense fallback={<CheckoutSkeleton />}>
      <Checkout />
    </Suspense>
  );
}

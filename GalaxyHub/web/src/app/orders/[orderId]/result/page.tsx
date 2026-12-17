import type { Metadata } from "next";
import { Suspense } from "react";
import { ResultPage } from "./result-view";

export const metadata: Metadata = { title: "Payment status" };

export default function OrderResultPage() {
  return (
    <Suspense fallback={null}>
      <ResultPage />
    </Suspense>
  );
}

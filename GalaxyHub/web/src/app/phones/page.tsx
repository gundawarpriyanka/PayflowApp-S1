import type { Metadata } from "next";
import { Suspense } from "react";
import { ProductCardSkeleton } from "@/components/product-card";
import { PhonesView } from "./phones-view";

export const metadata: Metadata = { title: "Phones" };

export default function PhonesPage() {
  return (
    <Suspense
      fallback={
        <div className="container-page pt-14">
          <div className="skeleton h-12 w-64" />
          <div className="mt-16 grid grid-cols-1 gap-5 sm:grid-cols-2 lg:grid-cols-4">
            {Array.from({ length: 4 }, (_, i) => (
              <ProductCardSkeleton key={i} />
            ))}
          </div>
        </div>
      }
    >
      <PhonesView />
    </Suspense>
  );
}

import { Suspense } from "react";
import { ProductSkeleton, ProductView } from "./product-view";

export default function ProductPage() {
  return (
    <Suspense fallback={<ProductSkeleton />}>
      <ProductView />
    </Suspense>
  );
}

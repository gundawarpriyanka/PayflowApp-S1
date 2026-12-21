import Link from "next/link";
import { formatPaise } from "@/lib/money";
import type { ProductSummary } from "@/lib/types";
import { ColourDots, ProductImage } from "./ui";

export function ProductCard({ product }: { product: ProductSummary }) {
  return (
    <Link
      href={`/phones/${product.slug}`}
      className="group flex flex-col overflow-hidden rounded-3xl border border-line bg-white transition hover:border-ink/20 hover:shadow-[0_24px_60px_-30px_rgba(20,22,27,0.35)]"
    >
      <div className="stage relative flex aspect-[4/5] items-center justify-center overflow-hidden">
        <ProductImage
          src={product.image}
          alt={product.name}
          className="h-[92%] w-[92%] object-contain transition duration-500 ease-out group-hover:scale-[1.04]"
        />
        {!product.inStock && (
          <span className="absolute left-4 top-4 rounded-full bg-white/90 px-2.5 py-1 text-xs font-semibold text-ink-soft ring-1 ring-line">
            Out of stock
          </span>
        )}
      </div>
      <div className="flex flex-1 flex-col gap-1 p-5 sm:p-6">
        <p className="text-xs font-medium text-ink-faint">{product.series}</p>
        <h3 className="text-lg font-semibold tracking-tight">{product.name}</h3>
        <p className="line-clamp-2 text-sm text-ink-soft">{product.tagline}</p>
        <div className="mt-auto flex items-end justify-between gap-3 pt-4">
          <div>
            <p className="text-xs text-ink-faint">From</p>
            <p className="font-semibold tabular-nums">{formatPaise(product.fromPrice)}</p>
          </div>
          <div className="flex flex-col items-end gap-2">
            <ColourDots colours={product.colours} />
            {product.inStock ? (
              <span className="text-xs font-medium text-success">In stock</span>
            ) : (
              <span className="text-xs font-medium text-ink-faint">Unavailable</span>
            )}
          </div>
        </div>
      </div>
    </Link>
  );
}

export function ProductCardSkeleton() {
  return (
    <div className="overflow-hidden rounded-3xl border border-line">
      <div className="skeleton aspect-[4/5] rounded-none" />
      <div className="space-y-2 p-6">
        <div className="skeleton h-3 w-16" />
        <div className="skeleton h-5 w-40" />
        <div className="skeleton h-4 w-full" />
        <div className="skeleton mt-4 h-5 w-24" />
      </div>
    </div>
  );
}

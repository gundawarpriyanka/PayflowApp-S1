"use client";

import Link from "next/link";
import { ShieldCheck, Truck, Timer } from "lucide-react";
import { api, errorMessage } from "@/lib/api";
import { formatPaise } from "@/lib/money";
import { useAsync } from "@/lib/use-async";
import type { ProductSummary } from "@/lib/types";
import { ProductCard, ProductCardSkeleton } from "@/components/product-card";
import { ColourDots, ErrorNotice, ProductImage } from "@/components/ui";

function pickHero(products: ProductSummary[]): ProductSummary | undefined {
  return (
    products.find((p) => /ultra/i.test(p.name) && p.inStock) ??
    products.find((p) => p.series === "Galaxy S") ??
    products[0]
  );
}

function Hero({ product, loading }: { product?: ProductSummary; loading: boolean }) {
  return (
    <section className="stage overflow-hidden">
      <div className="container-page grid items-center gap-6 py-12 sm:py-16 lg:grid-cols-[1.05fr_1fr] lg:gap-12 lg:py-20">
        <div className="hero-rise order-2 lg:order-1">
          {loading ? (
            <div className="space-y-4">
              <div className="skeleton h-4 w-32" />
              <div className="skeleton h-16 w-full max-w-md" />
              <div className="skeleton h-5 w-72" />
            </div>
          ) : product ? (
            <>
              <p className="text-sm font-medium text-accent">New in {product.series}</p>
              <h1 className="mt-3 text-[clamp(2.75rem,7vw,5.5rem)] font-semibold leading-[0.95] tracking-[-0.045em]">
                {product.name}
              </h1>
              <p className="mt-5 max-w-md text-lg leading-relaxed text-ink-soft">{product.tagline}</p>
              <div className="mt-6 flex items-center gap-4">
                <p className="text-lg">
                  <span className="text-ink-soft">From </span>
                  <span className="font-semibold tabular-nums">{formatPaise(product.fromPrice)}</span>
                </p>
                <ColourDots colours={product.colours} />
              </div>
              <div className="mt-8 flex flex-wrap gap-3">
                <Link href={`/phones/${product.slug}`} className="btn btn-primary">
                  Buy now
                </Link>
                <Link href="/phones" className="btn btn-outline">
                  Explore all phones
                </Link>
              </div>
            </>
          ) : (
            <>
              <h1 className="text-[clamp(2.75rem,7vw,5.5rem)] font-semibold leading-[0.95] tracking-[-0.045em]">
                The Galaxy line-up, in one place.
              </h1>
              <p className="mt-5 max-w-md text-lg leading-relaxed text-ink-soft">
                Flagship Galaxy S phones and Galaxy Z foldables, with free delivery on every order.
              </p>
              <div className="mt-8">
                <Link href="/phones" className="btn btn-primary">
                  Browse phones
                </Link>
              </div>
            </>
          )}
        </div>
        <div className="order-1 flex justify-center lg:order-2">
          {loading ? (
            <div className="skeleton aspect-square w-full max-w-md rounded-[2.5rem]" />
          ) : (
            <ProductImage
              src={product?.image ?? "/products/galaxy-s26-ultra-titanium-silverblue.svg"}
              alt={product?.name ?? "Galaxy phone illustration"}
              priority
              className="hero-rise aspect-square w-full max-w-[34rem] object-contain drop-shadow-[0_40px_50px_rgba(20,40,160,0.18)]"
            />
          )}
        </div>
      </div>
    </section>
  );
}

function Section({
  title,
  subtitle,
  href,
  products,
  loading,
}: {
  title: string;
  subtitle: string;
  href: string;
  products: ProductSummary[];
  loading: boolean;
}) {
  if (!loading && products.length === 0) return null;
  return (
    <section className="container-page pt-20">
      <div className="mb-8 flex items-end justify-between gap-4">
        <div>
          <h2 className="text-3xl font-semibold tracking-tight sm:text-4xl">{title}</h2>
          <p className="mt-2 max-w-xl text-ink-soft">{subtitle}</p>
        </div>
        <Link href={href} className="shrink-0 text-sm font-semibold text-accent hover:underline">
          See all
        </Link>
      </div>
      <div className="grid grid-cols-1 gap-5 sm:grid-cols-2 lg:grid-cols-4">
        {loading
          ? Array.from({ length: 4 }, (_, i) => <ProductCardSkeleton key={i} />)
          : products.slice(0, 4).map((p) => <ProductCard key={p.slug} product={p} />)}
      </div>
    </section>
  );
}

const PROMISES = [
  { icon: Truck, title: "Free delivery", text: "On every order, anywhere in India. No hidden charges." },
  { icon: ShieldCheck, title: "Secure checkout", text: "Pay on PayFlow's hosted page. We never see your card." },
  { icon: Timer, title: "Held for you", text: "Stock is reserved for 20 minutes while you pay." },
];

export function HomeView() {
  const { data, error, loading, reload } = useAsync(() => api.products(), []);
  const products = data ?? [];
  const hero = pickHero(products);
  const sSeries = products.filter((p) => p.series === "Galaxy S");
  const zSeries = products.filter((p) => p.series === "Galaxy Z");

  return (
    <>
      <Hero product={hero} loading={loading} />

      <div className="border-b border-line">
        <div className="container-page grid gap-6 py-8 sm:grid-cols-3">
          {PROMISES.map(({ icon: Icon, title, text }) => (
            <div key={title} className="flex items-start gap-3">
              <Icon className="mt-0.5 size-5 shrink-0 text-accent" aria-hidden />
              <div>
                <p className="text-sm font-semibold">{title}</p>
                <p className="text-sm text-ink-soft">{text}</p>
              </div>
            </div>
          ))}
        </div>
      </div>

      {error ? (
        <div className="container-page pt-16">
          <ErrorNotice title="Phones are unavailable right now" message={errorMessage(error)} onRetry={reload} />
        </div>
      ) : (
        <>
          <Section
            title="Galaxy S"
            subtitle="Pro-grade cameras, all-day batteries and the brightest screens in the range."
            href="/phones?series=Galaxy%20S"
            products={sSeries}
            loading={loading}
          />
          <Section
            title="Galaxy Z"
            subtitle="Phones that fold: a tablet in your pocket, or a compact flip with a cover screen."
            href="/phones?series=Galaxy%20Z"
            products={zSeries}
            loading={loading}
          />
          {!loading && products.length === 0 && (
            <div className="container-page pt-16 text-center text-ink-soft">No phones are listed yet.</div>
          )}
        </>
      )}
    </>
  );
}

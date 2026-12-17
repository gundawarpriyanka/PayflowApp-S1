"use client";

import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import { Search, X } from "lucide-react";
import { api, errorMessage } from "@/lib/api";
import { useAsync } from "@/lib/use-async";
import { ProductCard, ProductCardSkeleton } from "@/components/product-card";
import { ErrorNotice } from "@/components/ui";

const FILTERS = [
  { label: "All phones", value: "" },
  { label: "Galaxy S", value: "Galaxy S" },
  { label: "Galaxy Z", value: "Galaxy Z" },
];

export function PhonesView() {
  const params = useSearchParams();
  const router = useRouter();
  const pathname = usePathname();
  const q = params.get("q") ?? "";
  const series = params.get("series") ?? "";
  const [term, setTerm] = useState(q);
  const [lastQ, setLastQ] = useState(q);

  // Keep the box in sync when the URL changes from elsewhere (e.g. header search).
  if (q !== lastQ) {
    setLastQ(q);
    setTerm(q);
  }

  function update(next: { q?: string; series?: string }) {
    const sp = new URLSearchParams(params.toString());
    for (const [k, v] of Object.entries(next)) {
      if (v) sp.set(k, v);
      else sp.delete(k);
    }
    const s = sp.toString();
    router.replace(s ? `${pathname}?${s}` : pathname, { scroll: false });
  }

  // Debounce typing into the URL.
  useEffect(() => {
    if (term.trim() === q) return;
    const id = window.setTimeout(() => update({ q: term.trim() }), 300);
    return () => window.clearTimeout(id);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [term]);

  const { data, error, loading, reload } = useAsync(
    () => api.products({ q: q || undefined, series: series || undefined }),
    [q, series],
  );
  const products = data ?? [];
  const heading = series || "All phones";

  return (
    <div className="container-page pt-10 sm:pt-14">
      <div className="flex flex-col gap-6 lg:flex-row lg:items-end lg:justify-between">
        <div>
          <h1 className="text-4xl font-semibold tracking-tight sm:text-5xl">{heading}</h1>
          <p className="mt-2 text-ink-soft">
            {series === "Galaxy Z"
              ? "Foldables that open up to a bigger screen."
              : series === "Galaxy S"
                ? "The flagship line: cameras, performance and AI features."
                : "Every Galaxy we sell, with free delivery."}
          </p>
        </div>
        <div className="relative w-full lg:max-w-sm">
          <Search className="pointer-events-none absolute left-4 top-1/2 size-4 -translate-y-1/2 text-ink-faint" aria-hidden />
          <input
            type="search"
            value={term}
            onChange={(e) => setTerm(e.target.value)}
            placeholder="Search by name, e.g. Ultra or Flip"
            aria-label="Search phones"
            className="field rounded-full! pl-11"
          />
          {term && (
            <button
              type="button"
              onClick={() => setTerm("")}
              className="absolute right-3 top-1/2 -translate-y-1/2 rounded-full p-1 text-ink-faint hover:text-ink"
              aria-label="Clear search"
            >
              <X className="size-4" />
            </button>
          )}
        </div>
      </div>

      <div className="mt-8 flex flex-wrap gap-2" role="group" aria-label="Filter by series">
        {FILTERS.map((f) => {
          const active = series === f.value;
          return (
            <button
              key={f.label}
              type="button"
              aria-pressed={active}
              onClick={() => update({ series: f.value })}
              className={`rounded-full px-4 py-2 text-sm font-medium transition ${
                active ? "bg-ink text-white" : "bg-mist text-ink-soft hover:bg-mist-strong hover:text-ink"
              }`}
            >
              {f.label}
            </button>
          );
        })}
        {!loading && !error && (
          <span className="ml-auto self-center text-sm text-ink-faint">
            {products.length} {products.length === 1 ? "phone" : "phones"}
          </span>
        )}
      </div>

      <div className="mt-8">
        {error ? (
          <ErrorNotice title="Phones are unavailable right now" message={errorMessage(error)} onRetry={reload} />
        ) : loading ? (
          <div className="grid grid-cols-1 gap-5 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
            {Array.from({ length: 8 }, (_, i) => (
              <ProductCardSkeleton key={i} />
            ))}
          </div>
        ) : products.length === 0 ? (
          <div className="rounded-3xl bg-mist/60 px-6 py-16 text-center">
            <p className="text-lg font-semibold">No phones match {q ? `"${q}"` : "this filter"}</p>
            <p className="mt-1 text-ink-soft">Try a shorter search, or show every series.</p>
            <button
              type="button"
              className="btn btn-outline mt-6"
              onClick={() => {
                setTerm("");
                update({ q: "", series: "" });
              }}
            >
              Show all phones
            </button>
          </div>
        ) : (
          <div className="grid grid-cols-1 gap-5 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
            {products.map((p) => (
              <ProductCard key={p.slug} product={p} />
            ))}
          </div>
        )}
      </div>
    </div>
  );
}

"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import { useMemo, useState } from "react";
import { Check, ChevronLeft, ShieldCheck, Truck } from "lucide-react";
import { api, ApiError, errorMessage } from "@/lib/api";
import { formatPaise } from "@/lib/money";
import { MAX_QTY_PER_SKU } from "@/lib/local-cart";
import { useAsync } from "@/lib/use-async";
import type { ProductDetail, Variant } from "@/lib/types";
import { useCart } from "@/components/providers/cart-provider";
import { useToast } from "@/components/providers/toast-provider";
import { QuantityStepper } from "@/components/cart-line";
import { ErrorNotice, ProductImage, Spinner, StockLabel } from "@/components/ui";

function storageRank(s: string): number {
  const m = /([\d.]+)\s*(TB|GB)/i.exec(s);
  if (!m) return Number.MAX_SAFE_INTEGER;
  return parseFloat(m[1]) * (m[2].toUpperCase() === "TB" ? 1024 : 1);
}

function normaliseVariants(p: ProductDetail): Variant[] {
  return (p.variants ?? [])
    .filter((v) => v.active !== false)
    .map((v) => ({
      ...v,
      colourHex: v.colourHex ?? (v as unknown as { hex?: string }).hex ?? "#888",
      stock: typeof v.stock === "number" ? v.stock : 0,
    }));
}

export function ProductView() {
  const { slug } = useParams<{ slug: string }>();
  const { data, error, loading, reload } = useAsync(() => api.product(slug), [slug]);

  if (loading) return <ProductSkeleton />;
  if (error || !data) {
    const notFound = error instanceof ApiError && error.status === 404;
    return (
      <div className="container-page pt-14">
        {notFound ? (
          <div className="py-16 text-center">
            <h1 className="text-3xl font-semibold tracking-tight">We couldn&apos;t find that phone</h1>
            <p className="mt-2 text-ink-soft">It may have been renamed or removed from the store.</p>
            <Link href="/phones" className="btn btn-primary mt-8">
              Browse all phones
            </Link>
          </div>
        ) : (
          <ErrorNotice title="This phone couldn't be loaded" message={errorMessage(error)} onRetry={reload} />
        )}
      </div>
    );
  }
  return <ProductDetailView key={data.slug} product={data} />;
}

function ProductDetailView({ product }: { product: ProductDetail }) {
  const variants = useMemo(() => normaliseVariants(product), [product]);
  const colours = useMemo(() => {
    const seen = new Map<string, { name: string; hex: string; image: string; inStock: boolean }>();
    for (const v of variants) {
      const c = seen.get(v.colour);
      if (!c) seen.set(v.colour, { name: v.colour, hex: v.colourHex, image: v.image, inStock: v.stock > 0 });
      else if (v.stock > 0) c.inStock = true;
    }
    return [...seen.values()];
  }, [variants]);
  const storages = useMemo(
    () => [...new Set(variants.map((v) => v.storage))].sort((a, b) => storageRank(a) - storageRank(b)),
    [variants],
  );

  // Default to the first in-stock variant.
  const initial = variants.find((v) => v.stock > 0) ?? variants[0];
  const [colour, setColour] = useState(initial?.colour ?? "");
  const [storage, setStorage] = useState(initial?.storage ?? "");
  const [quantity, setQuantity] = useState(1);
  const [adding, setAdding] = useState(false);
  const { add, cart } = useCart();
  const { toast } = useToast();

  const variant = variants.find((v) => v.colour === colour && v.storage === storage);
  const colourImage = variant?.image ?? colours.find((c) => c.name === colour)?.image ?? product.image;
  const inCart = cart.items.find((i) => i.sku === variant?.sku)?.quantity ?? 0;
  const maxQty = variant ? Math.max(0, Math.min(MAX_QTY_PER_SKU - inCart, variant.stock - inCart)) : 0;
  const qty = Math.min(quantity, Math.max(1, maxQty));

  function chooseColour(name: string) {
    setColour(name);
    // Keep storage if that combination exists; otherwise pick the first storage for the colour.
    if (!variants.some((v) => v.colour === name && v.storage === storage)) {
      const first = variants.find((v) => v.colour === name && v.stock > 0) ?? variants.find((v) => v.colour === name);
      if (first) setStorage(first.storage);
    }
    setQuantity(1);
  }

  async function addToCart() {
    if (!variant) return;
    setAdding(true);
    try {
      await add({
        sku: variant.sku,
        productName: product.name,
        slug: product.slug,
        colour: variant.colour,
        storage: variant.storage,
        image: variant.image,
        unitPrice: variant.price,
        quantity: qty,
        stock: variant.stock,
      });
      toast({
        title: "Added to cart",
        description: `${product.name}, ${variant.colour}, ${variant.storage}${qty > 1 ? ` × ${qty}` : ""}`,
        action: { label: "View cart", href: "/cart" },
      });
      setQuantity(1);
    } catch (err) {
      toast({ tone: "error", title: "Couldn't add to cart", description: errorMessage(err) });
    } finally {
      setAdding(false);
    }
  }

  return (
    <div className="container-page pt-6 sm:pt-8">
      <Link href="/phones" className="inline-flex items-center gap-1 text-sm text-ink-soft hover:text-ink">
        <ChevronLeft className="size-4" aria-hidden /> All phones
      </Link>

      <div className="mt-6 grid gap-10 lg:grid-cols-[1.15fr_1fr] lg:gap-16">
        <div className="min-w-0 lg:sticky lg:top-24 lg:self-start">
          <div className="stage flex aspect-square items-center justify-center overflow-hidden rounded-[2rem]">
            <ProductImage
              key={colourImage}
              src={colourImage}
              alt={`${product.name} in ${colour}`}
              priority
              className="fade-in h-[86%] w-[86%] object-contain drop-shadow-[0_30px_40px_rgba(20,22,27,0.16)]"
            />
          </div>
          {colours.length > 1 && (
            <div className="mt-3 flex gap-3 overflow-x-auto p-1">
              {colours.map((c) => (
                <button
                  key={c.name}
                  type="button"
                  onClick={() => chooseColour(c.name)}
                  aria-label={`Show ${c.name}`}
                  className={`stage flex size-20 shrink-0 items-center justify-center rounded-2xl ring-2 transition ${
                    c.name === colour ? "ring-accent" : "ring-transparent hover:ring-line"
                  }`}
                >
                  <ProductImage src={c.image} alt="" className="h-[80%] w-[80%] object-contain" />
                </button>
              ))}
            </div>
          )}
        </div>

        <div>
          <p className="text-sm font-medium text-accent">{product.series}</p>
          <h1 className="mt-2 text-4xl font-semibold tracking-[-0.035em] sm:text-5xl">{product.name}</h1>
          <p className="mt-3 text-lg text-ink-soft">{product.tagline}</p>

          <p className="mt-6 text-3xl font-semibold tabular-nums">{variant ? formatPaise(variant.price) : "—"}</p>
          <p className="mt-1 text-sm text-ink-soft">Inclusive of all charges. Free delivery.</p>

          {/* Colour */}
          <fieldset className="mt-8">
            <legend className="text-sm font-semibold">
              Colour <span className="font-normal text-ink-soft">{colour}</span>
            </legend>
            <div className="mt-3 flex flex-wrap gap-3">
              {colours.map((c) => {
                const selected = c.name === colour;
                return (
                  <button
                    key={c.name}
                    type="button"
                    onClick={() => chooseColour(c.name)}
                    aria-pressed={selected}
                    aria-label={`${c.name}${c.inStock ? "" : " (out of stock)"}`}
                    title={c.name}
                    className={`relative flex size-11 items-center justify-center rounded-full ring-offset-2 transition ${
                      selected ? "ring-2 ring-accent" : "ring-1 ring-line hover:ring-ink/40"
                    }`}
                  >
                    <span className="size-9 rounded-full ring-1 ring-black/10" style={{ backgroundColor: c.hex }} />
                    {!c.inStock && (
                      <span className="absolute h-px w-10 rotate-45 bg-ink-soft/70" aria-hidden />
                    )}
                  </button>
                );
              })}
            </div>
          </fieldset>

          {/* Storage */}
          <fieldset className="mt-8">
            <legend className="text-sm font-semibold">Storage</legend>
            <div className="mt-3 grid grid-cols-1 gap-3 sm:grid-cols-2">
              {storages.map((s) => {
                const v = variants.find((x) => x.colour === colour && x.storage === s);
                const selected = s === storage;
                return (
                  <button
                    key={s}
                    type="button"
                    disabled={!v}
                    onClick={() => {
                      setStorage(s);
                      setQuantity(1);
                    }}
                    aria-pressed={selected}
                    className={`flex items-center justify-between rounded-2xl border px-4 py-3.5 text-left transition disabled:cursor-not-allowed disabled:opacity-40 ${
                      selected ? "border-accent bg-accent-soft/60 ring-1 ring-accent" : "border-line hover:border-ink/40"
                    }`}
                  >
                    <span>
                      <span className="block font-semibold">{s}</span>
                      {v && v.stock <= 0 && <span className="text-xs text-danger">Out of stock</span>}
                      {!v && <span className="text-xs text-ink-faint">Not in {colour}</span>}
                    </span>
                    {v && <span className="text-sm tabular-nums text-ink-soft">{formatPaise(v.price)}</span>}
                  </button>
                );
              })}
            </div>
          </fieldset>

          {/* Purchase */}
          <div className="mt-8 rounded-3xl bg-mist/70 p-5 sm:p-6">
            <div className="flex items-center justify-between">
              {variant ? <StockLabel stock={variant.stock} /> : <span className="text-sm text-ink-soft">Choose an option</span>}
              {inCart > 0 && <span className="text-sm text-ink-soft">{inCart} already in your cart</span>}
            </div>
            <div className="mt-4 flex flex-col gap-3 sm:flex-row">
              <QuantityStepper value={qty} max={Math.max(1, maxQty)} onChange={setQuantity} disabled={!variant || maxQty <= 0} />
              <button
                type="button"
                className="btn btn-primary flex-1"
                disabled={!variant || maxQty <= 0 || adding}
                onClick={addToCart}
              >
                {adding ? <Spinner className="size-4" /> : null}
                {!variant || variant.stock <= 0
                  ? "Out of stock"
                  : maxQty <= 0
                    ? "Limit reached in cart"
                    : "Add to cart"}
              </button>
            </div>
            <ul className="mt-5 space-y-2 text-sm text-ink-soft">
              <li className="flex items-center gap-2">
                <Truck className="size-4 text-ink" aria-hidden /> Free delivery across India
              </li>
              <li className="flex items-center gap-2">
                <ShieldCheck className="size-4 text-ink" aria-hidden /> Secure payment with PayFlow
              </li>
            </ul>
          </div>

          {(product.description || product.highlights?.length) && (
            <div className="mt-10 border-t border-line pt-8">
              {product.description && <p className="leading-relaxed text-ink-soft">{product.description}</p>}
              {product.highlights && product.highlights.length > 0 && (
                <ul className="mt-6 space-y-3">
                  {product.highlights.map((h) => (
                    <li key={h} className="flex items-start gap-3">
                      <Check className="mt-0.5 size-4 shrink-0 text-accent" aria-hidden />
                      <span>{h}</span>
                    </li>
                  ))}
                </ul>
              )}
            </div>
          )}
        </div>
      </div>
    </div>
  );
}

export function ProductSkeleton() {
  return (
    <div className="container-page pt-14">
      <div className="grid gap-10 lg:grid-cols-[1.15fr_1fr] lg:gap-16">
        <div className="skeleton aspect-square rounded-[2rem]" />
        <div className="space-y-4">
          <div className="skeleton h-4 w-20" />
          <div className="skeleton h-12 w-72" />
          <div className="skeleton h-5 w-full max-w-sm" />
          <div className="skeleton mt-8 h-9 w-40" />
          <div className="skeleton mt-8 h-11 w-56" />
          <div className="skeleton h-16 w-full" />
        </div>
      </div>
    </div>
  );
}

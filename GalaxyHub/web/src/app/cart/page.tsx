"use client";

import Link from "next/link";
import { ShieldCheck, ShoppingBag, Truck } from "lucide-react";
import { formatPaise } from "@/lib/money";
import { useCart } from "@/components/providers/cart-provider";
import { CartLine } from "@/components/cart-line";
import { PageTitle } from "@/components/ui";

export default function CartPage() {
  const { cart, ready } = useCart();

  if (!ready) {
    return (
      <div className="container-page pt-14">
        <div className="skeleton h-10 w-48" />
        <div className="mt-10 space-y-4">
          <div className="skeleton h-32 w-full" />
          <div className="skeleton h-32 w-full" />
        </div>
      </div>
    );
  }

  if (cart.items.length === 0) {
    return (
      <div className="container-page flex flex-col items-center pt-24 text-center">
        <div className="flex size-20 items-center justify-center rounded-full bg-mist">
          <ShoppingBag className="size-8 text-ink-soft" aria-hidden />
        </div>
        <h1 className="mt-6 text-3xl font-semibold tracking-tight">Your cart is empty</h1>
        <p className="mt-2 max-w-sm text-ink-soft">Find the Galaxy that suits you. Every order ships free.</p>
        <Link href="/phones" className="btn btn-primary mt-8">
          Browse phones
        </Link>
      </div>
    );
  }

  return (
    <div className="container-page pt-10 sm:pt-14">
      <PageTitle title="Your cart" subtitle={`${cart.itemCount} ${cart.itemCount === 1 ? "item" : "items"}`} />
      <div className="grid gap-10 lg:grid-cols-[1fr_380px]">
        <ul className="divide-y divide-line border-y border-line">
          {cart.items.map((item) => (
            <CartLine key={item.sku} item={item} />
          ))}
        </ul>
        <aside className="lg:sticky lg:top-24 lg:self-start">
          <div className="card p-6">
            <h2 className="text-lg font-semibold">Summary</h2>
            <dl className="mt-5 space-y-3 text-sm">
              <div className="flex justify-between">
                <dt className="text-ink-soft">Subtotal</dt>
                <dd className="tabular-nums">{formatPaise(cart.total)}</dd>
              </div>
              <div className="flex justify-between">
                <dt className="text-ink-soft">Delivery</dt>
                <dd className="font-medium text-success">Free</dd>
              </div>
            </dl>
            <div className="mt-5 flex items-baseline justify-between border-t border-line pt-5">
              <span className="font-semibold">Total</span>
              <span className="text-2xl font-semibold tabular-nums">{formatPaise(cart.total)}</span>
            </div>
            <p className="mt-1 text-xs text-ink-faint">No taxes or fees are added at checkout.</p>
            <Link href="/checkout" className="btn btn-primary mt-6 w-full">
              Checkout
            </Link>
            <Link href="/phones" className="mt-3 block text-center text-sm font-medium text-ink-soft hover:text-ink">
              Continue shopping
            </Link>
          </div>
          <ul className="mt-5 space-y-2 px-2 text-sm text-ink-soft">
            <li className="flex items-center gap-2">
              <Truck className="size-4" aria-hidden /> Free delivery
            </li>
            <li className="flex items-center gap-2">
              <ShieldCheck className="size-4" aria-hidden /> Pay securely on PayFlow
            </li>
          </ul>
        </aside>
      </div>
    </div>
  );
}

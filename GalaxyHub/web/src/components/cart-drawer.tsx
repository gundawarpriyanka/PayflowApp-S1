"use client";

import Link from "next/link";
import { useEffect } from "react";
import { ShoppingBag, Truck, X } from "lucide-react";
import { formatPaise } from "@/lib/money";
import { useCart } from "./providers/cart-provider";
import { CartLine } from "./cart-line";

export function CartDrawer() {
  const { cart, drawerOpen, setDrawerOpen } = useCart();
  const close = () => setDrawerOpen(false);

  useEffect(() => {
    if (!drawerOpen) return;
    const onKey = (e: KeyboardEvent) => e.key === "Escape" && setDrawerOpen(false);
    document.addEventListener("keydown", onKey);
    const prev = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    return () => {
      document.removeEventListener("keydown", onKey);
      document.body.style.overflow = prev;
    };
  }, [drawerOpen, setDrawerOpen]);

  if (!drawerOpen) return null;

  return (
    <div className="fixed inset-0 z-50" role="dialog" aria-modal="true" aria-label="Your cart">
      <div className="fade-in absolute inset-0 bg-ink/30 backdrop-blur-[2px]" onClick={close} />
      <div className="drawer-in absolute inset-y-0 right-0 flex w-full max-w-md flex-col bg-white shadow-2xl">
        <div className="flex items-center justify-between border-b border-line px-6 py-5">
          <h2 className="text-lg font-semibold">
            Your cart{cart.itemCount > 0 && <span className="ml-2 text-ink-faint">{cart.itemCount}</span>}
          </h2>
          <button type="button" onClick={close} className="rounded-full p-2 hover:bg-mist" aria-label="Close cart" autoFocus>
            <X className="size-5" />
          </button>
        </div>

        {cart.items.length === 0 ? (
          <div className="flex flex-1 flex-col items-center justify-center px-8 text-center">
            <div className="flex size-16 items-center justify-center rounded-full bg-mist">
              <ShoppingBag className="size-7 text-ink-soft" aria-hidden />
            </div>
            <p className="mt-5 font-semibold">Your cart is empty</p>
            <p className="mt-1 text-sm text-ink-soft">Pick a Galaxy and it will show up here.</p>
            <Link href="/phones" onClick={close} className="btn btn-primary mt-6">
              Browse phones
            </Link>
          </div>
        ) : (
          <>
            <ul className="flex-1 divide-y divide-line overflow-y-auto px-6">
              {cart.items.map((item) => (
                <CartLine key={item.sku} item={item} compact onNavigate={close} />
              ))}
            </ul>
            <div className="border-t border-line px-6 py-5">
              <p className="flex items-center gap-2 text-sm text-success">
                <Truck className="size-4" aria-hidden /> Free delivery
              </p>
              <div className="mt-3 flex items-baseline justify-between">
                <span className="text-ink-soft">Total</span>
                <span className="text-xl font-semibold tabular-nums">{formatPaise(cart.total)}</span>
              </div>
              <div className="mt-5 grid grid-cols-2 gap-3">
                <Link href="/cart" onClick={close} className="btn btn-outline">
                  View cart
                </Link>
                <Link href="/checkout" onClick={close} className="btn btn-primary">
                  Checkout
                </Link>
              </div>
            </div>
          </>
        )}
      </div>
    </div>
  );
}

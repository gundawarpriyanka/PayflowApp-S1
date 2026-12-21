"use client";

import { createContext, useCallback, useContext, useEffect, useMemo, useState } from "react";
import { api, normaliseCart } from "@/lib/api";
import {
  addLine,
  loadLocalCart,
  removeLine,
  saveLocalCart,
  setLineQuantity,
  toCart,
  toMergePayload,
  type LocalCartLine,
} from "@/lib/local-cart";
import type { Cart } from "@/lib/types";
import { useAuth } from "./auth-provider";

interface CartContextValue {
  cart: Cart;
  ready: boolean;
  /** Where the cart lives right now. */
  mode: "local" | "server";
  add: (line: LocalCartLine) => Promise<void>;
  setQuantity: (sku: string, quantity: number) => Promise<void>;
  remove: (sku: string) => Promise<void>;
  refresh: () => Promise<void>;
  /** Called after checkout: the API clears the server cart. */
  reset: () => void;
  drawerOpen: boolean;
  setDrawerOpen: (open: boolean) => void;
}

const EMPTY: Cart = { items: [], itemCount: 0, total: 0, currency: "INR" };
const CartContext = createContext<CartContextValue | null>(null);

export function CartProvider({ children }: { children: React.ReactNode }) {
  const { status } = useAuth();
  const [localLines, setLocalLines] = useState<LocalCartLine[]>([]);
  const [serverCart, setServerCart] = useState<Cart | null>(null);
  const [ready, setReady] = useState(false);
  const [drawerOpen, setDrawerOpen] = useState(false);
  const mode = status === "authenticated" ? "server" : "local";

  // Sync with the session: guests use localStorage; on login the guest cart is merged into the account.
  useEffect(() => {
    if (status === "loading") return;
    let cancelled = false;
    (async () => {
      if (status === "guest") {
        setServerCart(null);
        setLocalLines(loadLocalCart());
        setReady(true);
        return;
      }
      const guest = loadLocalCart();
      try {
        const cart =
          guest.length > 0 ? await api.mergeCart(toMergePayload(guest).items) : await api.cart();
        if (guest.length > 0) saveLocalCart([]);
        if (!cancelled) {
          setLocalLines([]);
          setServerCart(normaliseCart(cart ?? (await api.cart())));
        }
      } catch {
        // Keep the guest cart visible if the merge fails; it will retry on the next session check.
        if (!cancelled) setServerCart(toCart(guest));
      } finally {
        if (!cancelled) setReady(true);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [status]);

  const refresh = useCallback(async () => {
    if (mode === "server") {
      setServerCart(normaliseCart(await api.cart()));
    } else {
      setLocalLines(loadLocalCart());
    }
  }, [mode]);

  const applyServer = useCallback(async (p: Promise<Cart>) => {
    const res = await p;
    setServerCart(normaliseCart(res ?? (await api.cart())));
  }, []);

  const updateLocal = useCallback((fn: (lines: LocalCartLine[]) => LocalCartLine[]) => {
    const next = fn(loadLocalCart());
    saveLocalCart(next);
    setLocalLines(next);
  }, []);

  const add = useCallback(
    async (line: LocalCartLine) => {
      if (mode === "server") await applyServer(api.addToCart(line.sku, line.quantity));
      else updateLocal((lines) => addLine(lines, line));
    },
    [mode, applyServer, updateLocal],
  );

  const setQuantity = useCallback(
    async (sku: string, quantity: number) => {
      if (mode === "server") {
        await applyServer(quantity <= 0 ? api.removeCartItem(sku) : api.updateCartItem(sku, quantity));
      } else updateLocal((lines) => setLineQuantity(lines, sku, quantity));
    },
    [mode, applyServer, updateLocal],
  );

  const remove = useCallback(
    async (sku: string) => {
      if (mode === "server") await applyServer(api.removeCartItem(sku));
      else updateLocal((lines) => removeLine(lines, sku));
    },
    [mode, applyServer, updateLocal],
  );

  const reset = useCallback(() => {
    setServerCart(EMPTY);
  }, []);

  const cart = useMemo(
    () => (mode === "server" ? (serverCart ?? EMPTY) : toCart(localLines)),
    [mode, serverCart, localLines],
  );

  const value = useMemo(
    () => ({ cart, ready, mode, add, setQuantity, remove, refresh, reset, drawerOpen, setDrawerOpen }),
    [cart, ready, mode, add, setQuantity, remove, refresh, reset, drawerOpen],
  ) satisfies CartContextValue;

  return <CartContext.Provider value={value}>{children}</CartContext.Provider>;
}

export function useCart(): CartContextValue {
  const ctx = useContext(CartContext);
  if (!ctx) throw new Error("useCart must be used inside <CartProvider>");
  return ctx;
}

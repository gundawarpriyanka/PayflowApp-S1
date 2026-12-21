"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { Lock, ShieldCheck, Truck } from "lucide-react";
import { api, ApiError, errorMessage, isPaymentsNotConfigured } from "@/lib/api";
import { formatPaise } from "@/lib/money";
import { normaliseMobile } from "@/lib/validation";
import { useAuth } from "@/components/providers/auth-provider";
import { useCart } from "@/components/providers/cart-provider";
import { AddressFields, EMPTY_ADDRESS, validateAddress, type AddressValue } from "@/components/address-fields";
import { FormError, ProductImage, Spinner } from "@/components/ui";

export function CheckoutView() {
  const { user } = useAuth();
  const { cart, ready, refresh, reset } = useCart();
  const [address, setAddress] = useState<AddressValue>(EMPTY_ADDRESS);
  const [prefilled, setPrefilled] = useState(false);
  const [saveToProfile, setSaveToProfile] = useState(true);
  const [touched, setTouched] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<{ title?: string; message: string } | null>(null);

  // Prefill from the saved profile (falls back to /auth/me data).
  useEffect(() => {
    let active = true;
    api
      .profile()
      .catch(() => user)
      .then((p) => {
        if (!active || !p) return;
        setAddress((a) => ({
          name: a.name || p.name || "",
          mobile: a.mobile || p.mobile || "",
          addressLine1: a.addressLine1 || p.addressLine1 || "",
          addressLine2: a.addressLine2 || p.addressLine2 || "",
          city: a.city || p.city || "",
          state: a.state || p.state || "",
          pincode: a.pincode || p.pincode || "",
        }));
      })
      .finally(() => active && setPrefilled(true));
    return () => {
      active = false;
    };
  }, [user]);

  const errors = touched ? validateAddress(address) : {};

  async function pay(e: React.FormEvent) {
    e.preventDefault();
    setTouched(true);
    setError(null);
    if (Object.keys(validateAddress(address)).length > 0) return;
    setBusy(true);
    const body = {
      shippingName: address.name.trim(),
      mobile: normaliseMobile(address.mobile),
      addressLine1: address.addressLine1.trim(),
      addressLine2: address.addressLine2.trim(),
      city: address.city.trim(),
      state: address.state.trim(),
      pincode: address.pincode.trim(),
    };
    try {
      if (saveToProfile) {
        await api
          .updateProfile({ ...body, name: user?.name ?? body.shippingName })
          .catch(() => undefined); // saving the address is a convenience; never block payment on it
      }
      const res = await api.checkout(body);
      if (!res?.checkoutUrl) throw new ApiError(502, "no_checkout_url", "PayFlow did not return a payment page.");
      reset();
      window.location.href = res.checkoutUrl;
    } catch (err) {
      setBusy(false);
      if (isPaymentsNotConfigured(err)) {
        setError({
          title: "Online payments aren't set up yet",
          message:
            "This store hasn't been connected to PayFlow. Ask your instructor to run the PayFlow demo seed, then try again. Your cart has been kept.",
        });
      } else if (err instanceof ApiError && err.status === 409) {
        setError({ title: "Some items changed", message: errorMessage(err) });
        void refresh().catch(() => undefined);
      } else {
        setError({ message: errorMessage(err, "We couldn't start the payment. Please try again.") });
      }
    }
  }

  if (!ready) {
    return (
      <div className="container-page flex justify-center pt-32">
        <Spinner className="size-6 text-ink-soft" />
      </div>
    );
  }

  if (cart.items.length === 0) {
    return (
      <div className="container-page pt-24 text-center">
        <h1 className="text-3xl font-semibold tracking-tight">Nothing to check out</h1>
        <p className="mt-2 text-ink-soft">Your cart is empty. Add a phone to continue.</p>
        <Link href="/phones" className="btn btn-primary mt-8">
          Browse phones
        </Link>
      </div>
    );
  }

  return (
    <div className="container-page pt-10 sm:pt-14">
      <h1 className="text-3xl font-semibold tracking-tight sm:text-4xl">Checkout</h1>
      <p className="mt-2 text-ink-soft">Confirm where we should deliver, then pay on PayFlow&apos;s secure page.</p>

      <form onSubmit={pay} noValidate className="mt-10 grid gap-10 lg:grid-cols-[1fr_400px]">
        <section>
          <h2 className="text-lg font-semibold">Delivery address</h2>
          <div className="mt-5">
            {!prefilled ? (
              <div className="space-y-4">
                <div className="skeleton h-12 w-full" />
                <div className="skeleton h-12 w-full" />
                <div className="skeleton h-12 w-full" />
              </div>
            ) : (
              <AddressFields value={address} onChange={setAddress} errors={errors} nameLabel="Recipient name" />
            )}
          </div>
          <label className="mt-5 flex cursor-pointer items-center gap-3 text-sm">
            <input
              type="checkbox"
              checked={saveToProfile}
              onChange={(e) => setSaveToProfile(e.target.checked)}
              className="size-4 accent-[#1428A0]"
            />
            Save this address to my account
          </label>
        </section>

        <aside className="lg:sticky lg:top-24 lg:self-start">
          <div className="card p-6">
            <h2 className="text-lg font-semibold">Order summary</h2>
            <ul className="mt-5 space-y-4">
              {cart.items.map((i) => (
                <li key={i.sku} className="flex items-center gap-3">
                  <div className="stage relative flex size-16 shrink-0 items-center justify-center rounded-xl">
                    <ProductImage src={i.image} alt="" className="h-[85%] w-[85%] object-contain" />
                    <span className="absolute -right-1.5 -top-1.5 flex size-5 items-center justify-center rounded-full bg-ink text-[11px] font-semibold text-white">
                      {i.quantity}
                    </span>
                  </div>
                  <div className="min-w-0 flex-1">
                    <p className="truncate text-sm font-semibold">{i.productName}</p>
                    <p className="text-xs text-ink-soft">
                      {i.colour}, {i.storage}
                    </p>
                  </div>
                  <p className="text-sm font-medium tabular-nums">{formatPaise(i.lineTotal)}</p>
                </li>
              ))}
            </ul>
            <dl className="mt-6 space-y-2 border-t border-line pt-5 text-sm">
              <div className="flex justify-between">
                <dt className="text-ink-soft">Subtotal</dt>
                <dd className="tabular-nums">{formatPaise(cart.total)}</dd>
              </div>
              <div className="flex justify-between">
                <dt className="flex items-center gap-1.5 text-ink-soft">
                  <Truck className="size-4" aria-hidden /> Delivery
                </dt>
                <dd className="font-medium text-success">Free</dd>
              </div>
            </dl>
            <div className="mt-4 flex items-baseline justify-between border-t border-line pt-4">
              <span className="font-semibold">Total</span>
              <span className="text-2xl font-semibold tabular-nums">{formatPaise(cart.total)}</span>
            </div>

            {error && (
              <div className="mt-5">
                <FormError message={error.title ? `${error.title}. ${error.message}` : error.message} />
              </div>
            )}

            <button type="submit" className="btn btn-primary mt-6 w-full py-4 text-base" disabled={busy}>
              {busy ? <Spinner className="size-4" /> : <Lock className="size-4" aria-hidden />}
              {busy ? "Opening PayFlow…" : "Pay securely with PayFlow"}
            </button>
            <p className="mt-3 flex items-start gap-2 text-xs leading-relaxed text-ink-faint">
              <ShieldCheck className="mt-px size-4 shrink-0" aria-hidden />
              You&apos;ll be taken to PayFlow to pay by UPI, card or net banking. Items are held for 20 minutes.
            </p>
          </div>
        </aside>
      </form>
    </div>
  );
}

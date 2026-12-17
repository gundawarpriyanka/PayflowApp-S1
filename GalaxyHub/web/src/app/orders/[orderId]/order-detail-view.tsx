"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import { useState } from "react";
import { ChevronLeft, RefreshCw } from "lucide-react";
import { api, ApiError, errorMessage, isPaymentsNotConfigured } from "@/lib/api";
import { presentStatus } from "@/lib/order-status";
import { formatDateTime, orderAddress } from "@/lib/order-utils";
import { useAsync } from "@/lib/use-async";
import { RequireAuth } from "@/components/require-auth";
import { OrderItems } from "@/components/order-items";
import { ErrorNotice, FormError, Spinner, StatusBadge } from "@/components/ui";

export function OrderDetailPage() {
  const { orderId } = useParams<{ orderId: string }>();
  return (
    <RequireAuth returnTo={`/orders/${orderId}`}>
      <OrderDetailView orderId={orderId} />
    </RequireAuth>
  );
}

function Row({ label, value }: { label: string; value: React.ReactNode }) {
  return (
    <div className="flex justify-between gap-4 py-2.5 text-sm">
      <dt className="text-ink-soft">{label}</dt>
      <dd className="text-right font-medium break-all">{value}</dd>
    </div>
  );
}

function OrderDetailView({ orderId }: { orderId: string }) {
  const { data: order, error, loading, reload } = useAsync(() => api.order(orderId), [orderId]);
  const [retrying, setRetrying] = useState(false);
  const [retryError, setRetryError] = useState<string | null>(null);

  async function retry() {
    setRetrying(true);
    setRetryError(null);
    try {
      const res = await api.retryPayment(orderId);
      if (!res?.checkoutUrl) throw new ApiError(502, "no_checkout_url", "PayFlow did not return a payment page.");
      window.location.href = res.checkoutUrl;
    } catch (err) {
      setRetrying(false);
      setRetryError(
        isPaymentsNotConfigured(err)
          ? "Online payments aren't set up for this store yet."
          : errorMessage(err, "We couldn't restart the payment."),
      );
    }
  }

  if (loading)
    return (
      <div className="container-page max-w-4xl! pt-14">
        <div className="skeleton h-10 w-64" />
        <div className="skeleton mt-10 h-64 w-full rounded-3xl" />
      </div>
    );

  if (error || !order) {
    const notFound = error instanceof ApiError && error.status === 404;
    return (
      <div className="container-page max-w-4xl! pt-14">
        {notFound ? (
          <div className="py-12 text-center">
            <h1 className="text-3xl font-semibold tracking-tight">Order not found</h1>
            <p className="mt-2 text-ink-soft">We couldn&apos;t find order {orderId} on your account.</p>
            <Link href="/orders" className="btn btn-primary mt-8">View orders</Link>
          </div>
        ) : (
          <ErrorNotice title="This order couldn't be loaded" message={errorMessage(error)} onRetry={reload} />
        )}
      </div>
    );
  }

  const p = presentStatus(order.status);
  const addr = orderAddress(order);

  return (
    <div className="container-page max-w-4xl! pt-8 sm:pt-10">
      <Link href="/orders" className="inline-flex items-center gap-1 text-sm text-ink-soft hover:text-ink">
        <ChevronLeft className="size-4" aria-hidden /> All orders
      </Link>
      <div className="mt-6 flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <h1 className="text-3xl font-semibold tracking-tight sm:text-4xl">{order.orderId}</h1>
          <p className="mt-2 text-ink-soft">Placed {formatDateTime(order.createdAt)}</p>
        </div>
        <StatusBadge status={order.status} />
      </div>

      {p.tone !== "success" && (
        <div className="mt-6 rounded-3xl bg-mist/70 p-5">
          <p className="font-semibold">{p.title}</p>
          <p className="mt-1 text-sm text-ink-soft">{p.message}</p>
          {retryError && (
            <div className="mt-3">
              <FormError message={retryError} />
            </div>
          )}
          <div className="mt-4 flex flex-wrap gap-3">
            {p.canRetry && (
              <button type="button" className="btn btn-primary btn-sm" onClick={retry} disabled={retrying}>
                {retrying ? <Spinner className="size-4" /> : <RefreshCw className="size-4" aria-hidden />}
                Try payment again
              </button>
            )}
            {p.isPending && (
              <button type="button" className="btn btn-outline btn-sm" onClick={reload}>
                <RefreshCw className="size-4" aria-hidden /> Refresh status
              </button>
            )}
          </div>
        </div>
      )}

      <div className="mt-8 grid gap-6 lg:grid-cols-[1.4fr_1fr]">
        <section className="card p-6">
          <h2 className="text-lg font-semibold">Items</h2>
          <div className="mt-2">
            {order.items?.length ? (
              <OrderItems items={order.items} total={order.total} />
            ) : (
              <p className="py-4 text-sm text-ink-soft">Item details are not available for this order.</p>
            )}
          </div>
        </section>

        <div className="space-y-6">
          <section className="card p-6">
            <h2 className="text-lg font-semibold">Delivery address</h2>
            <address className="mt-3 text-sm not-italic leading-relaxed text-ink-soft">
              <span className="font-medium text-ink">{addr.shippingName ?? "—"}</span>
              <br />
              {addr.addressLine1}
              {addr.addressLine2 && (
                <>
                  <br />
                  {addr.addressLine2}
                </>
              )}
              <br />
              {[addr.city, addr.state].filter(Boolean).join(", ")} {addr.pincode}
              {addr.mobile && (
                <>
                  <br />
                  Mobile {addr.mobile}
                </>
              )}
            </address>
          </section>

          <section className="card p-6">
            <h2 className="text-lg font-semibold">Payment</h2>
            <dl className="mt-2 divide-y divide-line">
              <Row label="Order status" value={p.label} />
              <Row label="Payment status" value={order.paymentStatus ? order.paymentStatus.replace(/_/g, " ") : "—"} />
              <Row label="Paid via" value="PayFlow" />
              <Row
                label="PayFlow payment ID"
                value={order.payflowPaymentId ? <code className="text-xs">{order.payflowPaymentId}</code> : "—"}
              />
              {typeof order.paymentAttempts === "number" && <Row label="Attempts" value={order.paymentAttempts} />}
              {order.paidAt && <Row label="Paid at" value={formatDateTime(order.paidAt)} />}
            </dl>
          </section>
        </div>
      </div>
    </div>
  );
}

"use client";

import Link from "next/link";
import { Check, Clock, RefreshCw, X, Ban } from "lucide-react";
import { presentStatus } from "@/lib/order-status";
import type { Order } from "@/lib/types";
import { OrderItems } from "./order-items";
import { FormError, Spinner } from "./ui";

export interface OrderResultPanelProps {
  order: Order;
  /** Polling gave up while the order is still PENDING_PAYMENT. */
  timedOut?: boolean;
  retrying?: boolean;
  retryError?: string | null;
  onRetry?: () => void;
  onCheckAgain?: () => void;
}

const ICON_STYLES = {
  success: "bg-success text-white",
  pending: "bg-accent-soft text-accent",
  danger: "bg-danger-soft text-danger",
  neutral: "bg-mist text-ink-soft",
} as const;

/** Presentational view of the payment result for an order (status → headline, message and actions). */
export function OrderResultPanel({ order, timedOut, retrying, retryError, onRetry, onCheckAgain }: OrderResultPanelProps) {
  const p = presentStatus(order.status);
  const pendingTooLong = p.isPending && timedOut;

  const title = pendingTooLong ? "Still waiting for PayFlow" : p.title;
  const message = pendingTooLong
    ? "Your payment hasn't been confirmed yet. If you completed it, it will appear in your orders shortly — you won't be charged twice."
    : p.message;

  return (
    <div className="mx-auto w-full max-w-2xl">
      <div className="flex flex-col items-center text-center">
        <div className={`pop flex size-20 items-center justify-center rounded-full ${ICON_STYLES[p.tone]}`}>
          {order.status === "PAID" ? (
            <Check className="size-10" strokeWidth={2.5} aria-hidden />
          ) : p.isPending ? (
            pendingTooLong ? <Clock className="size-9" aria-hidden /> : <Spinner className="size-9" />
          ) : order.status === "PAYMENT_FAILED" ? (
            <X className="size-9" strokeWidth={2.5} aria-hidden />
          ) : order.status === "CANCELLED" ? (
            <Ban className="size-9" aria-hidden />
          ) : (
            <Clock className="size-9" aria-hidden />
          )}
        </div>
        <h1 className="mt-6 text-3xl font-semibold tracking-tight sm:text-4xl" data-testid="result-title">
          {title}
        </h1>
        <p className="mt-3 max-w-md text-ink-soft" data-testid="result-message">
          {message}
        </p>
        <p className="mt-4 rounded-full bg-mist px-3 py-1 text-sm">
          Order <span className="font-semibold">{order.orderId}</span>
        </p>
      </div>

      {retryError && (
        <div className="mt-6">
          <FormError message={retryError} />
        </div>
      )}

      <div className="mt-8 flex flex-wrap justify-center gap-3">
        {order.status === "PAID" && (
          <>
            <Link href="/phones" className="btn btn-primary">Continue shopping</Link>
            <Link href="/orders" className="btn btn-outline">View orders</Link>
          </>
        )}
        {p.canRetry && onRetry && (
          <>
            <button type="button" className="btn btn-primary" onClick={onRetry} disabled={retrying}>
              {retrying ? <Spinner className="size-4" /> : <RefreshCw className="size-4" aria-hidden />}
              Try payment again
            </button>
            <Link href="/orders" className="btn btn-outline">View orders</Link>
          </>
        )}
        {pendingTooLong && (
          <>
            {onCheckAgain && (
              <button type="button" className="btn btn-primary" onClick={onCheckAgain}>
                <RefreshCw className="size-4" aria-hidden /> Check again
              </button>
            )}
            <Link href="/orders" className="btn btn-outline">View orders</Link>
          </>
        )}
        {order.status === "EXPIRED" && (
          <>
            <Link href="/phones" className="btn btn-primary">Shop again</Link>
            <Link href="/orders" className="btn btn-outline">View orders</Link>
          </>
        )}
      </div>

      {order.items && order.items.length > 0 && (
        <div className="card mt-12 p-6">
          <h2 className="text-lg font-semibold">{order.status === "PAID" ? "What's coming" : "Items in this order"}</h2>
          <div className="mt-2">
            <OrderItems items={order.items} total={order.total} />
          </div>
        </div>
      )}
    </div>
  );
}

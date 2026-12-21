"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import { useCallback, useEffect, useRef, useState } from "react";
import { api, ApiError, errorMessage, isPaymentsNotConfigured } from "@/lib/api";
import { POLL_INTERVAL_MS, POLL_TIMEOUT_MS, presentStatus } from "@/lib/order-status";
import type { Order } from "@/lib/types";
import { RequireAuth } from "@/components/require-auth";
import { OrderResultPanel } from "@/components/order-result-panel";
import { ErrorNotice, Spinner } from "@/components/ui";

export function ResultPage() {
  const { orderId } = useParams<{ orderId: string }>();
  return (
    <RequireAuth returnTo={`/orders/${orderId}/result`}>
      <ResultView key={orderId} orderId={orderId} />
    </RequireAuth>
  );
}

/**
 * The page PayFlow redirects back to. Query params (e.g. ?cancelled=1) are deliberately ignored:
 * the authoritative status always comes from GET /api/orders/{id}, which syncs with PayFlow server-side.
 */
function ResultView({ orderId }: { orderId: string }) {
  const [order, setOrder] = useState<Order | null>(null);
  const [error, setError] = useState<unknown>(null);
  const [timedOut, setTimedOut] = useState(false);
  const [retrying, setRetrying] = useState(false);
  const [retryError, setRetryError] = useState<string | null>(null);
  const [round, setRound] = useState(0);
  const startedAt = useRef(0);

  const load = useCallback(async () => {
    try {
      const o = await api.order(orderId);
      setOrder(o);
      setError(null);
      return o;
    } catch (err) {
      setError(err);
      return null;
    }
  }, [orderId]);

  // Fetch, then poll every 3 s while pending, for at most 60 s per round.
  useEffect(() => {
    let cancelled = false;
    let timer: number | undefined;
    startedAt.current = Date.now();

    const tick = async () => {
      const o = await load();
      if (cancelled) return;
      const pending = o ? presentStatus(o.status).isPending : false;
      const transientError = !o; // keep trying through brief API hiccups
      if (!pending && !transientError) return;
      if (Date.now() - startedAt.current >= POLL_TIMEOUT_MS) {
        setTimedOut(true);
        return;
      }
      timer = window.setTimeout(tick, POLL_INTERVAL_MS);
    };
    void tick();
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [load, round]);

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
          ? "Online payments aren't set up for this store yet. Ask your instructor to connect PayFlow."
          : errorMessage(err, "We couldn't restart the payment. Please try again."),
      );
      void load();
    }
  }

  if (!order) {
    if (error && (timedOut || (error instanceof ApiError && (error.status === 404 || error.status === 403)))) {
      const notFound = error instanceof ApiError && error.status === 404;
      return (
        <div className="container-page pt-14">
          {notFound ? (
            <div className="py-12 text-center">
              <h1 className="text-3xl font-semibold tracking-tight">Order not found</h1>
              <p className="mt-2 text-ink-soft">We couldn&apos;t find order {orderId} on your account.</p>
              <Link href="/orders" className="btn btn-primary mt-8">View orders</Link>
            </div>
          ) : (
            <ErrorNotice
              title="We couldn't load this order"
              message={errorMessage(error)}
              onRetry={() => {
                setTimedOut(false);
                setRound((r) => r + 1);
              }}
            />
          )}
        </div>
      );
    }
    return (
      <div className="container-page flex flex-col items-center pt-28 text-center">
        <Spinner className="size-8 text-accent" />
        <p className="mt-5 font-medium">Checking your payment…</p>
        <p className="mt-1 text-sm text-ink-soft">Order {orderId}</p>
      </div>
    );
  }

  return (
    <div className="container-page pt-12 sm:pt-16">
      <OrderResultPanel
        order={order}
        timedOut={timedOut}
        retrying={retrying}
        retryError={retryError}
        onRetry={retry}
        onCheckAgain={() => {
          setTimedOut(false);
          setRound((r) => r + 1);
        }}
      />
    </div>
  );
}

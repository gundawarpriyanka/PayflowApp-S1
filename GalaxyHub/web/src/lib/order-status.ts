import type { OrderStatus } from "./types";

export type Tone = "success" | "pending" | "danger" | "neutral";

export interface StatusPresentation {
  /** Short label for badges. */
  label: string;
  /** Headline for the payment result page. */
  title: string;
  /** Supporting sentence for the payment result page. */
  message: string;
  tone: Tone;
  /** Customer can start a new PayFlow payment for this order. */
  canRetry: boolean;
  /** Result page should keep polling. */
  isPending: boolean;
}

const MAP: Record<OrderStatus, StatusPresentation> = {
  PAID: {
    label: "Paid",
    title: "Order confirmed",
    message: "Thank you! Your payment was received and your Galaxy is being prepared for dispatch.",
    tone: "success",
    canRetry: false,
    isPending: false,
  },
  PENDING_PAYMENT: {
    label: "Awaiting payment",
    title: "Confirming your payment…",
    message: "We're checking with PayFlow. This usually takes a few seconds — please keep this page open.",
    tone: "pending",
    canRetry: false,
    isPending: true,
  },
  PAYMENT_FAILED: {
    label: "Payment failed",
    title: "Your payment didn't go through",
    message: "No money was taken. You can try again with the same or a different payment method.",
    tone: "danger",
    canRetry: true,
    isPending: false,
  },
  CANCELLED: {
    label: "Cancelled",
    title: "Payment cancelled",
    message: "You left the payment page before paying. Your items are still in this order if you'd like to try again.",
    tone: "neutral",
    canRetry: true,
    isPending: false,
  },
  EXPIRED: {
    label: "Expired",
    title: "This order has expired",
    message: "We held your items for 20 minutes but payment wasn't completed. Add them to your cart again to place a new order.",
    tone: "neutral",
    canRetry: false,
    isPending: false,
  },
};

export function presentStatus(status: string | null | undefined): StatusPresentation {
  if (status && status in MAP) return MAP[status as OrderStatus];
  return {
    label: status ? status.replace(/_/g, " ").toLowerCase() : "Unknown",
    title: "Order status unavailable",
    message: "We couldn't determine the status of this order. Please check again in a moment.",
    tone: "neutral",
    canRetry: false,
    isPending: false,
  };
}

/** Polling policy for the result page: every 3 s, give up after 60 s. */
export const POLL_INTERVAL_MS = 3000;
export const POLL_TIMEOUT_MS = 60000;

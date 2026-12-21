import type { CheckoutSession, PaymentMethod, PaymentStatus } from "./types";
import { safeHttpUrl } from "./api";

export type SimulatedOutcome = "SUCCESS" | "FAILURE" | "PENDING" | "TIMEOUT" | "CANCELLED";

export const TEST_UPI_IDS: { value: string; outcome: string }[] = [
  { value: "success@payflow", outcome: "Succeeds" },
  { value: "failure@payflow", outcome: "Declined" },
  { value: "pending@payflow", outcome: "Pending, then succeeds" },
  { value: "timeout@payflow", outcome: "Pending, then fails (timeout)" },
];

export const TEST_CARDS: { number: string; outcome: string }[] = [
  { number: "4242424242424242", outcome: "Succeeds" },
  { number: "4000000000000002", outcome: "Declined" },
  { number: "4000000000000259", outcome: "Pending, then succeeds" },
  { number: "4000000000000119", outcome: "Pending, then fails (timeout)" },
];

export const BANKS: { code: string; name: string }[] = [
  { code: "HDFC", name: "HDFC Bank" },
  { code: "ICICI", name: "ICICI Bank" },
  { code: "SBIN", name: "State Bank of India" },
  { code: "AXIS", name: "Axis Bank" },
  { code: "KKBK", name: "Kotak Mahindra Bank" },
];

export const OUTCOME_OPTIONS: { value: "" | SimulatedOutcome; label: string }[] = [
  { value: "", label: "Use the test value" },
  { value: "SUCCESS", label: "Success" },
  { value: "FAILURE", label: "Failure" },
  { value: "PENDING", label: "Pending" },
  { value: "TIMEOUT", label: "Timeout" },
  { value: "CANCELLED", label: "Cancelled" },
];

export function formatCardNumber(raw: string): string {
  return raw.replace(/\D/g, "").slice(0, 16).replace(/(\d{4})(?=\d)/g, "$1 ");
}

export function formatExpiry(raw: string): string {
  const d = raw.replace(/\D/g, "").slice(0, 4);
  return d.length > 2 ? `${d.slice(0, 2)}/${d.slice(2)}` : d;
}

export interface PaymentForm {
  method: PaymentMethod;
  upiId: string;
  cardNumber: string;
  cardExpiry: string;
  cardCvc: string;
  bankCode: string;
}

/** Client-side checks before calling confirm. Returns an error message or null. */
export function validatePaymentForm(f: PaymentForm): string | null {
  if (f.method === "UPI") {
    if (!/^[\w.-]{2,}@[a-zA-Z][\w.-]*$/.test(f.upiId.trim())) return "Enter a UPI ID like name@bank.";
    return null;
  }
  if (f.method === "CARD") {
    const digits = f.cardNumber.replace(/\D/g, "");
    if (digits.length !== 16) return "Enter the 16-digit card number.";
    const m = /^(\d{2})\/(\d{2})$/.exec(f.cardExpiry);
    if (!m || Number(m[1]) < 1 || Number(m[1]) > 12) return "Enter the expiry as MM/YY.";
    if (!/^\d{3,4}$/.test(f.cardCvc)) return "Enter the 3-digit CVC.";
    return null;
  }
  if (!BANKS.some((b) => b.code === f.bankCode)) return "Choose your bank.";
  return null;
}

export function buildConfirmBody(f: PaymentForm, outcome: "" | SimulatedOutcome) {
  const base: Record<string, string> = { payment_method: f.method };
  if (f.method === "UPI") base.upi_id = f.upiId.trim();
  if (f.method === "CARD") {
    base.card_number = f.cardNumber.replace(/\D/g, "");
    base.card_expiry = f.cardExpiry;
    base.card_cvc = f.cardCvc;
  }
  if (f.method === "NETBANKING") base.bank_code = f.bankCode;
  if (outcome) base.simulated_outcome = outcome;
  return base;
}

export type ResultKind = "success" | "failed" | "pending" | "cancelled";

export interface ResultView {
  kind: ResultKind;
  title: string;
  /** Seconds before automatically returning to the merchant. 0 = immediately. */
  redirectAfter: number;
}

/** What the customer sees after confirm, and how soon we send them back to the merchant. */
export function resultViewFor(status: PaymentStatus): ResultView {
  switch (status) {
    case "SUCCEEDED":
      return { kind: "success", title: "Payment successful", redirectAfter: 3 };
    case "FAILED":
      return { kind: "failed", title: "Payment failed", redirectAfter: 4 };
    case "CANCELLED":
      return { kind: "cancelled", title: "Payment cancelled", redirectAfter: 0 };
    default:
      return { kind: "pending", title: "Payment processing", redirectAfter: 4 };
  }
}

/** Append payment_id/status to a merchant URL, as the API does for redirect_url. */
export function withPaymentParams(url: string | null | undefined, paymentId: string, status: PaymentStatus): string | null {
  const safe = safeHttpUrl(url);
  if (!safe) return null;
  const u = new URL(safe);
  u.searchParams.set("payment_id", paymentId);
  u.searchParams.set("status", status);
  return u.toString();
}

export type SessionState =
  | { kind: "payable" }
  | { kind: "expired" }
  | { kind: "completed"; status: PaymentStatus };

/** Decide whether a fetched checkout session can still be paid. */
export function sessionState(s: CheckoutSession, now: number): SessionState {
  if (s.status === "REQUIRES_PAYMENT_METHOD" || s.status === "CREATED") {
    const exp = Date.parse(s.expires_at);
    if (!Number.isNaN(exp) && exp <= now) return { kind: "expired" };
    return { kind: "payable" };
  }
  return { kind: "completed", status: s.status };
}

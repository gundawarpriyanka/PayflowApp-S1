import { describe, expect, it } from "vitest";
import { buildConfirmBody, formatCardNumber, formatExpiry, resultViewFor, sessionState, validatePaymentForm, withPaymentParams } from "./checkout";
import type { CheckoutSession } from "./types";

const base = { method: "UPI" as const, upiId: "", cardNumber: "", cardExpiry: "", cardCvc: "", bankCode: "" };

describe("checkout outcome rules", () => {
  it("redirects after 3s on success, ~4s on failure/pending, immediately on cancel", () => {
    expect(resultViewFor("SUCCEEDED")).toEqual({ kind: "success", title: "Payment successful", redirectAfter: 3 });
    expect(resultViewFor("FAILED").redirectAfter).toBe(4);
    expect(resultViewFor("PENDING")).toMatchObject({ kind: "pending", redirectAfter: 4 });
    expect(resultViewFor("PROCESSING").kind).toBe("pending");
    expect(resultViewFor("CANCELLED")).toMatchObject({ kind: "cancelled", redirectAfter: 0 });
  });

  it("decides whether a session can be paid", () => {
    const s = { status: "REQUIRES_PAYMENT_METHOD", expires_at: "2026-12-14T10:30:00Z" } as CheckoutSession;
    expect(sessionState(s, Date.parse("2026-12-14T10:20:00Z"))).toEqual({ kind: "payable" });
    expect(sessionState(s, Date.parse("2026-12-14T10:31:00Z"))).toEqual({ kind: "expired" });
    expect(sessionState({ ...s, status: "SUCCEEDED" }, 0)).toEqual({ kind: "completed", status: "SUCCEEDED" });
  });

  it("adds payment params to merchant URLs and rejects unsafe ones", () => {
    expect(withPaymentParams("http://localhost:3000/orders/GH-ORD-10001/result?cancelled=1", "PAY-1", "CANCELLED")).toBe(
      "http://localhost:3000/orders/GH-ORD-10001/result?cancelled=1&payment_id=PAY-1&status=CANCELLED",
    );
    expect(withPaymentParams("javascript:alert(1)", "PAY-1", "SUCCEEDED")).toBeNull();
  });
});

describe("payment form", () => {
  it("validates UPI, card and net banking input", () => {
    expect(validatePaymentForm({ ...base, upiId: "success@payflow" })).toBeNull();
    expect(validatePaymentForm({ ...base, upiId: "nope" })).toMatch(/UPI/);
    const card = { ...base, method: "CARD" as const, cardNumber: "4242 4242 4242 4242", cardExpiry: "12/30", cardCvc: "123" };
    expect(validatePaymentForm(card)).toBeNull();
    expect(validatePaymentForm({ ...card, cardExpiry: "13/30" })).toMatch(/MM\/YY/);
    expect(validatePaymentForm({ ...card, cardNumber: "4242" })).toMatch(/16-digit/);
    expect(validatePaymentForm({ ...base, method: "NETBANKING", bankCode: "HDFC" })).toBeNull();
    expect(validatePaymentForm({ ...base, method: "NETBANKING", bankCode: "XXXX" })).toMatch(/bank/);
  });

  it("builds the confirm body per method and strips card formatting", () => {
    expect(buildConfirmBody({ ...base, upiId: " failure@payflow " }, "")).toEqual({ payment_method: "UPI", upi_id: "failure@payflow" });
    expect(
      buildConfirmBody({ ...base, method: "CARD", cardNumber: "4000 0000 0000 0002", cardExpiry: "12/30", cardCvc: "123" }, "PENDING"),
    ).toEqual({ payment_method: "CARD", card_number: "4000000000000002", card_expiry: "12/30", card_cvc: "123", simulated_outcome: "PENDING" });
    expect(buildConfirmBody({ ...base, method: "NETBANKING", bankCode: "SBIN" }, "")).toEqual({ payment_method: "NETBANKING", bank_code: "SBIN" });
  });

  it("formats card number and expiry while typing", () => {
    expect(formatCardNumber("4242424242424242999")).toBe("4242 4242 4242 4242");
    expect(formatExpiry("1230")).toBe("12/30");
    expect(formatExpiry("1")).toBe("1");
  });
});

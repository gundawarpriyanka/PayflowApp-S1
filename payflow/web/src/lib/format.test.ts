import { describe, expect, it } from "vitest";
import {
  formatDate,
  formatDateTime,
  formatINR,
  formatINRCompact,
  formatINRShort,
  formatPercent,
  formatPeriod,
  humanize,
  istDayBoundary,
  rupeesToPaise,
  formatCountdown,
  formatMethod,
} from "./format";

describe("formatINR (paise → ₹ en-IN)", () => {
  it("formats with lakh/crore grouping and two decimals", () => {
    expect(formatINR(13999900)).toBe("₹1,39,999.00");
    expect(formatINR(18699900)).toBe("₹1,86,999.00");
    expect(formatINR(100)).toBe("₹1.00");
    expect(formatINR(150050)).toBe("₹1,500.50");
    expect(formatINR(1000000000)).toBe("₹1,00,00,000.00");
    expect(formatINR(0)).toBe("₹0.00");
    expect(formatINR(5)).toBe("₹0.05");
  });

  it("handles negatives and missing values", () => {
    expect(formatINR(-250)).toBe("-₹2.50");
    expect(formatINR(null)).toBe("—");
    expect(formatINR(undefined)).toBe("—");
    expect(formatINR(Number.NaN)).toBe("—");
  });

  it("short and compact variants", () => {
    expect(formatINRShort(13999900)).toBe("₹1,39,999");
    expect(formatINRShort(150050)).toBe("₹1,500.50");
    expect(formatINRCompact(13999900)).toBe("₹1.4L");
    expect(formatINRCompact(2500000000)).toBe("₹2.5Cr");
    expect(formatINRCompact(1250000)).toBe("₹12.5K");
    expect(formatINRCompact(95000)).toBe("₹950");
  });
});

describe("rupeesToPaise", () => {
  it("parses rupee input without float errors", () => {
    expect(rupeesToPaise("1500")).toBe(150000);
    expect(rupeesToPaise("1,500.5")).toBe(150050);
    expect(rupeesToPaise("₹ 0.29")).toBe(29);
    expect(rupeesToPaise("1139999.99")).toBe(113999999);
  });
  it("rejects invalid input", () => {
    expect(rupeesToPaise("")).toBeNull();
    expect(rupeesToPaise("0")).toBeNull();
    expect(rupeesToPaise("-5")).toBeNull();
    expect(rupeesToPaise("1.234")).toBeNull();
    expect(rupeesToPaise("abc")).toBeNull();
  });
});

describe("dates in Asia/Kolkata", () => {
  it("shows UTC instants in IST", () => {
    // 10:15:30Z = 15:45 IST
    expect(formatDateTime("2026-12-14T10:15:30Z")).toBe("14 Dec 2026, 3:45 pm");
    // 20:00Z on the 14th is already the 15th in IST
    expect(formatDate("2026-12-14T20:00:00Z")).toBe("15 Dec 2026");
  });
  it("handles bad input", () => {
    expect(formatDateTime(null)).toBe("—");
    expect(formatDateTime("not-a-date")).toBe("—");
  });
  it("converts picked days to IST day boundaries", () => {
    expect(istDayBoundary("2026-12-14", "start")).toBe("2026-12-13T18:30:00.000Z");
    expect(istDayBoundary("2026-12-14", "end")).toBe("2026-12-14T18:29:59.999Z");
    expect(istDayBoundary("", "start")).toBeUndefined();
  });
  it("labels chart periods", () => {
    expect(formatPeriod("2026-12-14", "day")).toBe("14 Dec");
    expect(formatPeriod("2026-12-01", "month")).toBe("Dec 26");
    expect(formatPeriod("2026-12", "month")).toBe("Dec 26");
  });
});

describe("misc", () => {
  it("humanizes enum values", () => {
    expect(humanize("REQUIRES_PAYMENT_METHOD")).toBe("Requires payment method");
    expect(humanize("payment.succeeded")).toBe("Payment succeeded");
    expect(humanize("Payment created via API")).toBe("Payment created via API");
    expect(humanize(null)).toBe("—");
  });
  it("labels payment methods", () => {
    expect(formatMethod("UPI")).toBe("UPI");
    expect(formatMethod("NETBANKING")).toBe("Net banking");
    expect(formatMethod("CARD")).toBe("Card");
    expect(formatMethod(null)).toBe("—");
  });
  it("formats percents and countdowns", () => {
    expect(formatPercent(97.456)).toBe("97.5%");
    expect(formatCountdown(125)).toBe("2:05");
  });
});

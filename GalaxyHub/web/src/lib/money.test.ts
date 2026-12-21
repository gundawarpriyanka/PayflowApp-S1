import { describe, expect, it } from "vitest";
import { formatPaise, sumLines } from "./money";

describe("formatPaise", () => {
  it("formats whole rupees with Indian digit grouping and no decimals", () => {
    expect(formatPaise(12999900)).toBe("₹1,29,999");
    expect(formatPaise(13999900)).toBe("₹1,39,999");
    expect(formatPaise(18699900)).toBe("₹1,86,999");
    expect(formatPaise(7999900)).toBe("₹79,999");
    expect(formatPaise(100)).toBe("₹1");
    expect(formatPaise(0)).toBe("₹0");
  });

  it("formats crores with lakh/crore grouping", () => {
    expect(formatPaise(1234567800)).toBe("₹1,23,45,678");
  });

  it("shows two decimals only when there are paise", () => {
    expect(formatPaise(12345)).toBe("₹123.45");
    expect(formatPaise(12999950)).toBe("₹1,29,999.50");
    expect(formatPaise(5)).toBe("₹0.05");
  });

  it("handles negatives and invalid input", () => {
    expect(formatPaise(-50000)).toBe("-₹500");
    expect(formatPaise(undefined)).toBe("₹—");
    expect(formatPaise(null)).toBe("₹—");
    expect(formatPaise(Number.NaN)).toBe("₹—");
  });
});

describe("sumLines", () => {
  it("sums unit price × quantity with no tax or delivery fee", () => {
    expect(
      sumLines([
        { unitPrice: 12999900, quantity: 1 },
        { unitPrice: 7999900, quantity: 2 },
      ]),
    ).toBe(28999700);
    expect(sumLines([])).toBe(0);
  });
});

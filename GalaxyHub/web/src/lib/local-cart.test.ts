import { describe, expect, it } from "vitest";
import {
  addLine,
  clampQuantity,
  MAX_QTY_PER_SKU,
  parseLocalCart,
  removeLine,
  setLineQuantity,
  toCart,
  toMergePayload,
  type LocalCartLine,
} from "./local-cart";
import { safeNext } from "./safe-redirect";

const ultra: LocalCartLine = {
  sku: "S26U-256GB-TITANIUMBLACK",
  productName: "Galaxy S26 Ultra",
  slug: "galaxy-s26-ultra",
  colour: "Titanium Black",
  storage: "256GB",
  image: "/products/galaxy-s26-ultra-titanium-black.svg",
  unitPrice: 12999900,
  quantity: 1,
  stock: 47,
};

const flip: LocalCartLine = {
  ...ultra,
  sku: "ZFLIP7-256GB-MINT",
  productName: "Galaxy Z Flip7",
  slug: "galaxy-z-flip7",
  colour: "Mint",
  unitPrice: 10999900,
  stock: 3,
};

describe("local cart", () => {
  it("adds new lines and increments existing ones", () => {
    let lines = addLine([], ultra);
    lines = addLine(lines, { ...ultra, quantity: 2 });
    expect(lines).toHaveLength(1);
    expect(lines[0].quantity).toBe(3);
  });

  it("caps quantity at 5 per SKU and at available stock", () => {
    let lines = addLine([], { ...ultra, quantity: 4 });
    lines = addLine(lines, { ...ultra, quantity: 4 });
    expect(lines[0].quantity).toBe(MAX_QTY_PER_SKU);
    const f = addLine([], { ...flip, quantity: 5 });
    expect(f[0].quantity).toBe(3);
    expect(clampQuantity(9)).toBe(5);
    expect(clampQuantity(-1)).toBe(0);
  });

  it("does not add out-of-stock lines", () => {
    expect(addLine([], { ...flip, stock: 0 })).toEqual([]);
  });

  it("updates and removes lines", () => {
    let lines = addLine(addLine([], ultra), flip);
    lines = setLineQuantity(lines, ultra.sku, 2);
    expect(lines.find((l) => l.sku === ultra.sku)?.quantity).toBe(2);
    lines = setLineQuantity(lines, ultra.sku, 0);
    expect(lines.map((l) => l.sku)).toEqual([flip.sku]);
    expect(removeLine(lines, flip.sku)).toEqual([]);
  });

  it("computes the cart total as the plain sum (no tax, no delivery)", () => {
    const cart = toCart([{ ...ultra, quantity: 2 }, flip]);
    expect(cart.itemCount).toBe(3);
    expect(cart.total).toBe(12999900 * 2 + 10999900);
    expect(cart.items[0].lineTotal).toBe(25999800);
    expect(cart.currency).toBe("INR");
  });

  it("builds the /api/cart/merge payload with one entry per SKU", () => {
    const payload = toMergePayload([
      { ...ultra, quantity: 3 },
      { ...ultra, quantity: 4 },
      flip,
      { ...flip, sku: "", quantity: 1 },
    ]);
    expect(payload).toEqual({
      items: [
        { sku: ultra.sku, quantity: 5 },
        { sku: flip.sku, quantity: 1 },
      ],
    });
    expect(toMergePayload([])).toEqual({ items: [] });
  });

  it("parses stored data defensively", () => {
    expect(parseLocalCart(null)).toEqual([]);
    expect(parseLocalCart("not json")).toEqual([]);
    expect(parseLocalCart('{"sku":"x"}')).toEqual([]);
    expect(parseLocalCart(JSON.stringify([ultra, { foo: 1 }, { ...flip, quantity: 99 }]))).toEqual([
      ultra,
      { ...flip, quantity: 3 },
    ]);
  });
});

describe("safeNext", () => {
  it("allows only same-site relative paths", () => {
    expect(safeNext("/checkout")).toBe("/checkout");
    expect(safeNext("/orders/GH-ORD-10001/result")).toBe("/orders/GH-ORD-10001/result");
    expect(safeNext("https://evil.example")).toBe("/");
    expect(safeNext("//evil.example")).toBe("/");
    expect(safeNext("/\\evil.example")).toBe("/");
    expect(safeNext("/login")).toBe("/");
    expect(safeNext(null, "/account")).toBe("/account");
  });
});

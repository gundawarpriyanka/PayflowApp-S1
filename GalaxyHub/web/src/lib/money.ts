/**
 * Money is always handled as integer paise (₹1 = 100 paise).
 * formatPaise(12999900) → "₹1,29,999"; formatPaise(12345) → "₹123.45".
 */
const wholeFormatter = new Intl.NumberFormat("en-IN", {
  maximumFractionDigits: 0,
  minimumFractionDigits: 0,
});

const fractionFormatter = new Intl.NumberFormat("en-IN", {
  maximumFractionDigits: 2,
  minimumFractionDigits: 2,
});

export function formatPaise(paise: number | null | undefined): string {
  if (paise === null || paise === undefined || !Number.isFinite(paise)) return "₹—";
  const value = Math.round(paise);
  const negative = value < 0;
  const abs = Math.abs(value);
  const rupees = Math.floor(abs / 100);
  const remainder = abs % 100;
  const body =
    remainder === 0
      ? wholeFormatter.format(rupees)
      : fractionFormatter.format(rupees + remainder / 100);
  return `${negative ? "-" : ""}₹${body}`;
}

/** Sum of unitPrice × quantity, in paise. No tax, no delivery fee. */
export function sumLines(lines: { unitPrice: number; quantity: number }[]): number {
  return lines.reduce((acc, l) => acc + Math.round(l.unitPrice) * Math.round(l.quantity), 0);
}

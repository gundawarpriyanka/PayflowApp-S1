// Money is always integer paise. Display is en-IN (lakh/crore grouping). Times display in Asia/Kolkata.

export const TIME_ZONE = "Asia/Kolkata";
const DASH = "—";

const inrFormatter = new Intl.NumberFormat("en-IN", {
  style: "currency",
  currency: "INR",
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
});

const inrWholeFormatter = new Intl.NumberFormat("en-IN", {
  style: "currency",
  currency: "INR",
  minimumFractionDigits: 0,
  maximumFractionDigits: 0,
});

const integerFormatter = new Intl.NumberFormat("en-IN");

function isNum(v: unknown): v is number {
  return typeof v === "number" && Number.isFinite(v);
}

/** 13999900 → "₹1,39,999.00" */
export function formatINR(paise: number | null | undefined): string {
  if (!isNum(paise)) return DASH;
  const negative = paise < 0;
  const abs = Math.abs(Math.trunc(paise));
  const rupees = Math.floor(abs / 100);
  const rest = abs % 100;
  // Format rupees and paise separately so huge values never go through float division.
  const whole = inrWholeFormatter.format(rupees);
  return `${negative ? "-" : ""}${whole}.${String(rest).padStart(2, "0")}`;
}

/** 13999900 → "₹1,39,999" (drops paise when they are zero, keeps them otherwise). */
export function formatINRShort(paise: number | null | undefined): string {
  if (!isNum(paise)) return DASH;
  return paise % 100 === 0 ? inrWholeFormatter.format(paise / 100) : inrFormatter.format(paise / 100);
}

/** Compact axis labels: ₹950, ₹12.5K, ₹1.4L, ₹2.1Cr */
export function formatINRCompact(paise: number | null | undefined): string {
  if (!isNum(paise)) return DASH;
  const r = paise / 100;
  const abs = Math.abs(r);
  const trim = (n: number) => n.toFixed(1).replace(/\.0$/, "");
  if (abs >= 1e7) return `₹${trim(r / 1e7)}Cr`;
  if (abs >= 1e5) return `₹${trim(r / 1e5)}L`;
  if (abs >= 1e3) return `₹${trim(r / 1e3)}K`;
  return `₹${Math.round(r)}`;
}

export function formatNumber(n: number | null | undefined): string {
  return isNum(n) ? integerFormatter.format(n) : DASH;
}

export function formatPercent(n: number | null | undefined, digits = 1): string {
  return isNum(n) ? `${n.toFixed(digits)}%` : DASH;
}

/**
 * Parse a rupee amount typed by a person ("1,500.5") into paise (150050) without floats.
 * Returns null when the input is not a valid positive amount with at most 2 decimals.
 */
export function rupeesToPaise(input: string): number | null {
  const cleaned = input.replace(/[₹,\s]/g, "");
  const m = /^(\d+)(?:\.(\d{0,2}))?$/.exec(cleaned);
  if (!m) return null;
  const paise = Number(m[1]) * 100 + Number((m[2] ?? "").padEnd(2, "0"));
  return Number.isSafeInteger(paise) && paise > 0 ? paise : null;
}

function toDate(iso: string | null | undefined): Date | null {
  if (!iso) return null;
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? null : d;
}

const dateTimeFmt = new Intl.DateTimeFormat("en-IN", {
  timeZone: TIME_ZONE,
  day: "numeric",
  month: "short",
  year: "numeric",
  hour: "numeric",
  minute: "2-digit",
  hour12: true,
});

const dateFmt = new Intl.DateTimeFormat("en-IN", {
  timeZone: TIME_ZONE,
  day: "numeric",
  month: "short",
  year: "numeric",
});

const timeFmt = new Intl.DateTimeFormat("en-IN", {
  timeZone: TIME_ZONE,
  hour: "numeric",
  minute: "2-digit",
  second: "2-digit",
  hour12: true,
});

/** Normalise the narrow no-break spaces some ICU versions emit, so output is stable. */
function clean(s: string): string {
  return s.replace(/[  ]/g, " ").replace(/\b(am|pm)\b/gi, (m) => m.toLowerCase());
}

/** "2026-12-14T10:15:30Z" → "14 Dec 2026, 3:45 pm" (IST) */
export function formatDateTime(iso: string | null | undefined): string {
  const d = toDate(iso);
  return d ? clean(dateTimeFmt.format(d)) : DASH;
}

export function formatDate(iso: string | null | undefined): string {
  const d = toDate(iso);
  return d ? clean(dateFmt.format(d)) : DASH;
}

export function formatTime(iso: string | null | undefined): string {
  const d = toDate(iso);
  return d ? clean(timeFmt.format(d)) : DASH;
}

/** Chart period labels: "2026-12-14" → "14 Dec"; month granularity "2026-12"/"2026-12-01" → "Dec 26". */
export function formatPeriod(period: string, granularity: "day" | "week" | "month"): string {
  const m = /^(\d{4})-(\d{2})(?:-(\d{2}))?/.exec(period);
  if (!m) return period;
  const [, y, mo, d] = m;
  const months = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];
  const monthName = months[Number(mo) - 1] ?? mo;
  if (granularity === "month" || !d) return `${monthName} ${y.slice(2)}`;
  return `${Number(d)} ${monthName}`;
}

/** Convert a yyyy-mm-dd date picked in the UI into an ISO instant at the start/end of that IST day. */
export function istDayBoundary(date: string, edge: "start" | "end"): string | undefined {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) return undefined;
  const time = edge === "start" ? "00:00:00.000" : "23:59:59.999";
  const d = new Date(`${date}T${time}+05:30`);
  return Number.isNaN(d.getTime()) ? undefined : d.toISOString();
}

/** "REQUIRES_PAYMENT_METHOD" → "Requires payment method" */
export function humanize(value: string | null | undefined): string {
  if (!value) return DASH;
  if (/\s/.test(value)) return value; // already a sentence from the API: keep as written
  const s = value.replace(/[_.]/g, " ").toLowerCase().trim();
  return s.charAt(0).toUpperCase() + s.slice(1);
}

/** Seconds remaining until an ISO instant (never negative). */
export function secondsUntil(iso: string | null | undefined, now: number): number {
  const d = toDate(iso);
  if (!d) return 0;
  return Math.max(0, Math.floor((d.getTime() - now) / 1000));
}

export function formatCountdown(seconds: number): string {
  const m = Math.floor(seconds / 60);
  const s = seconds % 60;
  return `${m}:${String(s).padStart(2, "0")}`;
}

const METHOD_LABELS: Record<string, string> = { UPI: "UPI", CARD: "Card", NETBANKING: "Net banking" };

/** UPI → "UPI", NETBANKING → "Net banking" */
export function formatMethod(method: string | null | undefined): string {
  if (!method) return DASH;
  return METHOD_LABELS[method] ?? humanize(method);
}

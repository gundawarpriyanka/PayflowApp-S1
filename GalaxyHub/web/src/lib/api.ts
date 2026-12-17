import type {
  Cart,
  CheckoutRequest,
  CheckoutResponse,
  Customer,
  Order,
  ProductDetail,
  ProductSummary,
  Profile,
} from "./types";

/** Error thrown for any non-2xx API response or network failure. */
export class ApiError extends Error {
  readonly status: number;
  readonly code: string;

  constructor(status: number, code: string, message: string) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.code = code;
  }

  get isUnauthorized() {
    return this.status === 401;
  }

  get isNetwork() {
    return this.status === 0;
  }
}

const NETWORK_MESSAGE =
  "We can't reach the GalaxyHub service right now. Please check that the API is running and try again.";

/** Parses `{error:{code,message}}` (contract) and tolerates other common shapes. */
export async function parseError(res: Response): Promise<ApiError> {
  let code = `http_${res.status}`;
  let message = res.statusText || "Something went wrong.";
  try {
    const body: unknown = await res.json();
    if (body && typeof body === "object") {
      const b = body as Record<string, unknown>;
      const err = (b.error && typeof b.error === "object" ? b.error : b) as Record<string, unknown>;
      if (typeof err.code === "string") code = err.code;
      if (typeof err.message === "string") message = err.message;
      else if (typeof err.detail === "string") message = err.detail;
    }
  } catch {
    // Non-JSON body (e.g. proxy error page while the API is down).
  }
  if (res.status >= 500 && /ECONNREFUSED|socket|proxy/i.test(message)) message = NETWORK_MESSAGE;
  if (res.status === 500 && code === "http_500") message = NETWORK_MESSAGE;
  return new ApiError(res.status, code, message);
}

type Method = "GET" | "POST" | "PUT" | "PATCH" | "DELETE";

export async function request<T>(method: Method, path: string, body?: unknown): Promise<T> {
  let res: Response;
  try {
    res = await fetch(path, {
      method,
      credentials: "include",
      cache: "no-store",
      headers: {
        Accept: "application/json",
        "X-Requested-With": "galaxyhub-web",
        ...(body !== undefined ? { "Content-Type": "application/json" } : {}),
      },
      body: body !== undefined ? JSON.stringify(body) : undefined,
    });
  } catch {
    throw new ApiError(0, "network_error", NETWORK_MESSAGE);
  }
  if (!res.ok) throw await parseError(res);
  if (res.status === 204) return undefined as T;
  const text = await res.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

function qs(params: Record<string, string | undefined>): string {
  const sp = new URLSearchParams();
  for (const [k, v] of Object.entries(params)) if (v) sp.set(k, v);
  const s = sp.toString();
  return s ? `?${s}` : "";
}

export const api = {
  // auth
  me: () => request<Customer>("GET", "/api/auth/me"),
  login: (email: string, password: string) =>
    request<Customer | undefined>("POST", "/api/auth/login", { email, password }),
  register: (data: { name: string; email: string; password: string; mobile: string }) =>
    request<Customer | undefined>("POST", "/api/auth/register", data),
  logout: () => request<void>("POST", "/api/auth/logout"),

  // catalogue
  products: (params: { q?: string; series?: string } = {}) =>
    request<ProductSummary[]>("GET", `/api/products${qs(params)}`),
  product: (slug: string) => request<ProductDetail>("GET", `/api/products/${encodeURIComponent(slug)}`),

  // cart
  cart: () => request<Cart>("GET", "/api/cart"),
  addToCart: (sku: string, quantity: number) => request<Cart>("POST", "/api/cart/items", { sku, quantity }),
  updateCartItem: (sku: string, quantity: number) =>
    request<Cart>("PATCH", `/api/cart/items/${encodeURIComponent(sku)}`, { quantity }),
  removeCartItem: (sku: string) => request<Cart>("DELETE", `/api/cart/items/${encodeURIComponent(sku)}`),
  mergeCart: (items: { sku: string; quantity: number }[]) => request<Cart>("POST", "/api/cart/merge", { items }),

  // profile
  profile: () => request<Profile>("GET", "/api/profile"),
  updateProfile: (data: Partial<Profile>) => request<Profile>("PUT", "/api/profile", data),

  // checkout & orders
  checkout: (data: CheckoutRequest) => request<CheckoutResponse>("POST", "/api/checkout", data),
  orders: () => request<Order[]>("GET", "/api/orders"),
  order: (orderId: string) => request<Order>("GET", `/api/orders/${encodeURIComponent(orderId)}`),
  retryPayment: (orderId: string) =>
    request<CheckoutResponse>("POST", `/api/orders/${encodeURIComponent(orderId)}/retry-payment`),
};

/** True when the API signals that PayFlow keys are not set up yet. */
export function isPaymentsNotConfigured(err: unknown): boolean {
  if (!(err instanceof ApiError)) return false;
  if (/not[_ ]?configured|payments?_unavailable|payflow_unavailable/i.test(err.code)) return true;
  return err.status === 503 && /pay/i.test(`${err.code} ${err.message}`);
}

export function errorMessage(err: unknown, fallback = "Something went wrong. Please try again."): string {
  if (err instanceof ApiError) return err.message || fallback;
  if (err instanceof Error && err.message) return err.message;
  return fallback;
}

/** Cart responses may omit derived fields; normalise defensively. */
export function normaliseCart(cart: Partial<Cart> | undefined | null): Cart {
  const items = Array.isArray(cart?.items) ? cart!.items : [];
  const fixed = items.map((i) => ({ ...i, lineTotal: i.lineTotal ?? i.unitPrice * i.quantity }));
  return {
    items: fixed,
    itemCount: cart?.itemCount ?? fixed.reduce((a, i) => a + i.quantity, 0),
    total: cart?.total ?? fixed.reduce((a, i) => a + i.lineTotal, 0),
    currency: cart?.currency ?? "INR",
  };
}

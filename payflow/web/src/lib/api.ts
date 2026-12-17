// Small typed client for the PayFlow gateway. All calls are same-origin (/api/* is rewritten
// to the gateway by next.config.ts), carry the pf_session cookie and the CSRF header.

export const CSRF_HEADER = "X-Requested-With";
export const CSRF_VALUE = "payflow-web";

export interface ProblemDetails {
  type?: string;
  title?: string;
  status?: number;
  code?: string;
  detail?: string;
  request_id?: string;
}

export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly detail: string;
  readonly title: string;
  readonly requestId?: string;

  constructor(status: number, code: string, detail: string, title?: string, requestId?: string) {
    super(detail);
    this.name = "ApiError";
    this.status = status;
    this.code = code;
    this.detail = detail;
    this.title = title ?? defaultTitle(status);
    this.requestId = requestId;
  }

  get isNetwork() {
    return this.code === "network_error";
  }
}

function defaultTitle(status: number): string {
  if (status === 0) return "Network error";
  if (status === 400) return "Bad Request";
  if (status === 401) return "Unauthorized";
  if (status === 403) return "Forbidden";
  if (status === 404) return "Not Found";
  if (status === 409) return "Conflict";
  if (status === 422) return "Unprocessable Content";
  if (status === 429) return "Too Many Requests";
  if (status >= 500) return "Service unavailable";
  return "Error";
}

const FALLBACK_CODE: Record<number, string> = {
  400: "validation_error",
  401: "unauthorized",
  403: "forbidden",
  404: "not_found",
  409: "conflict",
  422: "validation_error",
  429: "rate_limited",
};

const FALLBACK_DETAIL: Record<string, string> = {
  validation_error: "Some of the details you entered are not valid.",
  unauthorized: "Your session has ended. Sign in again to continue.",
  forbidden: "You don't have access to this.",
  not_found: "We couldn't find what you were looking for.",
  conflict: "This action conflicts with the current state. Refresh and try again.",
  rate_limited: "Too many requests. Wait a moment and try again.",
  service_unavailable: "PayFlow is temporarily unavailable. Try again in a moment.",
  internal_error: "Something went wrong on our side. Try again in a moment.",
};

/** Turn any non-2xx response into an ApiError, reading RFC 9457 problem+json when present. */
export async function parseApiError(res: Response): Promise<ApiError> {
  let problem: ProblemDetails | null = null;
  try {
    const text = await res.text();
    if (text) {
      const parsed: unknown = JSON.parse(text);
      if (parsed && typeof parsed === "object") problem = parsed as ProblemDetails;
    }
  } catch {
    problem = null; // HTML or plain-text body (e.g. the dev proxy when the gateway is down)
  }
  const status = res.status;
  const code =
    (typeof problem?.code === "string" && problem.code) ||
    FALLBACK_CODE[status] ||
    (status >= 500 ? (status === 500 ? "internal_error" : "service_unavailable") : "error");
  // When the gateway itself is unreachable the Next.js rewrite answers 500 with no problem body.
  const effectiveCode = status >= 500 && !problem ? "service_unavailable" : code;
  const detail =
    (typeof problem?.detail === "string" && problem.detail) ||
    FALLBACK_DETAIL[effectiveCode] ||
    `Request failed (${status}).`;
  return new ApiError(status, effectiveCode, detail, problem?.title, problem?.request_id);
}

export function toApiError(err: unknown): ApiError {
  if (err instanceof ApiError) return err;
  return new ApiError(0, "network_error", "Can't reach PayFlow. Check your connection and that the gateway is running.");
}

type QueryValue = string | number | boolean | null | undefined;

/** Build a query string, dropping empty values. */
export function qs(params: Record<string, QueryValue>): string {
  const sp = new URLSearchParams();
  for (const [k, v] of Object.entries(params)) {
    if (v === undefined || v === null || v === "") continue;
    sp.set(k, String(v));
  }
  const s = sp.toString();
  return s ? `?${s}` : "";
}

export interface RequestOptions {
  method?: "GET" | "POST" | "PATCH" | "PUT" | "DELETE";
  body?: unknown;
  signal?: AbortSignal;
  headers?: Record<string, string>;
}

export async function api<T>(path: string, opts: RequestOptions = {}): Promise<T> {
  const headers: Record<string, string> = {
    Accept: "application/json",
    [CSRF_HEADER]: CSRF_VALUE,
    ...opts.headers,
  };
  let body: string | undefined;
  if (opts.body !== undefined) {
    headers["Content-Type"] = "application/json";
    body = JSON.stringify(opts.body);
  }
  let res: Response;
  try {
    res = await fetch(path, {
      method: opts.method ?? "GET",
      credentials: "include",
      cache: "no-store",
      headers,
      body,
      signal: opts.signal,
    });
  } catch (e) {
    if (e instanceof DOMException && e.name === "AbortError") throw e;
    throw toApiError(e);
  }
  if (!res.ok) throw await parseApiError(res);
  if (res.status === 204) return undefined as T;
  const text = await res.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

export const apiPost = <T>(path: string, body?: unknown) => api<T>(path, { method: "POST", body: body ?? {} });
export const apiPatch = <T>(path: string, body: unknown) => api<T>(path, { method: "PATCH", body });
export const apiDelete = <T = void>(path: string) => api<T>(path, { method: "DELETE" });

/** Only allow same-site relative paths for post-login redirects (no open redirects). */
export function safeNextPath(next: string | null | undefined, area: "/dashboard" | "/admin"): string {
  if (!next || !next.startsWith("/") || next.startsWith("//") || next.includes("\\")) return area;
  if (next !== area && !next.startsWith(`${area}/`) && !next.startsWith(`${area}?`)) return area;
  return next;
}

/** Only follow http(s) URLs we receive from the API (never javascript: or data:). */
export function safeHttpUrl(url: string | null | undefined): string | null {
  if (!url) return null;
  try {
    const u = new URL(url);
    return u.protocol === "http:" || u.protocol === "https:" ? u.toString() : null;
  } catch {
    return null;
  }
}

/** "https://shop.example.com/some/path" → "https://shop.example.com"; null if not an http(s) origin. */
export function toOrigin(input: string): string | null {
  try {
    const u = new URL(input.trim());
    if (u.protocol !== "http:" && u.protocol !== "https:") return null;
    return u.origin;
  } catch {
    return null;
  }
}

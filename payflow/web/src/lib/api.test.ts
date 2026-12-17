import { afterEach, describe, expect, it, vi } from "vitest";
import { api, ApiError, parseApiError, qs, safeHttpUrl, safeNextPath, toApiError } from "./api";

function problem(status: number, body: unknown, type = "application/problem+json") {
  return new Response(typeof body === "string" ? body : JSON.stringify(body), { status, headers: { "Content-Type": type } });
}

describe("parseApiError", () => {
  it("reads RFC 9457 problem+json bodies", async () => {
    const err = await parseApiError(
      problem(422, {
        type: "about:blank",
        title: "Unprocessable Content",
        status: 422,
        code: "idempotency_key_reuse",
        detail: "Idempotency-Key was already used with a different request body",
        request_id: "req-1",
      }),
    );
    expect(err).toBeInstanceOf(ApiError);
    expect(err.status).toBe(422);
    expect(err.code).toBe("idempotency_key_reuse");
    expect(err.detail).toBe("Idempotency-Key was already used with a different request body");
    expect(err.requestId).toBe("req-1");
    expect(err.title).toBe("Unprocessable Content");
  });

  it("falls back to a code from the status when the body has none", async () => {
    const err = await parseApiError(problem(429, { status: 429 }));
    expect(err.code).toBe("rate_limited");
    expect(err.detail).toMatch(/too many requests/i);
  });

  it("treats a non-JSON 500 (gateway down behind the rewrite) as service_unavailable", async () => {
    const err = await parseApiError(new Response("Internal Server Error", { status: 500 }));
    expect(err.code).toBe("service_unavailable");
    expect(err.status).toBe(500);
  });

  it("wraps network failures", () => {
    const err = toApiError(new TypeError("fetch failed"));
    expect(err.code).toBe("network_error");
    expect(err.isNetwork).toBe(true);
  });
});

describe("api()", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("sends same-origin requests with credentials and the CSRF header", async () => {
    const fetchMock = vi.fn().mockResolvedValue(new Response(JSON.stringify({ ok: 1 }), { status: 200 }));
    vi.stubGlobal("fetch", fetchMock);
    const data = await api<{ ok: number }>("/api/v1/payments", { method: "POST", body: { amount: 100 } });
    expect(data).toEqual({ ok: 1 });
    const [url, init] = fetchMock.mock.calls[0];
    expect(url).toBe("/api/v1/payments");
    expect(init.credentials).toBe("include");
    expect(init.headers["X-Requested-With"]).toBe("payflow-web");
    expect(init.headers["Content-Type"]).toBe("application/json");
    expect(init.body).toBe('{"amount":100}');
  });

  it("returns undefined for 204 and throws ApiError for problems", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValueOnce(new Response(null, { status: 204 })));
    await expect(api("/api/v1/webhook-endpoints/x", { method: "DELETE" })).resolves.toBeUndefined();

    vi.stubGlobal("fetch", vi.fn().mockResolvedValueOnce(problem(403, { code: "merchant_not_active", detail: "Merchant is suspended" })));
    await expect(api("/api/v1/api-keys")).rejects.toMatchObject({ status: 403, code: "merchant_not_active", detail: "Merchant is suspended" });
  });

  it("turns fetch rejections into network errors", async () => {
    vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new TypeError("Failed to fetch")));
    await expect(api("/api/v1/balance")).rejects.toMatchObject({ code: "network_error" });
  });
});

describe("helpers", () => {
  it("qs drops empty values", () => {
    expect(qs({ status: "", q: "PAY-1", page: 0, x: undefined, y: null })).toBe("?q=PAY-1&page=0");
    expect(qs({})).toBe("");
  });

  it("safeNextPath blocks open redirects and cross-area redirects", () => {
    expect(safeNextPath("/dashboard/payments", "/dashboard")).toBe("/dashboard/payments");
    expect(safeNextPath("//evil.example", "/dashboard")).toBe("/dashboard");
    expect(safeNextPath("https://evil.example", "/dashboard")).toBe("/dashboard");
    expect(safeNextPath("/\\evil.example", "/dashboard")).toBe("/dashboard");
    expect(safeNextPath("/admin", "/dashboard")).toBe("/dashboard");
    expect(safeNextPath(null, "/admin")).toBe("/admin");
  });

  it("safeHttpUrl only allows http(s)", () => {
    expect(safeHttpUrl("http://localhost:3000/orders/1/result?payment_id=PAY-1")).toBe("http://localhost:3000/orders/1/result?payment_id=PAY-1");
    expect(safeHttpUrl("javascript:alert(1)")).toBeNull();
    expect(safeHttpUrl("data:text/html,hi")).toBeNull();
    expect(safeHttpUrl("")).toBeNull();
  });
});

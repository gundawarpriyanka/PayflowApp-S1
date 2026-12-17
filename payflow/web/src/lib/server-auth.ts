import { cookies } from "next/headers";
import type { Me } from "./types";

export const SESSION_COOKIE = "pf_session";

export function gatewayUrl(): string {
  return (process.env.PAYFLOW_GATEWAY_URL ?? "http://localhost:8100").replace(/\/+$/, "");
}

export type SessionResult =
  | { kind: "ok"; me: Me }
  | { kind: "unauthenticated" }
  | { kind: "unavailable"; message: string };

/** Server-side session check: forwards the pf_session cookie to the gateway's /auth/me. */
export async function getSession(): Promise<SessionResult> {
  const jar = await cookies();
  const token = jar.get(SESSION_COOKIE)?.value;
  if (!token) return { kind: "unauthenticated" };

  let res: Response;
  try {
    res = await fetch(`${gatewayUrl()}/api/v1/auth/me`, {
      headers: {
        Cookie: `${SESSION_COOKIE}=${token}`,
        Accept: "application/json",
        "X-Requested-With": "payflow-web",
      },
      cache: "no-store",
      signal: AbortSignal.timeout(5000),
    });
  } catch {
    return { kind: "unavailable", message: "The PayFlow gateway is not reachable right now." };
  }
  if (res.status === 401 || res.status === 403) return { kind: "unauthenticated" };
  if (!res.ok) return { kind: "unavailable", message: `The PayFlow gateway answered ${res.status}.` };
  try {
    const me = (await res.json()) as Me;
    if (!me?.user?.role) return { kind: "unauthenticated" };
    return { kind: "ok", me };
  } catch {
    return { kind: "unavailable", message: "The PayFlow gateway sent an unexpected response." };
  }
}

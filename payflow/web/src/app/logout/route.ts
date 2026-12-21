import { NextResponse, type NextRequest } from "next/server";
import { gatewayUrl, SESSION_COOKIE } from "@/lib/server-auth";

// Sign out: tell the gateway (best effort) and always clear the HttpOnly session cookie here,
// so signing out works even when the backend is down.
export async function POST(request: NextRequest) {
  const origin = request.headers.get("origin");
  if (origin && origin !== request.nextUrl.origin) {
    return new NextResponse("Cross-site sign-out rejected", { status: 403 });
  }
  const token = request.cookies.get(SESSION_COOKIE)?.value;
  if (token) {
    try {
      await fetch(`${gatewayUrl()}/api/v1/auth/logout`, {
        method: "POST",
        headers: { Cookie: `${SESSION_COOKIE}=${token}`, "X-Requested-With": "payflow-web" },
        cache: "no-store",
        signal: AbortSignal.timeout(3000),
      });
    } catch {
      // gateway unreachable – the local cookie is still cleared below
    }
  }
  const res = NextResponse.redirect(new URL("/login", request.url), 303);
  res.cookies.set(SESSION_COOKIE, "", { path: "/", httpOnly: true, sameSite: "lax", maxAge: 0 });
  return res;
}

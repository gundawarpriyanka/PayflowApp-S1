import { NextResponse } from "next/server";
import type { NextRequest } from "next/server";

// Cheap first gate only: if there is no session cookie at all, go to /login.
// The real check (valid JWT + correct role) happens server-side in the dashboard/admin layouts.
export function proxy(request: NextRequest) {
  if (!request.cookies.has("pf_session")) {
    const url = request.nextUrl.clone();
    url.pathname = "/login";
    url.search = "";
    url.searchParams.set("next", request.nextUrl.pathname + request.nextUrl.search);
    return NextResponse.redirect(url);
  }
  return NextResponse.next();
}

export const config = {
  matcher: ["/dashboard/:path*", "/admin/:path*"],
};

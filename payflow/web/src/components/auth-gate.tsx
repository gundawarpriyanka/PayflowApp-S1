import Link from "next/link";
import { redirect } from "next/navigation";
import { WifiOff } from "lucide-react";
import { getSession } from "@/lib/server-auth";
import { AppShell } from "./app-shell";
import { LogoMark } from "./logo";
import { Skeleton } from "./ui/primitives";

/**
 * Server-side gate for /dashboard and /admin: validates the pf_session cookie with the gateway
 * (GET /api/v1/auth/me) and checks the role before rendering anything.
 */
export async function AuthGate({ area, children }: { area: "merchant" | "admin"; children: React.ReactNode }) {
  const session = await getSession();
  const home = area === "admin" ? "/admin" : "/dashboard";
  if (session.kind === "unauthenticated") redirect(`/login?next=${encodeURIComponent(home)}`);
  if (session.kind === "unavailable") return <ServiceUnavailable message={session.message} retryHref={home} />;

  const role = session.me.user.role;
  if (area === "admin" && role !== "ADMIN") redirect(role === "MERCHANT" ? "/dashboard" : "/login");
  if (area === "merchant" && role !== "MERCHANT") redirect(role === "ADMIN" ? "/admin" : "/login");

  return (
    <AppShell area={area} me={session.me}>
      {children}
    </AppShell>
  );
}

export function ShellSkeleton() {
  return (
    <div className="min-h-screen bg-canvas">
      <aside className="fixed inset-y-0 left-0 hidden w-60 border-r border-slate-200 bg-white p-5 lg:block">
        <div className="flex items-center gap-2">
          <LogoMark />
          <span className="text-[17px] font-semibold text-ink">PayFlow</span>
        </div>
        <div className="mt-8 space-y-3">
          {Array.from({ length: 6 }).map((_, i) => (
            <Skeleton key={i} className="h-5 w-32" />
          ))}
        </div>
      </aside>
      <div className="lg:pl-60">
        <div className="h-16 border-b border-slate-200 bg-white" />
        <div className="mx-auto max-w-7xl space-y-4 px-4 py-8 sm:px-6 lg:px-8">
          <Skeleton className="h-8 w-56" />
          <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
            {Array.from({ length: 4 }).map((_, i) => (
              <Skeleton key={i} className="h-24" />
            ))}
          </div>
          <Skeleton className="h-72" />
        </div>
      </div>
    </div>
  );
}

function ServiceUnavailable({ message, retryHref }: { message: string; retryHref: string }) {
  return (
    <div className="flex min-h-screen items-center justify-center bg-canvas px-4">
      <div className="w-full max-w-md rounded-2xl border border-slate-200 bg-white p-8 text-center shadow-card">
        <div className="mx-auto mb-4 flex size-12 items-center justify-center rounded-full bg-rose-50 text-rose-600">
          <WifiOff className="size-6" />
        </div>
        <h1 className="text-lg font-semibold text-ink">We can&apos;t reach PayFlow right now</h1>
        <p className="mt-2 text-sm text-slate-500">{message} Your session is still saved – try again in a moment.</p>
        <div className="mt-6 flex justify-center gap-2">
          <a href={retryHref} className="inline-flex h-9 items-center rounded-lg bg-brand-500 px-4 text-sm font-medium text-white hover:bg-brand-600">
            Try again
          </a>
          <Link href="/" className="inline-flex h-9 items-center rounded-lg border border-slate-300 px-4 text-sm font-medium text-slate-700 hover:bg-slate-50">
            Go to homepage
          </Link>
        </div>
      </div>
    </div>
  );
}

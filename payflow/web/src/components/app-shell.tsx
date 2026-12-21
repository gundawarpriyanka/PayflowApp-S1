"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { createContext, useContext, useState } from "react";
import clsx from "clsx";
import {
  AlertTriangle,
  ArrowLeftRight,
  BookOpen,
  Code,
  CreditCard,
  Landmark,
  LayoutDashboard,
  LogOut,
  Menu,
  ScrollText,
  Settings,
  ShieldCheck,
  Store,
  Wallet,
  X,
} from "lucide-react";
import type { Me } from "@/lib/types";
import { Logo } from "./logo";

type Area = "merchant" | "admin";

interface NavItem {
  href: string;
  label: string;
  icon: React.ComponentType<{ className?: string }>;
  exact?: boolean;
}

const NAV: Record<Area, NavItem[]> = {
  merchant: [
    { href: "/dashboard", label: "Home", icon: LayoutDashboard, exact: true },
    { href: "/dashboard/payments", label: "Payments", icon: CreditCard },
    { href: "/dashboard/transactions", label: "Transactions", icon: ArrowLeftRight },
    { href: "/dashboard/balance", label: "Balance", icon: Wallet },
    { href: "/dashboard/developers", label: "Developers", icon: Code },
    { href: "/dashboard/settings", label: "Settings", icon: Settings },
  ],
  admin: [
    { href: "/admin", label: "Overview", icon: LayoutDashboard, exact: true },
    { href: "/admin/merchants", label: "Merchants", icon: Store },
    { href: "/admin/payments", label: "Payments", icon: CreditCard },
    { href: "/admin/fraud", label: "Fraud review", icon: ShieldCheck },
    { href: "/admin/ledger", label: "Ledger", icon: Landmark },
    { href: "/admin/audit-logs", label: "Audit logs", icon: ScrollText },
  ],
};

const SessionContext = createContext<Me | null>(null);

export function useSession(): Me {
  const me = useContext(SessionContext);
  if (!me) throw new Error("useSession must be used inside <AppShell>");
  return me;
}

/** True when a merchant may perform write actions (suspended/pending merchants are read-only). */
export function useCanWrite(): boolean {
  const me = useContext(SessionContext);
  return !me?.merchant || me.merchant.status === "ACTIVE";
}

function isActive(pathname: string, item: NavItem) {
  return item.exact ? pathname === item.href : pathname === item.href || pathname.startsWith(`${item.href}/`);
}

export function AppShell({ area, me, children }: { area: Area; me: Me; children: React.ReactNode }) {
  const pathname = usePathname();
  const [openPath, setOpenPath] = useState<string | null>(null);
  const mobileOpen = openPath === pathname; // closes automatically on navigation
  const items = NAV[area];
  const displayName = area === "admin" ? "PayFlow Admin" : me.merchant?.business_name ?? me.user.name;

  const sidebar = (
    <nav className="flex h-full flex-col" aria-label="Main">
      <div className="flex h-16 items-center px-5">
        <Logo href={area === "admin" ? "/admin" : "/dashboard"} suffix={area === "admin" ? "Admin" : undefined} />
      </div>
      <ul className="flex-1 space-y-0.5 px-3 py-2">
        {items.map((item) => {
          const active = isActive(pathname, item);
          return (
            <li key={item.href}>
              <Link
                href={item.href}
                aria-current={active ? "page" : undefined}
                className={clsx(
                  "flex items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium transition-colors",
                  active ? "bg-brand-50 text-brand-700" : "text-slate-600 hover:bg-slate-100 hover:text-ink",
                )}
              >
                <item.icon className={clsx("size-4", active ? "text-brand-600" : "text-slate-400")} />
                {item.label}
              </Link>
            </li>
          );
        })}
      </ul>
      <div className="border-t border-slate-200 p-3">
        <Link
          href="/docs"
          className="flex items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium text-slate-600 hover:bg-slate-100 hover:text-ink"
        >
          <BookOpen className="size-4 text-slate-400" /> Docs
        </Link>
        {me.merchant && (
          <div className="mt-2 rounded-lg bg-amber-50 px-3 py-2 text-xs text-amber-800 ring-1 ring-amber-200 ring-inset">
            <span className="font-semibold">Test mode.</span> No real money moves.
          </div>
        )}
      </div>
    </nav>
  );

  return (
    <SessionContext.Provider value={me}>
      <div className="min-h-screen bg-canvas">
        {/* Desktop sidebar */}
        <aside className="fixed inset-y-0 left-0 z-30 hidden w-60 border-r border-slate-200 bg-white lg:block">{sidebar}</aside>

        {/* Mobile drawer */}
        {mobileOpen && (
          <div className="fixed inset-0 z-40 lg:hidden">
            <div className="absolute inset-0 animate-fade-in bg-ink/40" onClick={() => setOpenPath(null)} aria-hidden />
            <aside className="relative h-full w-64 animate-slide-in bg-white shadow-pop">
              <button
                type="button"
                className="absolute top-4 right-3 rounded-md p-1.5 text-slate-500 hover:bg-slate-100"
                onClick={() => setOpenPath(null)}
                aria-label="Close menu"
              >
                <X className="size-5" />
              </button>
              {sidebar}
            </aside>
          </div>
        )}

        <div className="lg:pl-60">
          <header className="sticky top-0 z-20 flex h-16 items-center gap-3 border-b border-slate-200 bg-white/85 px-4 backdrop-blur sm:px-6">
            <button
              type="button"
              className="-ml-1 rounded-md p-2 text-slate-600 hover:bg-slate-100 lg:hidden"
              onClick={() => setOpenPath(pathname)}
              aria-label="Open menu"
            >
              <Menu className="size-5" />
            </button>
            <div className="min-w-0 flex-1">
              <p className="truncate text-sm font-semibold text-ink">{displayName}</p>
              <p className="truncate text-xs text-slate-500">
                {me.merchant ? <span className="font-mono">{me.merchant.merchant_id}</span> : me.user.email}
              </p>
            </div>
            <div className="hidden text-right sm:block">
              <p className="text-sm font-medium text-slate-700">{me.user.name}</p>
              <p className="text-xs text-slate-500">{me.user.email}</p>
            </div>
            <div
              className="flex size-9 shrink-0 items-center justify-center rounded-full bg-brand-100 text-sm font-semibold text-brand-700"
              aria-hidden
            >
              {(me.user.name || me.user.email || "?").charAt(0).toUpperCase()}
            </div>
            <form action="/logout" method="post">
              <button
                type="submit"
                className="inline-flex items-center gap-1.5 rounded-lg px-2.5 py-2 text-sm font-medium text-slate-600 hover:bg-slate-100 hover:text-ink"
              >
                <LogOut className="size-4" />
                <span className="hidden sm:inline">Sign out</span>
              </button>
            </form>
          </header>

          {me.merchant?.status === "SUSPENDED" && (
            <div className="flex items-start gap-3 border-b border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-800 sm:px-6">
              <AlertTriangle className="mt-0.5 size-4 shrink-0" />
              <p>
                <span className="font-semibold">Your account is suspended.</span> You can view your data, but API keys are
                disabled and new payments, payouts and key changes are blocked. Contact PayFlow support to restore access.
              </p>
            </div>
          )}
          {me.merchant && me.merchant.status !== "ACTIVE" && me.merchant.status !== "SUSPENDED" && (
            <div className="flex items-start gap-3 border-b border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900 sm:px-6">
              <AlertTriangle className="mt-0.5 size-4 shrink-0" />
              <p>
                <span className="font-semibold">Verify your email to activate your account.</span> Use the verification
                link we sent to {me.merchant.email}. Until then you can explore the dashboard, but you can&apos;t create keys or
                accept payments.
              </p>
            </div>
          )}

          <main className="mx-auto w-full max-w-7xl px-4 py-6 sm:px-6 lg:px-8 lg:py-8">{children}</main>
        </div>
      </div>
    </SessionContext.Provider>
  );
}

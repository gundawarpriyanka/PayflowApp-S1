"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { LogOut, Menu, Package, Search, ShoppingBag, User, UserRound, X } from "lucide-react";
import { useAuth } from "./providers/auth-provider";
import { useCart } from "./providers/cart-provider";

const NAV = [
  { href: "/phones", label: "Phones" },
  { href: "/phones?series=Galaxy%20S", label: "Galaxy S" },
  { href: "/phones?series=Galaxy%20Z", label: "Galaxy Z" },
];

export function Logo() {
  return (
    <Link href="/" className="flex items-center gap-2 rounded-lg" aria-label="GalaxyHub home">
      <svg viewBox="0 0 32 32" className="size-7" aria-hidden>
        <circle cx="16" cy="16" r="15" fill="#1428A0" />
        <ellipse cx="16" cy="16" rx="12" ry="4.5" fill="none" stroke="#fff" strokeOpacity=".55" strokeWidth="1.4" transform="rotate(-24 16 16)" />
        <circle cx="16" cy="16" r="4.2" fill="#fff" />
      </svg>
      <span className="text-[1.2rem] font-semibold tracking-[-0.03em] text-ink">GalaxyHub</span>
    </Link>
  );
}

function SearchBox({ onDone, autoFocus }: { onDone?: () => void; autoFocus?: boolean }) {
  const router = useRouter();
  const [q, setQ] = useState("");
  return (
    <form
      role="search"
      onSubmit={(e) => {
        e.preventDefault();
        const term = q.trim();
        router.push(term ? `/phones?q=${encodeURIComponent(term)}` : "/phones");
        onDone?.();
      }}
      className="relative w-full"
    >
      <Search className="pointer-events-none absolute left-3.5 top-1/2 size-4 -translate-y-1/2 text-ink-faint" aria-hidden />
      <input
        type="search"
        value={q}
        onChange={(e) => setQ(e.target.value)}
        placeholder="Search phones"
        aria-label="Search phones"
        autoFocus={autoFocus}
        className="h-10 w-full rounded-full border border-transparent bg-mist pl-10 pr-4 text-sm text-ink placeholder:text-ink-faint transition focus:border-accent focus:bg-white focus:outline-none focus:ring-4 focus:ring-accent-soft"
      />
    </form>
  );
}

function AccountMenu() {
  const { user, status, logout } = useAuth();
  const [open, setOpen] = useState(false);
  const ref = useRef<HTMLDivElement>(null);
  const router = useRouter();

  useEffect(() => {
    if (!open) return;
    const onDown = (e: MouseEvent) => {
      if (ref.current && !ref.current.contains(e.target as Node)) setOpen(false);
    };
    const onKey = (e: KeyboardEvent) => e.key === "Escape" && setOpen(false);
    document.addEventListener("mousedown", onDown);
    document.addEventListener("keydown", onKey);
    return () => {
      document.removeEventListener("mousedown", onDown);
      document.removeEventListener("keydown", onKey);
    };
  }, [open]);

  if (status !== "authenticated") {
    return (
      <Link
        href="/login"
        className="flex h-10 items-center gap-2 rounded-full px-3 text-sm font-medium text-ink hover:bg-mist"
      >
        <UserRound className="size-5" aria-hidden />
        <span className="hidden sm:inline">Sign in</span>
      </Link>
    );
  }

  const first = user?.name?.split(" ")[0] ?? "Account";
  const item = "flex w-full items-center gap-3 rounded-xl px-3 py-2.5 text-sm text-ink hover:bg-mist";

  return (
    <div className="relative" ref={ref}>
      <button
        type="button"
        onClick={() => setOpen((o) => !o)}
        aria-expanded={open}
        aria-haspopup="menu"
        className="flex h-10 items-center gap-2 rounded-full pl-1 pr-3 text-sm font-medium hover:bg-mist"
      >
        <span className="flex size-8 items-center justify-center rounded-full bg-accent text-xs font-semibold text-white">
          {first.charAt(0).toUpperCase()}
        </span>
        <span className="hidden max-w-28 truncate sm:inline">{first}</span>
      </button>
      {open && (
        <div
          role="menu"
          className="fade-in absolute right-0 top-12 w-60 rounded-2xl border border-line bg-white p-2 shadow-[0_16px_48px_-16px_rgba(20,22,27,0.25)]"
        >
          <div className="px-3 pb-2 pt-1.5">
            <p className="truncate text-sm font-semibold">{user?.name}</p>
            <p className="truncate text-xs text-ink-soft">{user?.email}</p>
          </div>
          <div className="my-1 h-px bg-line" />
          <Link role="menuitem" href="/orders" className={item} onClick={() => setOpen(false)}>
            <Package className="size-4 text-ink-soft" aria-hidden /> Orders
          </Link>
          <Link role="menuitem" href="/account" className={item} onClick={() => setOpen(false)}>
            <User className="size-4 text-ink-soft" aria-hidden /> Account
          </Link>
          <button
            role="menuitem"
            type="button"
            className={item}
            onClick={async () => {
              setOpen(false);
              await logout().catch(() => undefined);
              router.push("/");
            }}
          >
            <LogOut className="size-4 text-ink-soft" aria-hidden /> Sign out
          </button>
        </div>
      )}
    </div>
  );
}

function CartButton() {
  const { cart, setDrawerOpen } = useCart();
  const count = cart.itemCount;
  return (
    <button
      type="button"
      onClick={() => setDrawerOpen(true)}
      className="relative flex size-10 items-center justify-center rounded-full hover:bg-mist"
      aria-label={`Open cart, ${count} item${count === 1 ? "" : "s"}`}
    >
      <ShoppingBag className="size-5" aria-hidden />
      {count > 0 && (
        <span
          key={count}
          className="pop absolute -right-0.5 -top-0.5 flex h-5 min-w-5 items-center justify-center rounded-full bg-accent px-1 text-[11px] font-semibold text-white ring-2 ring-white"
        >
          {count > 99 ? "99+" : count}
        </span>
      )}
    </button>
  );
}

export function SiteHeader() {
  const [mobileOpen, setMobileOpen] = useState(false);

  return (
    <header className="sticky top-0 z-40 border-b border-line/80 bg-white/85 backdrop-blur-xl">
      <div className="container-page flex h-16 items-center gap-4">
        <button
          type="button"
          className="-ml-2 flex size-10 items-center justify-center rounded-full hover:bg-mist md:hidden"
          onClick={() => setMobileOpen((o) => !o)}
          aria-label={mobileOpen ? "Close menu" : "Open menu"}
          aria-expanded={mobileOpen}
        >
          {mobileOpen ? <X className="size-5" /> : <Menu className="size-5" />}
        </button>
        <Logo />
        <nav aria-label="Main" className="ml-6 hidden items-center gap-1 md:flex">
          {NAV.map((n) => (
            <Link
              key={n.label}
              href={n.href}
              className="rounded-full px-3.5 py-2 text-sm font-medium text-ink-soft transition hover:bg-mist hover:text-ink"
            >
              {n.label}
            </Link>
          ))}
        </nav>
        <div className="ml-auto hidden w-full max-w-xs lg:block">
          <SearchBox />
        </div>
        <div className="ml-auto flex items-center gap-1 lg:ml-2">
          <AccountMenu />
          <CartButton />
        </div>
      </div>
      {mobileOpen && (
        <div className="fade-in border-t border-line bg-white md:hidden">
          <div className="container-page space-y-1 py-4">
            <div className="pb-3">
              <SearchBox onDone={() => setMobileOpen(false)} />
            </div>
            {NAV.map((n) => (
              <Link
                key={n.label}
                href={n.href}
                onClick={() => setMobileOpen(false)}
                className="block rounded-xl px-3 py-3 text-base font-medium hover:bg-mist"
              >
                {n.label}
              </Link>
            ))}
          </div>
        </div>
      )}
      <div className="hidden border-t border-line/60 md:block lg:hidden">
        <div className="container-page py-2.5">
          <SearchBox />
        </div>
      </div>
    </header>
  );
}

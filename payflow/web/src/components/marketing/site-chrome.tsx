import Link from "next/link";
import { Logo } from "../logo";
import { buttonClass } from "../ui/primitives";

export function SiteHeader({ onBrand = false }: { onBrand?: boolean }) {
  const link = onBrand ? "text-white/85 hover:text-white" : "text-slate-600 hover:text-ink";
  return (
    <header className="relative z-20">
      <div className="mx-auto flex h-16 max-w-6xl items-center justify-between px-5 sm:px-8">
        <Logo light={onBrand} />
        <nav className="flex items-center gap-1 sm:gap-2" aria-label="Site">
          <Link href="/docs" className={`hidden rounded-lg px-3 py-2 text-sm font-medium sm:inline-flex ${link}`}>
            Docs
          </Link>
          <Link href="/login" className={`rounded-lg px-3 py-2 text-sm font-medium ${link}`}>
            Sign in
          </Link>
          <Link
            href="/register"
            className={onBrand ? "inline-flex h-8 items-center rounded-full bg-white/20 px-4 text-sm font-medium text-white ring-1 ring-white/30 hover:bg-white/30" : buttonClass("primary", "sm", "rounded-full px-4")}
          >
            Start now
          </Link>
        </nav>
      </div>
    </header>
  );
}

export function SiteFooter() {
  return (
    <footer className="border-t border-slate-200 bg-white">
      <div className="mx-auto flex max-w-6xl flex-col gap-4 px-5 py-8 text-sm text-slate-500 sm:flex-row sm:items-center sm:justify-between sm:px-8">
        <Logo />
        <p>A teaching project. Test mode only – no real money moves.</p>
        <nav className="flex gap-4" aria-label="Footer">
          <Link href="/docs" className="hover:text-ink">Docs</Link>
          <Link href="/login" className="hover:text-ink">Sign in</Link>
          <Link href="/register" className="hover:text-ink">Create account</Link>
        </nav>
      </div>
    </footer>
  );
}

/** Centered card layout used by register / login / verify-email. */
export function AuthFrame({ children, wide }: { children: React.ReactNode; wide?: boolean }) {
  return (
    <div className="relative min-h-screen overflow-hidden bg-canvas">
      <div
        className="pointer-events-none absolute inset-x-0 -top-40 h-[420px] -skew-y-6 bg-gradient-to-r from-brand-500 via-[#7a73ff] to-[#4fb3ff] opacity-90"
        aria-hidden
      />
      <div className="relative mx-auto flex min-h-screen flex-col items-center px-4 py-10">
        <div className="mb-8 rounded-full bg-white/95 px-4 py-2 shadow-card">
          <Logo />
        </div>
        <div className={wide ? "w-full max-w-2xl" : "w-full max-w-md"}>{children}</div>
      </div>
    </div>
  );
}

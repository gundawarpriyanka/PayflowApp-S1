import Link from "next/link";
import clsx from "clsx";

export function LogoMark({ className }: { className?: string }) {
  return (
    <svg viewBox="0 0 32 32" className={clsx("size-7", className)} aria-hidden>
      <rect width="32" height="32" rx="8" fill="#635bff" />
      <path d="M10 22V10h7a4.5 4.5 0 0 1 0 9h-3.2" fill="none" stroke="#fff" strokeWidth="2.6" strokeLinecap="round" strokeLinejoin="round" />
      <circle cx="21.5" cy="22" r="1.9" fill="#a5f3fc" />
    </svg>
  );
}

export function Logo({ href = "/", className, suffix, light }: { href?: string; className?: string; suffix?: string; light?: boolean }) {
  return (
    <Link href={href} className={clsx("inline-flex items-center gap-2", className)} aria-label="PayFlow home">
      <LogoMark />
      <span className={clsx("text-[17px] font-semibold tracking-tight", light ? "text-white" : "text-ink")}>PayFlow</span>
      {suffix && <span className="rounded-md bg-slate-100 px-1.5 py-0.5 text-xs font-medium text-slate-600">{suffix}</span>}
    </Link>
  );
}

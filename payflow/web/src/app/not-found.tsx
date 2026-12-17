import Link from "next/link";
import { AuthFrame } from "@/components/marketing/site-chrome";
import { buttonClass } from "@/components/ui/primitives";

export default function NotFound() {
  return (
    <AuthFrame>
      <div className="rounded-2xl bg-white p-8 text-center shadow-pop ring-1 ring-slate-200/60">
        <p className="text-5xl font-bold text-brand-500 tabular">404</p>
        <h1 className="mt-3 text-xl font-semibold text-ink">This page doesn&apos;t exist</h1>
        <p className="mt-1 text-sm text-slate-500">Check the address, or head back to somewhere familiar.</p>
        <div className="mt-6 flex justify-center gap-2">
          <Link href="/" className={buttonClass("secondary")}>Homepage</Link>
          <Link href="/dashboard" className={buttonClass("primary")}>Dashboard</Link>
        </div>
      </div>
    </AuthFrame>
  );
}

import Link from "next/link";

export default function NotFound() {
  return (
    <div className="container-page flex flex-col items-center pt-24 text-center">
      <p className="text-sm font-medium text-accent">404</p>
      <h1 className="mt-3 text-4xl font-semibold tracking-tight">This page doesn&apos;t exist</h1>
      <p className="mt-3 max-w-md text-ink-soft">The link may be out of date. Everything we sell is on the phones page.</p>
      <div className="mt-8 flex gap-3">
        <Link href="/phones" className="btn btn-primary">Browse phones</Link>
        <Link href="/" className="btn btn-outline">Go home</Link>
      </div>
    </div>
  );
}

import Link from "next/link";

export function SiteFooter() {
  return (
    <footer className="mt-24 border-t border-line bg-mist/50">
      <div className="container-page grid gap-10 py-14 sm:grid-cols-[1.4fr_1fr_1fr]">
        <div className="max-w-sm">
          <p className="text-lg font-semibold tracking-tight">GalaxyHub</p>
          <p className="mt-3 text-sm leading-relaxed text-ink-soft">
            A demo store built for a classroom DevSecOps project. Products, prices and stock are illustrative,
            no real orders are shipped, and payments run through the PayFlow test environment.
          </p>
        </div>
        <div>
          <p className="text-sm font-semibold">Shop</p>
          <ul className="mt-3 space-y-2 text-sm text-ink-soft">
            <li><Link className="hover:text-ink" href="/phones">All phones</Link></li>
            <li><Link className="hover:text-ink" href="/phones?series=Galaxy%20S">Galaxy S</Link></li>
            <li><Link className="hover:text-ink" href="/phones?series=Galaxy%20Z">Galaxy Z</Link></li>
          </ul>
        </div>
        <div>
          <p className="text-sm font-semibold">Your account</p>
          <ul className="mt-3 space-y-2 text-sm text-ink-soft">
            <li><Link className="hover:text-ink" href="/orders">Orders</Link></li>
            <li><Link className="hover:text-ink" href="/account">Profile & address</Link></li>
            <li><Link className="hover:text-ink" href="/cart">Cart</Link></li>
          </ul>
        </div>
      </div>
      <div className="border-t border-line">
        <div className="container-page flex flex-col gap-2 py-6 text-xs text-ink-faint sm:flex-row sm:justify-between">
          <p>GalaxyHub is a fictional shop for teaching. Not affiliated with Samsung.</p>
          <p>Free delivery on every order. Prices include all charges.</p>
        </div>
      </div>
    </footer>
  );
}

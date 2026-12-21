import { Suspense } from "react";
import type { Metadata } from "next";
import { AuthGate, ShellSkeleton } from "@/components/auth-gate";

export const metadata: Metadata = { title: "Dashboard" };

export default function DashboardLayout({ children }: LayoutProps<"/dashboard">) {
  return (
    <Suspense fallback={<ShellSkeleton />}>
      <AuthGate area="merchant">{children}</AuthGate>
    </Suspense>
  );
}

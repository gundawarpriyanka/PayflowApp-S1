import { Suspense } from "react";
import type { Metadata } from "next";
import { AuthGate, ShellSkeleton } from "@/components/auth-gate";

export const metadata: Metadata = { title: "Admin" };

export default function AdminLayout({ children }: LayoutProps<"/admin">) {
  return (
    <Suspense fallback={<ShellSkeleton />}>
      <AuthGate area="admin">{children}</AuthGate>
    </Suspense>
  );
}

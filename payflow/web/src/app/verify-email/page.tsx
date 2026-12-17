import { Suspense } from "react";
import type { Metadata } from "next";
import { AuthFrame } from "@/components/marketing/site-chrome";
import { VerifyEmail } from "./verify-email";

export const metadata: Metadata = { title: "Verify email" };

export default function VerifyEmailPage() {
  return (
    <AuthFrame>
      <Suspense fallback={<div className="h-64 rounded-2xl bg-white shadow-card" />}>
        <VerifyEmail />
      </Suspense>
    </AuthFrame>
  );
}

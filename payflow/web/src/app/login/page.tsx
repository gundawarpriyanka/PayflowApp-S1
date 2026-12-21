import { Suspense } from "react";
import type { Metadata } from "next";
import { AuthFrame } from "@/components/marketing/site-chrome";
import { LoginForm } from "./login-form";

export const metadata: Metadata = { title: "Sign in" };

export default function LoginPage() {
  return (
    <AuthFrame>
      <Suspense fallback={<div className="h-96 rounded-2xl bg-white shadow-card" />}>
        <LoginForm />
      </Suspense>
    </AuthFrame>
  );
}

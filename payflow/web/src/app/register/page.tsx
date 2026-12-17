import type { Metadata } from "next";
import { AuthFrame } from "@/components/marketing/site-chrome";
import { RegisterForm } from "./register-form";

export const metadata: Metadata = { title: "Create your account" };

export default function RegisterPage() {
  return (
    <AuthFrame wide>
      <RegisterForm />
    </AuthFrame>
  );
}

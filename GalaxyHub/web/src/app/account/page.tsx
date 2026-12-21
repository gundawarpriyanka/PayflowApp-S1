import type { Metadata } from "next";
import { RequireAuth } from "@/components/require-auth";
import { AccountView } from "./account-view";

export const metadata: Metadata = { title: "Account" };

export default function AccountPage() {
  return (
    <RequireAuth returnTo="/account">
      <AccountView />
    </RequireAuth>
  );
}

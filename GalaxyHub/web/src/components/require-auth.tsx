"use client";

import { useRouter } from "next/navigation";
import { useEffect } from "react";
import { useAuth } from "./providers/auth-provider";
import { ErrorNotice, Spinner } from "./ui";

/** Renders children only for signed-in customers; otherwise sends them to /login?next=<returnTo>. */
export function RequireAuth({ returnTo, children }: { returnTo: string; children: React.ReactNode }) {
  const { status, apiUnavailable, refresh } = useAuth();
  const router = useRouter();

  useEffect(() => {
    if (status === "guest" && !apiUnavailable) router.replace(`/login?next=${encodeURIComponent(returnTo)}`);
  }, [status, apiUnavailable, returnTo, router]);

  if (status === "authenticated") return <>{children}</>;
  if (status === "guest" && apiUnavailable) {
    return (
      <div className="container-page pt-14">
        <ErrorNotice
          title="We can't check your sign-in right now"
          message="The GalaxyHub service isn't responding. Try again in a moment."
          onRetry={() => void refresh()}
        />
      </div>
    );
  }
  return (
    <div className="flex justify-center pt-32 text-ink-soft">
      <Spinner className="size-6" />
    </div>
  );
}

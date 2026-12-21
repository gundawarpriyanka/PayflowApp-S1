"use client";

import { createContext, useCallback, useContext, useEffect, useMemo, useState } from "react";
import { api, ApiError } from "@/lib/api";
import type { Customer } from "@/lib/types";

type AuthStatus = "loading" | "authenticated" | "guest";

interface AuthContextValue {
  user: Customer | null;
  status: AuthStatus;
  /** True when /api/auth/me failed for a reason other than 401 (API down). */
  apiUnavailable: boolean;
  refresh: () => Promise<Customer | null>;
  login: (email: string, password: string) => Promise<Customer | null>;
  register: (data: { name: string; email: string; password: string; mobile: string }) => Promise<Customer | null>;
  logout: () => Promise<void>;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [user, setUser] = useState<Customer | null>(null);
  const [status, setStatus] = useState<AuthStatus>("loading");
  const [apiUnavailable, setApiUnavailable] = useState(false);

  const refresh = useCallback(async () => {
    try {
      const me = await api.me();
      setUser(me);
      setStatus("authenticated");
      setApiUnavailable(false);
      return me;
    } catch (err) {
      setUser(null);
      setStatus("guest");
      setApiUnavailable(!(err instanceof ApiError && (err.status === 401 || err.status === 403)));
      return null;
    }
  }, []);

  useEffect(() => {
    // Initial session check; state updates happen after the request resolves.
    // eslint-disable-next-line react-hooks/set-state-in-effect
    void refresh();
  }, [refresh]);

  const login = useCallback(
    async (email: string, password: string) => {
      await api.login(email, password);
      return refresh();
    },
    [refresh],
  );

  const register = useCallback(
    async (data: { name: string; email: string; password: string; mobile: string }) => {
      await api.register(data);
      return refresh();
    },
    [refresh],
  );

  const logout = useCallback(async () => {
    try {
      await api.logout();
    } finally {
      setUser(null);
      setStatus("guest");
    }
  }, []);

  const value = useMemo(
    () => ({ user, status, apiUnavailable, refresh, login, register, logout }),
    [user, status, apiUnavailable, refresh, login, register, logout],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error("useAuth must be used inside <AuthProvider>");
  return ctx;
}

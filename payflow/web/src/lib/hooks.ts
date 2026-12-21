"use client";

import { useCallback, useEffect, useState } from "react";
import { api, ApiError, toApiError } from "./api";

interface State<T> {
  key: string | null;
  data?: T;
  error?: ApiError;
}

export interface ApiResource<T> {
  data: T | undefined;
  error: ApiError | undefined;
  loading: boolean;
  reload: () => void;
}

/**
 * GET a JSON resource. Pass null to skip. Keeps the previous data while a new request is in
 * flight so filters and reloads don't flash the page.
 */
export function useApi<T>(path: string | null): ApiResource<T> {
  const [state, setState] = useState<State<T>>({ key: null });
  const [nonce, setNonce] = useState(0);
  const reqKey = path ? `${nonce}|${path}` : null;

  useEffect(() => {
    if (!path || !reqKey) return;
    const ctrl = new AbortController();
    api<T>(path, { signal: ctrl.signal }).then(
      (data) => {
        if (!ctrl.signal.aborted) setState({ key: reqKey, data });
      },
      (err: unknown) => {
        if (!ctrl.signal.aborted) setState((prev) => ({ key: reqKey, data: prev.data, error: toApiError(err) }));
      },
    );
    return () => ctrl.abort();
  }, [path, reqKey]);

  const reload = useCallback(() => setNonce((n) => n + 1), []);
  const settled = state.key === reqKey;
  return {
    data: state.data,
    error: settled ? state.error : undefined,
    loading: path !== null && !settled,
    reload,
  };
}

/** Debounce a fast-changing value (e.g. a search box). */
export function useDebounced<T>(value: T, ms = 300): T {
  const [v, setV] = useState(value);
  useEffect(() => {
    const t = setTimeout(() => setV(value), ms);
    return () => clearTimeout(t);
  }, [value, ms]);
  return v;
}

/** Current time, ticking every `ms`. */
export function useNow(ms = 1000): number {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    const t = setInterval(() => setNow(Date.now()), ms);
    return () => clearInterval(t);
  }, [ms]);
  return now;
}

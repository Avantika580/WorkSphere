import { useCallback, useEffect, useRef, useState, useSyncExternalStore } from "react";
import { tokenStore } from "./api";
import { RealtimeClient, realtimeUrl, type OrgChanged, type RealtimeStatus } from "./realtime";

/** Loads async data; exposes reload() and ignores results from stale/unmounted requests. */
export function useAsync<T>(fn: () => Promise<T>, deps: unknown[]) {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const seq = useRef(0);

  const load = useCallback(() => {
    const id = ++seq.current;
    setLoading(true);
    fn()
      .then((d) => { if (id === seq.current) { setData(d); setError(null); } })
      .catch((e: unknown) => { if (id === seq.current) setError(e instanceof Error ? e.message : "Something went wrong"); })
      .finally(() => { if (id === seq.current) setLoading(false); });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, deps);

  useEffect(() => { load(); return () => { seq.current++; }; }, [load]);
  return { data, error, loading, reload: load };
}

export const errMsg = (e: unknown): string => (e instanceof Error ? e.message : "Something went wrong");

// ---------------- realtime ----------------

/** One shared connection per tab; it opens when the first org is watched and closes when the last is released. */
export const realtime = new RealtimeClient({ url: realtimeUrl(), getToken: () => tokenStore.get() });

/** Receive live changes for an organization while the calling component is mounted. */
export function useOrgRealtime(orgId: number) {
  useEffect(() => realtime.watchOrg(orgId), [orgId]);
}

export function useRealtimeStatus(): RealtimeStatus {
  return useSyncExternalStore(
    (cb) => realtime.onStatus(cb),
    () => realtime.getStatus(),
  );
}

/**
 * Calls reload() when a matching change arrives (and after every reconnect, since events may have been missed).
 * Bursts are coalesced into one reload. Keep `match` cheap; it runs for every event in the organization.
 */
export function useLiveReload(
  orgId: number,
  reload: () => void,
  match: (e: OrgChanged) => boolean = () => true,
) {
  const reloadRef = useRef(reload);
  const matchRef = useRef(match);
  reloadRef.current = reload;
  matchRef.current = match;

  useEffect(() => {
    let timer: ReturnType<typeof setTimeout> | null = null;
    const schedule = () => {
      if (timer) return;
      timer = setTimeout(() => { timer = null; reloadRef.current(); }, 150);
    };
    const offChange = realtime.onChange((e) => { if (e.orgId === orgId && matchRef.current(e)) schedule(); });
    const offResync = realtime.onResync(schedule);
    return () => { offChange(); offResync(); if (timer) clearTimeout(timer); };
  }, [orgId]);
}

/**
 * Realtime client: one shared WebSocket per browser tab.
 *
 * The server only sends invalidation signals (ids, no tenant data); views refetch through the normal REST API.
 * Protocol: see docs/API.md ("Realtime"). Framework-free so it can be unit tested; React bindings live in hooks.ts.
 */

export interface OrgChanged {
  type: "org.changed";
  orgId: number;
  entity: string;      // PROJECT | TASK | ORGANIZATION
  entityId: number;
  action: string;      // e.g. TASK_STATUS_CHANGED
  actorId: number;
}

export type RealtimeStatus = "idle" | "connecting" | "live" | "reconnecting";

export type RealtimeMessage =
  | OrgChanged
  | { type: "notification" }
  | { type: "ready" | "pong" }
  | { type: "subscribed" | "unsubscribed"; orgId: number }
  | { type: "error"; code: string; orgId?: number };

export interface RealtimeOptions {
  url: string;
  getToken: () => string | null;
  /** Injectable for tests. */
  createSocket?: (url: string) => WebSocket;
  pingMs?: number;
  minBackoffMs?: number;
  maxBackoffMs?: number;
}

/** Server close code for "token missing, invalid or expired": retrying with the same token is pointless. */
const UNAUTHORIZED = 4401;

type Listener<T> = (value: T) => void;

export class RealtimeClient {
  private socket: WebSocket | null = null;
  private status: RealtimeStatus = "idle";
  private ready = false;
  private attempt = 0;
  private stopped = true;
  private retryTimer: ReturnType<typeof setTimeout> | null = null;
  private pingTimer: ReturnType<typeof setInterval> | null = null;
  private wanted = new Map<number, number>(); // orgId -> reference count

  private changeListeners = new Set<Listener<OrgChanged>>();
  private notificationListeners = new Set<Listener<void>>();
  private resyncListeners = new Set<Listener<void>>();
  private statusListeners = new Set<Listener<RealtimeStatus>>();

  constructor(private opts: RealtimeOptions) {}

  getStatus(): RealtimeStatus { return this.status; }

  // ---- subscriptions (reference counted: two components may watch the same org) ----

  /** Keep receiving changes for an organization until the returned function is called. */
  watchOrg(orgId: number): () => void {
    this.wanted.set(orgId, (this.wanted.get(orgId) ?? 0) + 1);
    if (this.stopped) this.start();
    else if (this.ready) this.send(`SUB ${orgId}`);
    let released = false;
    return () => {
      if (released) return;
      released = true;
      const left = (this.wanted.get(orgId) ?? 1) - 1;
      if (left > 0) { this.wanted.set(orgId, left); return; }
      this.wanted.delete(orgId);
      if (this.ready) this.send(`UNSUB ${orgId}`);
      if (this.wanted.size === 0) this.stop();
    };
  }

  onChange(fn: Listener<OrgChanged>): () => void { return add(this.changeListeners, fn); }
  onNotification(fn: Listener<void>): () => void { return add(this.notificationListeners, fn); }
  /** Fired after every (re)connect: events may have been missed while offline, so refetch. */
  onResync(fn: Listener<void>): () => void { return add(this.resyncListeners, fn); }
  onStatus(fn: Listener<RealtimeStatus>): () => void { return add(this.statusListeners, fn); }

  // ---- connection lifecycle ----

  start(): void {
    if (!this.stopped) return;
    this.stopped = false;
    this.attempt = 0;
    this.connect();
  }

  stop(): void {
    this.stopped = true;
    this.ready = false;
    this.clearTimers();
    const s = this.socket;
    this.socket = null;
    if (s) { detach(s); try { s.close(1000, "bye"); } catch { /* already closed */ } }
    this.setStatus("idle");
  }

  private connect(): void {
    const token = this.opts.getToken();
    if (!token) { this.stop(); return; }
    this.setStatus(this.attempt === 0 ? "connecting" : "reconnecting");
    let socket: WebSocket;
    try {
      socket = (this.opts.createSocket ?? ((u) => new WebSocket(u)))(this.opts.url);
    } catch {
      this.scheduleReconnect();
      return;
    }
    this.socket = socket;
    this.ready = false;

    socket.onopen = () => socket.send(`AUTH ${token}`);
    socket.onmessage = (ev: MessageEvent) => this.handle(socket, String(ev.data));
    socket.onerror = () => { /* onclose always follows */ };
    socket.onclose = (ev: CloseEvent) => {
      if (this.socket !== socket) return; // superseded or stopped on purpose
      this.socket = null;
      this.ready = false;
      this.clearTimers();
      if (this.stopped) return;
      if (ev.code === UNAUTHORIZED) {
        // Expired/invalid token: the next REST call gets a 401 and logs the user out. Do not hammer the server.
        this.stopped = true;
        this.setStatus("idle");
        return;
      }
      this.scheduleReconnect();
    };
  }

  private handle(socket: WebSocket, raw: string): void {
    if (this.socket !== socket) return;
    let msg: RealtimeMessage;
    try { msg = JSON.parse(raw) as RealtimeMessage; } catch { return; }
    switch (msg.type) {
      case "ready":
        this.ready = true;
        this.attempt = 0;
        this.setStatus("live");
        this.wanted.forEach((_, orgId) => this.send(`SUB ${orgId}`));
        this.pingTimer = setInterval(() => this.send("PING"), this.opts.pingMs ?? 25_000);
        this.resyncListeners.forEach((fn) => fn());
        break;
      case "org.changed":
        this.changeListeners.forEach((fn) => fn(msg));
        break;
      case "notification":
        this.notificationListeners.forEach((fn) => fn());
        break;
      default:
        break; // subscribed / unsubscribed / pong / error: nothing to do
    }
  }

  private send(text: string): void {
    if (this.socket && this.socket.readyState === 1 /* OPEN */) this.socket.send(text);
  }

  private scheduleReconnect(): void {
    this.setStatus("reconnecting");
    const min = this.opts.minBackoffMs ?? 1_000;
    const max = this.opts.maxBackoffMs ?? 30_000;
    const ceiling = Math.min(max, min * 2 ** this.attempt);
    this.attempt++;
    const delay = ceiling / 2 + Math.random() * (ceiling / 2); // jitter: avoid a thundering herd after a restart
    this.retryTimer = setTimeout(() => { this.retryTimer = null; if (!this.stopped) this.connect(); }, delay);
  }

  private clearTimers(): void {
    if (this.retryTimer) { clearTimeout(this.retryTimer); this.retryTimer = null; }
    if (this.pingTimer) { clearInterval(this.pingTimer); this.pingTimer = null; }
  }

  private setStatus(next: RealtimeStatus): void {
    if (next === this.status) return;
    this.status = next;
    this.statusListeners.forEach((fn) => fn(next));
  }
}

function add<T>(set: Set<Listener<T>>, fn: Listener<T>): () => void {
  set.add(fn);
  return () => { set.delete(fn); };
}

function detach(s: WebSocket): void {
  s.onopen = null; s.onmessage = null; s.onerror = null; s.onclose = null;
}

export function realtimeUrl(loc: Pick<Location, "protocol" | "host"> = window.location): string {
  return `${loc.protocol === "https:" ? "wss" : "ws"}://${loc.host}/api/ws`;
}

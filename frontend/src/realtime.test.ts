import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { RealtimeClient, realtimeUrl, type OrgChanged } from "./realtime";

class FakeSocket {
  static instances: FakeSocket[] = [];
  readyState = 0;
  sent: string[] = [];
  onopen: (() => void) | null = null;
  onmessage: ((e: { data: string }) => void) | null = null;
  onerror: (() => void) | null = null;
  onclose: ((e: { code: number }) => void) | null = null;
  constructor(public url: string) { FakeSocket.instances.push(this); }
  send(t: string) { this.sent.push(t); }
  close() { this.readyState = 3; }
  // helpers for the test
  open() { this.readyState = 1; this.onopen?.(); }
  receive(msg: object) { this.onmessage?.({ data: JSON.stringify(msg) }); }
  drop(code = 1006) { this.readyState = 3; this.onclose?.({ code }); }
}

const last = () => FakeSocket.instances[FakeSocket.instances.length - 1];

function make(token: string | null = "tok") {
  return new RealtimeClient({
    url: "ws://x/api/ws",
    getToken: () => token,
    createSocket: (u) => new FakeSocket(u) as unknown as WebSocket,
    minBackoffMs: 100, maxBackoffMs: 1000, pingMs: 1000,
  });
}

beforeEach(() => { vi.useFakeTimers(); FakeSocket.instances = []; });
afterEach(() => { vi.useRealTimers(); });

describe("RealtimeClient", () => {
  it("authenticates first, then subscribes, and goes live", () => {
    const c = make();
    c.watchOrg(7);
    last().open();
    expect(last().sent).toEqual(["AUTH tok"]); // never SUB before the server confirms
    last().receive({ type: "ready" });
    expect(last().sent).toEqual(["AUTH tok", "SUB 7"]);
    expect(c.getStatus()).toBe("live");
  });

  it("delivers org changes to listeners", () => {
    const c = make();
    const seen: OrgChanged[] = [];
    c.onChange((e) => seen.push(e));
    c.watchOrg(1); last().open(); last().receive({ type: "ready" });
    last().receive({ type: "org.changed", orgId: 1, entity: "TASK", entityId: 5, action: "TASK_CREATED", actorId: 2 });
    expect(seen).toHaveLength(1);
    expect(seen[0].entityId).toBe(5);
  });

  it("reference-counts organizations and closes when none are watched", () => {
    const c = make();
    const a = c.watchOrg(1);
    const b = c.watchOrg(1);
    last().open(); last().receive({ type: "ready" });
    a();
    expect(last().sent).not.toContain("UNSUB 1"); // still watched by b
    b();
    expect(c.getStatus()).toBe("idle");
  });

  it("reconnects with backoff, resubscribes and requests a resync", () => {
    const c = make();
    const resync = vi.fn();
    c.onResync(resync);
    c.watchOrg(3); last().open(); last().receive({ type: "ready" });
    expect(resync).toHaveBeenCalledTimes(1);

    last().drop();
    expect(c.getStatus()).toBe("reconnecting");
    vi.advanceTimersByTime(200);
    expect(FakeSocket.instances).toHaveLength(2);

    last().open(); last().receive({ type: "ready" });
    expect(last().sent).toEqual(["AUTH tok", "SUB 3"]);
    expect(resync).toHaveBeenCalledTimes(2);
  });

  it("does not retry after the server rejects the token (4401)", () => {
    const c = make();
    c.watchOrg(1); last().open();
    last().drop(4401);
    vi.advanceTimersByTime(60_000);
    expect(FakeSocket.instances).toHaveLength(1);
    expect(c.getStatus()).toBe("idle");
  });

  it("sends keep-alive pings while live", () => {
    const c = make();
    c.watchOrg(1); last().open(); last().receive({ type: "ready" });
    vi.advanceTimersByTime(2100);
    expect(last().sent.filter((m) => m === "PING")).toHaveLength(2);
  });

  it("does not connect without a token", () => {
    const c = make(null);
    c.watchOrg(1);
    expect(FakeSocket.instances).toHaveLength(0);
    expect(c.getStatus()).toBe("idle");
  });

  it("ignores malformed frames", () => {
    const c = make();
    c.watchOrg(1); last().open();
    expect(() => last().onmessage?.({ data: "not json" })).not.toThrow();
  });
});

describe("realtimeUrl", () => {
  it("uses wss on https and ws on http", () => {
    expect(realtimeUrl({ protocol: "https:", host: "app.example.com" })).toBe("wss://app.example.com/api/ws");
    expect(realtimeUrl({ protocol: "http:", host: "localhost:8082" })).toBe("ws://localhost:8082/api/ws");
  });
});

import { useEffect, useState } from "react";
import { api } from "../api";
import { realtime } from "../hooks";
import type { Notification } from "../types";

/**
 * Updated instantly when the server pushes a "notification" signal. A slow poll (60s) stays as a safety net
 * for missed pushes, e.g. while the socket is reconnecting.
 */
export default function NotificationBell() {
  const [count, setCount] = useState(0);
  const [open, setOpen] = useState(false);
  const [items, setItems] = useState<Notification[]>([]);

  useEffect(() => {
    let alive = true;
    const tick = () => api.unreadCount().then((r) => { if (alive) setCount(r.count); }).catch(() => {});
    tick();
    const id = window.setInterval(tick, 60_000);
    const off = realtime.onNotification(() => {
      tick();
      setOpen((isOpen) => {
        if (isOpen) api.notifications().then((r) => { if (alive) setItems(r.content); }).catch(() => {});
        return isOpen;
      });
    });
    return () => { alive = false; window.clearInterval(id); off(); };
  }, []);

  async function toggle() {
    const next = !open;
    setOpen(next);
    if (next) {
      try { setItems((await api.notifications()).content); } catch { setItems([]); }
    }
  }

  async function markAll() {
    await api.markAllRead().catch(() => {});
    setCount(0);
    setItems((prev) => prev.map((n) => ({ ...n, read: true })));
  }

  return (
    <div className="bell">
      <button className="ghost" onClick={toggle} aria-label="Notifications">
        🔔{count > 0 && <span className="count">{count}</span>}
      </button>
      {open && (
        <div className="dropdown">
          <div className="row between"><strong>Notifications</strong>
            <button className="link" onClick={markAll}>Mark all read</button></div>
          {items.length === 0 && <p className="muted small">Nothing yet.</p>}
          {items.map((n) => (
            <div key={n.id} className={`notif ${n.read ? "" : "unread"}`}>
              {n.message}
              <div className="muted small">{new Date(n.createdAt).toLocaleString()}</div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}

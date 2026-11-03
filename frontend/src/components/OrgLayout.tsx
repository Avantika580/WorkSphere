import { Link, NavLink, Outlet, useOutletContext, useParams } from "react-router-dom";
import { api } from "../api";
import { useAuth } from "../auth";
import { useAsync, useLiveReload, useOrgRealtime, useRealtimeStatus } from "../hooks";
import type { Member, Organization } from "../types";
import NotificationBell from "./NotificationBell";

export interface OrgContext {
  orgId: number;
  org: Organization;
  members: Member[];
  memberName: (id: number | null) => string;
}

export const useOrg = () => useOutletContext<OrgContext>();

export default function OrgLayout() {
  const orgId = Number(useParams().orgId);
  const { user, logout } = useAuth();
  const org = useAsync(() => api.org(orgId), [orgId]);
  const members = useAsync(() => api.members(orgId), [orgId]);
  const status = useRealtimeStatus();
  useOrgRealtime(orgId);
  const refreshPeople = () => { members.reload(); org.reload(); };
  useLiveReload(orgId, refreshPeople, (e) => e.entity === "ORGANIZATION");

  if (org.error) {
    return (
      <div className="page narrow">
        <div className="error">{org.error}</div>
        <Link to="/">← Back to organizations</Link>
      </div>
    );
  }
  if (!org.data || !members.data) return <div className="center muted">Loading…</div>;

  const list = members.data;
  const ctx: OrgContext = {
    orgId, org: org.data, members: list,
    memberName: (id) => (id == null ? "Unassigned" : list.find((m) => m.userId === id)?.fullName ?? `User ${id}`),
  };
  const isAdmin = org.data.role === "OWNER" || org.data.role === "ADMIN";

  return (
    <div className="shell">
      <aside className="sidebar">
        <Link to="/" className="brand">WorkSphere</Link>
        <div className="org-name">{org.data.name}<span className={`badge role-${org.data.role}`}>{org.data.role}</span></div>
        <nav>
          <NavLink to="board">Task board</NavLink>
          <NavLink to="projects">Projects</NavLink>
          <NavLink to="members">Members</NavLink>
          {isAdmin && <NavLink to="activity">Audit log</NavLink>}
        </nav>
        <div className="sidebar-foot">
          <div className="small live-status" title={`Live updates: ${status}`}>
            <span className={`dot ${status}`} aria-hidden="true" />
            {status === "live" ? "Live" : status === "idle" ? "Offline" : "Reconnecting…"}
          </div>
          <div className="small">{user?.fullName}</div>
          <button className="link" onClick={logout}>Sign out</button>
        </div>
      </aside>
      <main className="content">
        <div className="content-top"><NotificationBell /></div>
        <Outlet context={ctx} />
      </main>
    </div>
  );
}

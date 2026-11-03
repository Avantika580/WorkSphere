import { useState, type FormEvent } from "react";
import { api } from "../api";
import { useAuth } from "../auth";
import { useOrg } from "../components/OrgLayout";
import { errMsg, useAsync, useLiveReload } from "../hooks";
import type { Role } from "../types";

export default function MembersPage() {
  const { orgId, org } = useOrg();
  const { user } = useAuth();
  const members = useAsync(() => api.members(orgId), [orgId]);
  useLiveReload(orgId, members.reload, (e) => e.entity === "ORGANIZATION");
  const [email, setEmail] = useState("");
  const [role, setRole] = useState<Role>("MEMBER");
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const isAdmin = org.role !== "MEMBER";
  const isOwner = org.role === "OWNER";

  async function run(action: () => Promise<unknown>, ok?: string) {
    setError(null); setNotice(null);
    try { await action(); if (ok) setNotice(ok); members.reload(); } catch (e) { setError(errMsg(e)); }
  }

  const add = (e: FormEvent) => {
    e.preventDefault();
    void run(async () => { await api.addMember(orgId, email, role); setEmail(""); }, "Member added");
  };

  return (
    <div className="page">
      <h2>Members</h2>
      {error && <div className="error" role="alert">{error}</div>}
      {notice && <div className="success">{notice}</div>}
      {isAdmin && (
        <form className="card row" onSubmit={add}>
          <input type="email" placeholder="Email of a registered user" value={email}
                 onChange={(e) => setEmail(e.target.value)} required />
          <select value={role} onChange={(e) => setRole(e.target.value as Role)}>
            <option value="MEMBER">Member</option>
            {isOwner && <option value="ADMIN">Admin</option>}
          </select>
          <button className="primary">Add</button>
        </form>
      )}
      <table className="table">
        <thead><tr><th>Name</th><th>Email</th><th>Role</th><th /></tr></thead>
        <tbody>
          {members.data?.map((m) => {
            const isSelf = m.userId === user?.id;
            const canChange = isOwner && m.role !== "OWNER";
            const canRemove = m.role !== "OWNER" && (isSelf || (isAdmin && (isOwner || m.role === "MEMBER")));
            return (
              <tr key={m.userId}>
                <td><strong>{m.fullName}</strong>{isSelf && <span className="muted"> (you)</span>}</td>
                <td className="muted">{m.email}</td>
                <td>
                  {canChange ? (
                    <select value={m.role} onChange={(e) => void run(() => api.changeRole(orgId, m.userId, e.target.value as Role))}>
                      <option value="MEMBER">Member</option>
                      <option value="ADMIN">Admin</option>
                    </select>
                  ) : <span className={`badge role-${m.role}`}>{m.role}</span>}
                </td>
                <td className="actions">
                  {canRemove && (
                    <button className="link danger" onClick={() => {
                      if (window.confirm(isSelf ? "Leave this organization?" : `Remove ${m.fullName}?`)) {
                        void run(() => api.removeMember(orgId, m.userId));
                      }
                    }}>{isSelf ? "Leave" : "Remove"}</button>
                  )}
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}

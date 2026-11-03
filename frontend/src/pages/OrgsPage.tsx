import { useState, type FormEvent } from "react";
import { Link } from "react-router-dom";
import { api } from "../api";
import { useAuth } from "../auth";
import { errMsg, useAsync } from "../hooks";

export default function OrgsPage() {
  const { user, logout } = useAuth();
  const orgs = useAsync(() => api.orgs(), []);
  const [name, setName] = useState("");
  const [error, setError] = useState<string | null>(null);

  async function create(e: FormEvent) {
    e.preventDefault();
    setError(null);
    try {
      await api.createOrg(name);
      setName("");
      orgs.reload();
    } catch (err) {
      setError(errMsg(err));
    }
  }

  return (
    <div className="page narrow">
      <header className="topbar">
        <h1>Your organizations</h1>
        <span className="muted">{user?.fullName} · <button className="link" onClick={logout}>Sign out</button></span>
      </header>
      {orgs.error && <div className="error">{orgs.error}</div>}
      {orgs.loading && !orgs.data && <p className="muted">Loading…</p>}
      <ul className="list">
        {orgs.data?.map((o) => (
          <li key={o.id}>
            <Link to={`/orgs/${o.id}`}><strong>{o.name}</strong></Link>
            <span className={`badge role-${o.role}`}>{o.role}</span>
          </li>
        ))}
      </ul>
      {orgs.data?.length === 0 && <p className="muted">You are not part of any organization yet. Create one below.</p>}
      <form className="card row" onSubmit={create}>
        <input placeholder="New organization name" value={name} onChange={(e) => setName(e.target.value)}
               required minLength={2} maxLength={100} />
        <button className="primary">Create</button>
      </form>
      {error && <div className="error">{error}</div>}
    </div>
  );
}

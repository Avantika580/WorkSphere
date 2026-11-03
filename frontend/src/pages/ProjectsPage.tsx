import { useState, type FormEvent } from "react";
import { api } from "../api";
import { useOrg } from "../components/OrgLayout";
import { errMsg, useAsync, useLiveReload } from "../hooks";
import type { Project } from "../types";

export default function ProjectsPage() {
  const { orgId, org } = useOrg();
  const projects = useAsync(() => api.projects(orgId), [orgId]);
  useLiveReload(orgId, projects.reload, (e) => e.entity === "PROJECT");
  const [name, setName] = useState("");
  const [description, setDescription] = useState("");
  const [editing, setEditing] = useState<Project | null>(null);
  const [error, setError] = useState<string | null>(null);
  const canDelete = org.role !== "MEMBER";

  async function run(action: () => Promise<unknown>) {
    setError(null);
    try { await action(); projects.reload(); } catch (e) { setError(errMsg(e)); projects.reload(); }
  }

  const create = (e: FormEvent) => {
    e.preventDefault();
    void run(async () => { await api.createProject(orgId, name, description); setName(""); setDescription(""); });
  };

  const save = (e: FormEvent) => {
    e.preventDefault();
    if (!editing) return;
    const p = editing;
    void run(async () => { await api.updateProject(orgId, p, p.name, p.description ?? ""); setEditing(null); });
  };

  return (
    <div className="page">
      <h2>Projects</h2>
      {error && <div className="error" role="alert">{error}</div>}
      <form className="card stack" onSubmit={create}>
        <div className="row">
          <input placeholder="Project name (3–100 chars)" value={name} onChange={(e) => setName(e.target.value)}
                 required minLength={3} maxLength={100} />
          <input placeholder="Description (optional)" value={description}
                 onChange={(e) => setDescription(e.target.value)} maxLength={500} />
          <button className="primary">Add project</button>
        </div>
      </form>

      {projects.loading && !projects.data && <p className="muted">Loading…</p>}
      <table className="table">
        <thead><tr><th>Name</th><th>Description</th><th>Created</th><th /></tr></thead>
        <tbody>
          {projects.data?.content.map((p) => (
            <tr key={p.id}>
              {editing?.id === p.id ? (
                <td colSpan={3}>
                  <form className="row" onSubmit={save}>
                    <input value={editing.name} onChange={(e) => setEditing({ ...editing, name: e.target.value })}
                           required minLength={3} maxLength={100} />
                    <input value={editing.description ?? ""} maxLength={500}
                           onChange={(e) => setEditing({ ...editing, description: e.target.value })} />
                    <button className="primary">Save</button>
                    <button type="button" className="ghost" onClick={() => setEditing(null)}>Cancel</button>
                  </form>
                </td>
              ) : (
                <>
                  <td><strong>{p.name}</strong></td>
                  <td className="muted">{p.description}</td>
                  <td className="muted small">{new Date(p.createdAt).toLocaleDateString()}</td>
                </>
              )}
              <td className="actions">
                {editing?.id !== p.id && <button className="link" onClick={() => setEditing(p)}>Edit</button>}
                {canDelete && (
                  <button className="link danger" onClick={() => {
                    if (window.confirm(`Delete "${p.name}" and all of its tasks?`)) void run(() => api.deleteProject(orgId, p.id));
                  }}>Delete</button>
                )}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      {projects.data?.content.length === 0 && <p className="muted">No projects yet. Create your first one above.</p>}
      {!canDelete && <p className="muted small">Deleting projects requires the ADMIN role.</p>}
    </div>
  );
}

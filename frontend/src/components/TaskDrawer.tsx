import { useState, type FormEvent } from "react";
import { api } from "../api";
import { errMsg, useAsync, useLiveReload } from "../hooks";
import type { Task, TaskPriority, TaskStatus } from "../types";
import { useOrg } from "./OrgLayout";

interface Props {
  task: Task;
  onClose: () => void;
  onChanged: (t: Task) => void;
  onDeleted: () => void;
}

export default function TaskDrawer({ task, onClose, onChanged, onDeleted }: Props) {
  const { orgId, members, memberName } = useOrg();
  const [title, setTitle] = useState(task.title);
  const [description, setDescription] = useState(task.description ?? "");
  const [priority, setPriority] = useState<TaskPriority>(task.priority);
  const [dueDate, setDueDate] = useState(task.dueDate ?? "");
  const [assignee, setAssignee] = useState<number | "">(task.assigneeId ?? "");
  const [comment, setComment] = useState("");
  const [error, setError] = useState<string | null>(null);
  const comments = useAsync(() => api.comments(orgId, task.id), [orgId, task.id]);
  const history = useAsync(() => api.taskActivity(orgId, task.id), [orgId, task.id, task.version]);
  // Teammates' comments and edits to THIS task show up without reopening the drawer.
  // The form fields are deliberately left alone so nobody loses what they are typing; a stale save gets a 409.
  const refreshThisTask = () => { comments.reload(); history.reload(); };
  useLiveReload(orgId, refreshThisTask, (e) => e.entity === "TASK" && e.entityId === task.id);

  async function save(e: FormEvent) {
    e.preventDefault();
    setError(null);
    try {
      const updated = await api.updateTask(orgId, task, {
        title, description, priority,
        dueDate: dueDate || null,
        assigneeId: assignee === "" ? null : assignee,
      });
      onChanged(updated);
    } catch (err) { setError(errMsg(err)); }
  }

  async function changeStatus(status: TaskStatus) {
    setError(null);
    try { onChanged(await api.setStatus(orgId, task, status)); } catch (err) { setError(errMsg(err)); }
  }

  async function remove() {
    if (!window.confirm("Delete this task?")) return;
    try { await api.deleteTask(orgId, task.id); onDeleted(); } catch (err) { setError(errMsg(err)); }
  }

  async function addComment(e: FormEvent) {
    e.preventDefault();
    try { await api.addComment(orgId, task.id, comment); setComment(""); comments.reload(); history.reload(); }
    catch (err) { setError(errMsg(err)); }
  }

  return (
    <div className="overlay" onClick={onClose}>
      <aside className="drawer" onClick={(e) => e.stopPropagation()} role="dialog" aria-label="Task details">
        <div className="row between">
          <h3>Task #{task.id}</h3>
          <button className="ghost" onClick={onClose} aria-label="Close">✕</button>
        </div>
        {error && <div className="error" role="alert">{error}</div>}

        <div className="row">
          {(["TODO", "IN_PROGRESS", "DONE"] as TaskStatus[]).map((s) => (
            <button key={s} className={task.status === s ? "primary" : "ghost"} onClick={() => void changeStatus(s)}>
              {s.replace("_", " ")}
            </button>
          ))}
        </div>

        <form className="stack" onSubmit={save}>
          <label>Title<input value={title} onChange={(e) => setTitle(e.target.value)} required maxLength={200} /></label>
          <label>Description
            <textarea value={description} onChange={(e) => setDescription(e.target.value)} maxLength={2000} rows={3} />
          </label>
          <div className="row">
            <label>Priority
              <select value={priority} onChange={(e) => setPriority(e.target.value as TaskPriority)}>
                {["LOW", "MEDIUM", "HIGH", "URGENT"].map((p) => <option key={p}>{p}</option>)}
              </select>
            </label>
            <label>Due<input type="date" value={dueDate} onChange={(e) => setDueDate(e.target.value)} /></label>
            <label>Assignee
              <select value={assignee} onChange={(e) => setAssignee(e.target.value === "" ? "" : Number(e.target.value))}>
                <option value="">Unassigned</option>
                {members.map((m) => <option key={m.userId} value={m.userId}>{m.fullName}</option>)}
              </select>
            </label>
          </div>
          <div className="row">
            <button className="primary">Save changes</button>
            <button type="button" className="link danger" onClick={() => void remove()}>Delete</button>
          </div>
        </form>

        <h4>Comments</h4>
        {comments.data?.content.map((c) => (
          <div key={c.id} className="comment">
            <strong>{memberName(c.authorId)}</strong> <span className="muted small">{new Date(c.createdAt).toLocaleString()}</span>
            <div>{c.body}</div>
          </div>
        ))}
        {comments.data?.content.length === 0 && <p className="muted small">No comments yet.</p>}
        <form className="row" onSubmit={addComment}>
          <input placeholder="Write a comment…" value={comment} onChange={(e) => setComment(e.target.value)}
                 required maxLength={2000} />
          <button className="primary">Post</button>
        </form>

        <h4>History</h4>
        <ul className="history">
          {history.data?.content.map((a) => (
            <li key={a.id}>
              <code>{a.action}</code> by {memberName(a.actorId)}{a.details ? ` — ${a.details}` : ""}
              <span className="muted small"> · {new Date(a.createdAt).toLocaleString()}</span>
            </li>
          ))}
        </ul>
      </aside>
    </div>
  );
}

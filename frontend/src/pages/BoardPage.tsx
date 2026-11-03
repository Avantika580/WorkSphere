import { useRef, useState, type DragEvent, type FormEvent } from "react";
import { api } from "../api";
import { useOrg } from "../components/OrgLayout";
import TaskDrawer from "../components/TaskDrawer";
import { errMsg, useAsync, useLiveReload } from "../hooks";
import type { Task, TaskPriority, TaskStatus } from "../types";

const COLUMNS: { status: TaskStatus; label: string }[] = [
  { status: "TODO", label: "To do" },
  { status: "IN_PROGRESS", label: "In progress" },
  { status: "DONE", label: "Done" },
];
const PRIORITIES: TaskPriority[] = ["LOW", "MEDIUM", "HIGH", "URGENT"];

export default function BoardPage() {
  const { orgId, members, memberName } = useOrg();
  const projects = useAsync(() => api.projects(orgId), [orgId]);
  const [projectId, setProjectId] = useState<number | "">("");
  const [priority, setPriority] = useState<TaskPriority | "">("");
  const [q, setQ] = useState("");
  const tasks = useAsync(
    () => api.tasks(orgId, {
      projectId: projectId === "" ? undefined : projectId,
      priority: priority === "" ? undefined : priority,
      q: q.trim() || undefined,
    }),
    [orgId, projectId, priority, q],
  );
  useLiveReload(orgId, tasks.reload, (e) => e.entity === "TASK" || e.entity === "PROJECT");
  useLiveReload(orgId, projects.reload, (e) => e.entity === "PROJECT");
  const [selected, setSelected] = useState<Task | null>(null);
  const [error, setError] = useState<string | null>(null);

  // New-task form. The Idempotency-Key is stable until the create succeeds, so a double-click or
  // a network retry can never create two tasks.
  const [title, setTitle] = useState("");
  const [newProject, setNewProject] = useState<number | "">("");
  const [newPriority, setNewPriority] = useState<TaskPriority>("MEDIUM");
  const [newAssignee, setNewAssignee] = useState<number | "">("");
  const [newDue, setNewDue] = useState("");
  const idemKey = useRef(crypto.randomUUID());

  const projectList = projects.data?.content ?? [];
  const effectiveProject = newProject !== "" ? newProject : projectList[0]?.id;

  async function create(e: FormEvent) {
    e.preventDefault();
    if (effectiveProject === undefined) { setError("Create a project first (Projects tab)."); return; }
    setError(null);
    try {
      await api.createTask(orgId, {
        projectId: effectiveProject, title, priority: newPriority,
        assigneeId: newAssignee === "" ? undefined : newAssignee,
        dueDate: newDue || undefined,
      }, idemKey.current);
      idemKey.current = crypto.randomUUID();
      setTitle(""); setNewDue(""); setNewAssignee("");
      tasks.reload();
    } catch (err) { setError(errMsg(err)); }
  }

  async function move(task: Task, status: TaskStatus) {
    if (task.status === status) return;
    setError(null);
    try { await api.setStatus(orgId, task, status); } catch (err) { setError(errMsg(err)); }
    tasks.reload();
  }

  function onDrop(e: DragEvent, status: TaskStatus) {
    e.preventDefault();
    const id = Number(e.dataTransfer.getData("text/plain"));
    const task = tasks.data?.content.find((t) => t.id === id);
    if (task) void move(task, status);
  }

  const all = tasks.data?.content ?? [];
  const projectName = (id: number) => projectList.find((p) => p.id === id)?.name ?? `#${id}`;

  return (
    <div className="page">
      <h2>Task board</h2>
      {error && <div className="error" role="alert">{error}</div>}

      <form className="card stack" onSubmit={create}>
        <div className="row">
          <input placeholder="New task title" value={title} onChange={(e) => setTitle(e.target.value)}
                 required maxLength={200} />
          <select value={effectiveProject ?? ""} onChange={(e) => setNewProject(Number(e.target.value))}>
            {projectList.length === 0 && <option value="">No projects</option>}
            {projectList.map((p) => <option key={p.id} value={p.id}>{p.name}</option>)}
          </select>
          <select value={newPriority} onChange={(e) => setNewPriority(e.target.value as TaskPriority)}>
            {PRIORITIES.map((p) => <option key={p}>{p}</option>)}
          </select>
          <select value={newAssignee} onChange={(e) => setNewAssignee(e.target.value === "" ? "" : Number(e.target.value))}>
            <option value="">Unassigned</option>
            {members.map((m) => <option key={m.userId} value={m.userId}>{m.fullName}</option>)}
          </select>
          <input type="date" value={newDue} onChange={(e) => setNewDue(e.target.value)} />
          <button className="primary">Add task</button>
        </div>
      </form>

      <div className="row filters">
        <input placeholder="Search tasks…" value={q} onChange={(e) => setQ(e.target.value)} />
        <select value={projectId} onChange={(e) => setProjectId(e.target.value === "" ? "" : Number(e.target.value))}>
          <option value="">All projects</option>
          {projectList.map((p) => <option key={p.id} value={p.id}>{p.name}</option>)}
        </select>
        <select value={priority} onChange={(e) => setPriority(e.target.value as TaskPriority | "")}>
          <option value="">Any priority</option>
          {PRIORITIES.map((p) => <option key={p}>{p}</option>)}
        </select>
      </div>

      <div className="board">
        {COLUMNS.map((col) => {
          const items = all.filter((t) => t.status === col.status);
          return (
            <section key={col.status} className="column"
                     onDragOver={(e) => e.preventDefault()} onDrop={(e) => onDrop(e, col.status)}>
              <h3>{col.label} <span className="muted">{items.length}</span></h3>
              {items.map((t) => (
                <article key={t.id} className="task" draggable
                         onDragStart={(e) => e.dataTransfer.setData("text/plain", String(t.id))}
                         onClick={() => setSelected(t)}>
                  <div className="task-title">{t.title}</div>
                  <div className="row between small">
                    <span className={`badge prio-${t.priority}`}>{t.priority}</span>
                    <span className="muted">{projectName(t.projectId)}</span>
                  </div>
                  <div className="row between small muted">
                    <span>{memberName(t.assigneeId)}</span>
                    {t.dueDate && <span>Due {t.dueDate}</span>}
                  </div>
                </article>
              ))}
              {items.length === 0 && <p className="muted small">Drop tasks here</p>}
            </section>
          );
        })}
      </div>
      {tasks.loading && !tasks.data && <p className="muted">Loading…</p>}

      {selected && (
        <TaskDrawer
          task={selected}
          onClose={() => setSelected(null)}
          onChanged={(t) => { setSelected(t); tasks.reload(); }}
          onDeleted={() => { setSelected(null); tasks.reload(); }}
        />
      )}
    </div>
  );
}

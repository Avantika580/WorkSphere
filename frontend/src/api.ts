import type {
  Activity, AuthResponse, Comment, Member, Notification, Organization, Page, Project,
  Role, Task, TaskPriority, TaskStatus, User,
} from "./types";

const TOKEN_KEY = "worksphere.token";

export const tokenStore = {
  get: (): string | null => {
    try { return localStorage.getItem(TOKEN_KEY); } catch { return null; }
  },
  set: (t: string) => { try { localStorage.setItem(TOKEN_KEY, t); } catch { /* storage unavailable */ } },
  clear: () => { try { localStorage.removeItem(TOKEN_KEY); } catch { /* storage unavailable */ } },
};

export class ApiError extends Error {
  constructor(public status: number, message: string) {
    super(message);
  }
}

let onUnauthorized: () => void = () => {};
export const setUnauthorizedHandler = (fn: () => void) => { onUnauthorized = fn; };

/** Extracts the backend error message: {message} or {messages:[...]} */
export function errorMessage(body: unknown, fallback: string): string {
  if (body && typeof body === "object") {
    const b = body as { message?: string; messages?: string[] };
    if (Array.isArray(b.messages) && b.messages.length) return b.messages.join(". ");
    if (b.message) return b.message;
  }
  return fallback;
}

export async function request<T>(
  method: string, path: string, body?: unknown, headers: Record<string, string> = {},
): Promise<T> {
  const token = tokenStore.get();
  const res = await fetch(path, {
    method,
    headers: {
      ...(body !== undefined ? { "Content-Type": "application/json" } : {}),
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...headers,
    },
    body: body !== undefined ? JSON.stringify(body) : undefined,
  });
  if (res.status === 204) return undefined as T;
  let data: unknown = null;
  const text = await res.text();
  if (text) { try { data = JSON.parse(text); } catch { data = null; } }
  if (!res.ok) {
    // A 401 on an authenticated call means the token expired: drop the session.
    if (res.status === 401 && token && !path.startsWith("/api/auth/")) onUnauthorized();
    throw new ApiError(res.status, errorMessage(data, `Request failed (${res.status})`));
  }
  return data as T;
}

export interface TaskQuery {
  projectId?: number; status?: TaskStatus; priority?: TaskPriority; q?: string; assigneeId?: number;
  page?: number; size?: number;
}

export function buildQuery(params: Record<string, string | number | undefined>): string {
  const sp = new URLSearchParams();
  Object.entries(params).forEach(([k, v]) => {
    if (v !== undefined && v !== "") sp.set(k, String(v));
  });
  const s = sp.toString();
  return s ? `?${s}` : "";
}

export const api = {
  register: (email: string, password: string, fullName: string) =>
    request<AuthResponse>("POST", "/api/auth/register", { email, password, fullName }),
  login: (email: string, password: string) =>
    request<AuthResponse>("POST", "/api/auth/login", { email, password }),
  me: () => request<User>("GET", "/api/auth/me"),

  orgs: () => request<Organization[]>("GET", "/api/orgs"),
  createOrg: (name: string) => request<Organization>("POST", "/api/orgs", { name }),
  org: (id: number) => request<Organization>("GET", `/api/orgs/${id}`),
  members: (id: number) => request<Member[]>("GET", `/api/orgs/${id}/members`),
  addMember: (id: number, email: string, role: Role) =>
    request<void>("POST", `/api/orgs/${id}/members`, { email, role }),
  changeRole: (id: number, userId: number, role: Role) =>
    request<void>("PUT", `/api/orgs/${id}/members/${userId}`, { role }),
  removeMember: (id: number, userId: number) =>
    request<void>("DELETE", `/api/orgs/${id}/members/${userId}`),

  projects: (org: number) =>
    request<Page<Project>>("GET", `/api/orgs/${org}/projects?size=100&sortBy=name&direction=asc`),
  createProject: (org: number, name: string, description: string) =>
    request<Project>("POST", `/api/orgs/${org}/projects`, { name, description }),
  updateProject: (org: number, p: Project, name: string, description: string) =>
    request<Project>("PUT", `/api/orgs/${org}/projects/${p.id}`, { name, description, version: p.version }),
  deleteProject: (org: number, id: number) => request<void>("DELETE", `/api/orgs/${org}/projects/${id}`),

  tasks: (org: number, q: TaskQuery) =>
    request<Page<Task>>("GET", `/api/orgs/${org}/tasks${buildQuery({ size: 100, ...q })}`),
  createTask: (
    org: number,
    body: { projectId: number; title: string; description?: string; priority: TaskPriority; dueDate?: string; assigneeId?: number },
    idempotencyKey: string,
  ) => request<Task>("POST", `/api/orgs/${org}/tasks`, body, { "Idempotency-Key": idempotencyKey }),
  updateTask: (
    org: number, t: Task,
    body: { title: string; description: string; priority: TaskPriority; dueDate: string | null; assigneeId: number | null },
  ) => request<Task>("PUT", `/api/orgs/${org}/tasks/${t.id}`, { ...body, version: t.version }),
  setStatus: (org: number, t: Task, status: TaskStatus) =>
    request<Task>("PATCH", `/api/orgs/${org}/tasks/${t.id}/status`, { status, version: t.version }),
  deleteTask: (org: number, id: number) => request<void>("DELETE", `/api/orgs/${org}/tasks/${id}`),
  comments: (org: number, task: number) =>
    request<Page<Comment>>("GET", `/api/orgs/${org}/tasks/${task}/comments`),
  addComment: (org: number, task: number, body: string) =>
    request<Comment>("POST", `/api/orgs/${org}/tasks/${task}/comments`, { body }),
  taskActivity: (org: number, task: number) =>
    request<Page<Activity>>("GET", `/api/orgs/${org}/tasks/${task}/activity`),
  orgActivity: (org: number) => request<Page<Activity>>("GET", `/api/orgs/${org}/activity?size=100`),

  notifications: () => request<Page<Notification>>("GET", "/api/notifications?size=20"),
  unreadCount: () => request<{ count: number }>("GET", "/api/notifications/unread-count"),
  markAllRead: () => request<void>("POST", "/api/notifications/read-all"),
};

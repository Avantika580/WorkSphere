export type Role = "OWNER" | "ADMIN" | "MEMBER";
export type TaskStatus = "TODO" | "IN_PROGRESS" | "DONE";
export type TaskPriority = "LOW" | "MEDIUM" | "HIGH" | "URGENT";

export interface User { id: number; email: string; fullName: string }
export interface AuthResponse { token: string; tokenType: string; expiresInSeconds: number; user: User }
export interface Organization { id: number; name: string; role: Role; createdAt: string }
export interface Member { userId: number; email: string; fullName: string; role: Role; joinedAt: string }
export interface Project { id: number; name: string; description: string | null; createdAt: string; version: number }
export interface Task {
  id: number; projectId: number; title: string; description: string | null;
  status: TaskStatus; priority: TaskPriority; dueDate: string | null;
  assigneeId: number | null; createdBy: number; createdAt: string; updatedAt: string; version: number;
}
export interface Comment { id: number; taskId: number; authorId: number; body: string; createdAt: string }
export interface Activity {
  id: number; actorId: number; entityType: string; entityId: number;
  action: string; details: string | null; createdAt: string;
}
export interface Notification { id: number; organizationId: number; message: string; read: boolean; createdAt: string }
export interface Page<T> { content: T[]; totalElements: number; totalPages: number; number: number; size: number }

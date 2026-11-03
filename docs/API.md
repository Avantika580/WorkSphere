# API reference

All endpoints except `/api/auth/register`, `/api/auth/login`, `/api/hello` and `/actuator/health/**` need
`Authorization: Bearer <jwt>`. Errors are JSON: `{status, error, message}` (validation errors: `{status, error, messages[]}`).

| Status | Meaning |
|---|---|
| 400 | validation / bad paging, sort, enum, JSON |
| 401 | missing/invalid/expired token, bad credentials |
| 403 | authenticated member lacks the required role |
| 404 | not found **or not in your organization** (existence is never revealed) |
| 409 | duplicate, stale `version`, optimistic-lock race, Idempotency-Key in flight |

## Auth
| Method | Path | Notes |
|---|---|---|
| POST | `/api/auth/register` | `{email, password(8-72), fullName}` -> 201 `{token, user}` |
| POST | `/api/auth/login` | `{email, password}` -> `{token, user}` |
| GET | `/api/auth/me` | current user |

## Organizations and members
| Method | Path | Min role |
|---|---|---|
| POST | `/api/orgs` `{name}` | any user (becomes OWNER) |
| GET | `/api/orgs` | your organizations + your role |
| GET | `/api/orgs/{orgId}` | MEMBER |
| GET | `/api/orgs/{orgId}/members` | MEMBER |
| POST | `/api/orgs/{orgId}/members` `{email, role}` | ADMIN (adding ADMIN needs OWNER) |
| PUT | `/api/orgs/{orgId}/members/{userId}` `{role}` | OWNER |
| DELETE | `/api/orgs/{orgId}/members/{userId}` | ADMIN (or yourself, to leave); OWNER cannot be removed |

## Projects (`/api/orgs/{orgId}/projects`)
`POST` (MEMBER), `GET ?page&size&sortBy(id|name|createdAt)&direction`, `GET /{id}`, `PUT /{id}` (MEMBER; optional `version`), `DELETE /{id}` (ADMIN, cascades to tasks).

## Tasks (`/api/orgs/{orgId}/tasks`)
| Method | Path | Notes |
|---|---|---|
| POST | `/` | `{projectId, title, description?, priority?, dueDate?, assigneeId?}`; optional `Idempotency-Key` header |
| GET | `/` | filters: `projectId, status, priority, assigneeId, q, dueBefore`; paging: `page,size,sortBy(id|title|createdAt|updatedAt|dueDate),direction` |
| GET/PUT/DELETE | `/{taskId}` | PUT accepts optional `version`; DELETE: creator or ADMIN |
| PATCH | `/{taskId}/status` | `{status: TODO|IN_PROGRESS|DONE, version?}` |
| GET/POST | `/{taskId}/comments` | |
| GET | `/{taskId}/activity` | task history |

## Other
- `GET /api/orgs/{orgId}/activity` (ADMIN): organization audit log
- `GET /api/notifications`, `GET /api/notifications/unread-count`, `POST /api/notifications/{id}/read`, `POST /api/notifications/read-all`
- `GET /actuator/health/liveness|readiness`

## Realtime (`ws(s)://<host>/api/ws`)
One WebSocket per browser tab. Text frames, one command per frame.

Client to server:
| Frame | Meaning |
|---|---|
| `AUTH <jwt>` | Must be first (within 5 s). Same token as the REST API. |
| `SUB <orgId>` | Receive changes for an organization (members only). |
| `UNSUB <orgId>` | Stop receiving them. |
| `PING` | Keep-alive; send about every 25 s. The server closes sockets silent for 90 s. |

Server to client (JSON):
| `type` | Fields | Meaning |
|---|---|---|
| `ready` | | Authenticated; you may subscribe. |
| `subscribed` / `unsubscribed` | `orgId` | `unsubscribed` is also sent when you are removed from the org. |
| `org.changed` | `orgId, entity, entityId, action, actorId` | `entity` is `PROJECT`, `TASK` or `ORGANIZATION`; `action` matches the audit log. Refetch via REST. |
| `notification` | | You have a new notification (sent without any subscription). |
| `error` | `code`, `orgId?` | `not_found`, `bad_request`, `unknown_command`, `too_many_connections`. |
| `pong` | | Reply to `PING`. |

Close code `4401` means missing, invalid or expired token; clients should not retry with the same token.
Messages carry ids only, never tenant data. Delivery is best effort: after a reconnect, refetch.

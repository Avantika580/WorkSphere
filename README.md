# WorkSphere

Multi-tenant project-management SaaS. **Java + Spring Boot + PostgreSQL** backend, **React + TypeScript** frontend.

[![CI](https://github.com/Avantika580/WorkSphere/actions/workflows/ci.yml/badge.svg)](https://github.com/Avantika580/WorkSphere/actions/workflows/ci.yml)

| Capability | Where |
|---|---|
| Registration / login, BCrypt, JWT (HS256) | `backend/.../auth`, `config/` |
| Organizations, memberships, roles (OWNER / ADMIN / MEMBER) | `organization/` |
| Tenant isolation + RBAC choke point | `organization/TenantAccessService` |
| Projects (CRUD, pagination, sorting, optimistic locking) | `project/` |
| Tasks (status, priority, due date, assignee, filter + search) | `task/` |
| Comments, per-task history, org audit log | `comment/`, `activity/` |
| Notifications via transactional outbox + background worker | `event/`, `notification/` |
| Idempotent task creation (`Idempotency-Key`) | `task/TaskService`, `IdempotencyKeyRepository` |
| Flyway migrations, constraints, indexes | `backend/src/main/resources/db/migration` |
| Unit, controller and Testcontainers integration tests | `backend/src/test` |
| Docker, Docker Compose, GitHub Actions CI | `Dockerfile`s, `docker-compose.yml`, `.github/workflows` |
| Health probes, request-id logging | Actuator, `common/RequestIdFilter` |

## Run it

### Option A: everything in Docker
```bash
cp .env.example .env        # then set JWT_SECRET (>= 32 chars) and DB_PASSWORD
docker compose up --build
# open http://localhost:8082
```

### Option B: local development
Run these in separate terminals from the repository root:
```bash
# 1. database
cd backend && docker compose up -d          # PostgreSQL on :5432

# 2. backend (http://localhost:8081)
cd backend && ./mvnw spring-boot:run

# 3. frontend (http://localhost:5173, proxies /api to :8081)
cd frontend && npm ci && npm run dev
```
Requires JDK 25 and Node 22+.

### Tests
From the repository root:
```bash
(cd backend && ./mvnw verify)    # integration tests need Docker
(cd frontend && npm ci && npm test && npm run build)
```

## First-time walkthrough
1. Register two users (e.g. in two browsers).
2. User A creates an organization, a project, and tasks. Drag cards between columns.
3. A adds B by email as MEMBER (Members tab). B signs in, sees the org.
4. A assigns a task to B. Within ~2 s the outbox worker creates a notification; B's bell shows it.
5. B tries to delete a project: 403. A (OWNER) can.
6. Audit log (OWNER/ADMIN) shows every change.

## Verification status
- **Backend:** 128 tests passed (0 failures, errors or skips) in the [initial GitHub Actions run](https://github.com/Avantika580/WorkSphere/actions/runs/41691471863).
- **Frontend:** production build succeeded and 15 tests passed in that run.
- **Docker:** the initial CI smoke test failed because it used port 8080 while the Compose frontend exposes 8082. The workflow now checks the frontend and proxied API on port 8082 and collects diagnostics on failure. See the CI badge and [Actions history](https://github.com/Avantika580/WorkSphere/actions) for the current results; a deployment is not claimed.

## Documentation
- [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md): design decisions and interview talking points
- [`docs/API.md`](docs/API.md): endpoint reference
- [`docs/ROADMAP.md`](docs/ROADMAP.md): phase-by-phase status and known gaps

# WorkSphere

Multi-tenant project-management SaaS. **Java + Spring Boot + PostgreSQL** backend, **React + TypeScript** frontend.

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
| Docker, docker-compose, GitHub Actions CI | `Dockerfile`s, `docker-compose.yml`, `.github/workflows` |
| Health probes, request-id logging | Actuator, `common/RequestIdFilter` |

## Run it

### Option A: everything in Docker
```bash
cp .env.example .env        # then set JWT_SECRET (>= 32 chars) and DB_PASSWORD
docker compose up --build
# open http://localhost:8080
```

### Option B: local development
```bash
# 1. database
cd backend && docker compose up -d          # PostgreSQL on :5432 (same credentials as before)

# 2. backend (http://localhost:8081)
./mvnw spring-boot:run

# 3. frontend (http://localhost:5173, proxies /api to :8081)
cd ../frontend && npm install && npm run dev
```
Requires JDK 25 (as in your original `pom.xml`) and Node 22+.

### Tests
```bash
cd backend  && ./mvnw verify    # unit + controller tests; integration tests need Docker (auto-skipped without it)
cd frontend && npm test && npm run build
```

## First-time walkthrough
1. Register two users (e.g. in two browsers).
2. User A creates an organization, a project, and tasks. Drag cards between columns.
3. A adds B by email as MEMBER (Members tab). B signs in, sees the org.
4. A assigns a task to B. Within ~2 s the outbox worker creates a notification; B's bell shows it.
5. B tries to delete a project: 403. A (OWNER) can.
6. Audit log (OWNER/ADMIN) shows every change.

## Verification status (please read)
- **Frontend:** `npm run build` (strict TypeScript) and `npm test` were run and pass.
- **Backend:** written against your `pom.xml` (Spring Boot 4.1.2, Java 25) but **I could not compile or run it** where I built this (no access to Maven Central). I syntax-checked every Java file with `javac`, but dependency resolution, type-checking against Spring, Hibernate schema validation and every test are **not yet run**. Run `./mvnw verify` first; if something fails it will most likely be a Spring Boot 4 package/artifact name or a small test expectation. Paste me the output and I will fix it.
- Docker files and the CI workflow have not been executed either.

## Documentation
- [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md): design decisions and interview talking points
- [`docs/API.md`](docs/API.md): endpoint reference
- [`docs/ROADMAP.md`](docs/ROADMAP.md): phase-by-phase status and known gaps

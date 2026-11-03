# Roadmap status

| Phase | Status | Notes |
|---|---|---|
| 1 Project setup | Done | Maven, Docker, PostgreSQL |
| 2 DB + entities | Done | Now Flyway-managed |
| 3 CRUD | Done | Re-scoped under `/api/orgs/{orgId}/projects` |
| 3.5 Hardening | Done | Validation, error handler, pagination/sorting whitelist |
| 4 Automated testing | Written, **not yet run** | Full service tests incl. delete + edge cases; controller tests for status codes |
| 5 DB design | Written | Orgs, users, memberships, projects, tasks, constraints, indexes |
| 6 Auth | Written | Register/login, BCrypt, JWT, protected endpoints |
| 7 Multi-tenancy + RBAC | Written | OWNER/ADMIN/MEMBER, isolation tests |
| 8 Tasks | Written | Priority/status/due/assignee, filter + search, comments, history |
| 9 Collaboration | Written | Notifications, audit log, outbox worker |
| 10 Frontend | Done and built | React + TS: auth, orgs, projects, board (drag and drop), members, audit log, notifications |
| 11 Advanced testing | Written, **not yet run** | Testcontainers, isolation, concurrency |
| 12 Performance/reliability | Partly | Indexes, transactions, optimistic locking, idempotency. **Not done:** `EXPLAIN ANALYZE` pass on real data, keyset pagination |
| 13 Infra | Written, **not yet run** | Dockerfiles, compose, GitHub Actions. **Not done:** cloud deployment (provider-specific) |
| 9b Realtime | Written, **not yet run** | WebSocket live updates (see ARCHITECTURE 6b). Single-instance only |
| 14 Production readiness | Partly | Health probes, structured request logging. **Not done:** metrics/tracing backend, error tracking (Sentry), rate limiting |

## Known gaps / next steps
1. Run `./mvnw verify` and fix whatever the first real compile/test run surfaces.
2. Login rate limiting and refresh tokens; move the JWT out of `localStorage`.
3. Email invitations instead of "add existing user by email".
4. Per-event transactions in the outbox worker; metrics (Micrometer + Prometheus).
5. Realtime across several backend instances: PostgreSQL LISTEN/NOTIFY (or Redis) fan-out.
6. Deploy (Render / Fly.io / AWS ECS) with managed PostgreSQL and secrets from the platform.

# Architecture and design decisions

## 1. Multi-tenancy model
Shared database, shared schema, **discriminator column**: every tenant-owned table (`projects`, `tasks`, `comments`,
`activity_logs`, `notifications`, `domain_events`) has `organization_id`.

Isolation is enforced in three layers:
1. **Routing**: tenant data lives under `/api/orgs/{orgId}/...`.
2. **Authorization**: every service method starts with `TenantAccessService.requireMember/requireRole(userId, orgId)`.
   Roles are read from the `memberships` table on every request, **not** from the JWT, so removing a member or
   changing a role takes effect immediately (tested in `removedMemberLosesAccessImmediately`).
3. **Query scoping**: repositories fetch by `(id, organizationId)` (`findByIdAndOrganizationId`), never by id alone.
   A guessed id from another tenant is simply "not found".

Non-members get **404, not 403**, so the API never confirms that another tenant's org/resource exists.
Cross-tenant references are blocked too: a task assignee must be a member of the org, and a task's project must belong to it.

*Trade-off to mention:* a discriminator column relies on application discipline. The stronger alternative is PostgreSQL
Row-Level Security (defence in depth); schema-per-tenant gives stronger isolation at higher operational cost.

## 2. Authentication
- Passwords: BCrypt (salted, adaptive). Length capped at 72 because BCrypt ignores the rest.
- Login errors are identical for "unknown email" and "wrong password" (no account enumeration).
- JWT HS256 signed with `JWT_SECRET` (startup fails if < 32 bytes). Stateless; Spring Security
  `oauth2-resource-server` validates signature + expiry. Token carries only the user id (`sub`).
- CSRF is disabled because auth is a bearer header, not a cookie.
- *Known gaps:* no refresh tokens/revocation list, no login rate-limiting, and the frontend keeps the token in
  `localStorage` (XSS-exposed; an httpOnly-cookie design is the hardening step).

## 3. RBAC
`MEMBER < ADMIN < OWNER`. See the matrix in `docs/API.md`. Hierarchy rules (admins cannot remove admins, nobody
can demote/remove the owner, only the owner mints admins) are enforced in `OrganizationService` and unit-tested.

## 4. Data integrity (PostgreSQL)
- Schema owned by **Flyway** (`V1__init_schema.sql`); Hibernate runs in `validate` mode, so drift fails at startup.
- Constraints: FKs with deliberate `ON DELETE` rules (project -> tasks cascade, user deletion keeps tasks via `SET NULL`),
  `CHECK` on enum columns, unique `(organization_id, user_id)`, unique project name per org (`lower(name)`),
  unique lowercase email.
- Indexes follow the queries: `(organization_id, project_id, status)` for the board, `(organization_id, assignee_id)`,
  `(organization_id, due_date)`, `(user_id, is_read, created_at)` for notifications, `(status, id)` for the outbox poller.
- Activity log has no FK to the entity id, so history survives deletes.

## 5. Transactions and concurrency
| Problem | Solution | Test |
|---|---|---|
| Lost update (two people edit one task) | `@Version` optimistic locking + optional client `version` -> 409 | `concurrentUpdatesWithSameVersionExactlyOneWins` |
| Duplicate creation on retry / double-click | `Idempotency-Key`: `INSERT ... ON CONFLICT DO NOTHING` claims the key atomically; losers replay the original result | `parallelRetriesWithSameIdempotencyKeyCreateExactlyOneTask` |
| Event lost or emitted for a rolled-back change | **Transactional outbox**: event row written in the same tx as the change | `assignmentFlowsThroughOutboxIntoNotifications` |
| Multiple workers double-processing events | `SELECT ... FOR UPDATE SKIP LOCKED` batch claiming | `parallelOutboxWorkersProcessEachEventExactlyOnce` |
| Audit row without the change (or vice versa) | `ActivityService` uses `Propagation.MANDATORY`: it can only run inside the business transaction | n/a |
| Duplicate registration race | unique constraint; `DataIntegrityViolationException` -> 409 | n/a |

Outbox delivery is **at-least-once** with 5 attempts then `FAILED` (parked, `last_error` kept). Handlers must therefore be
idempotent; today the only handler creates a notification. A production hardening step would be per-event transactions
or a dedicated queue (Kafka/SQS) once event volume justifies it.

`spring.jpa.open-in-view=false`: no lazy loading from controllers; entities hold plain foreign-key ids, which also avoids N+1 queries.

## 6. API design
- Layering: controller (HTTP + validation) -> service (transactions, authorization, rules) -> repository.
- Paging/sorting is validated against a **whitelist** (`PageRequests`), so clients cannot sort by `passwordHash`; a secondary `id` sort keeps pages stable.
- Search uses JPA Criteria `Specification`s; user input is `LIKE`-escaped so `%` and `_` are literals.
- Central `GlobalExceptionHandler`: consistent JSON errors, no stack traces leaked, framework errors keep their status (405, 415...).

## 6b. Realtime updates (WebSocket)
Browsers get instant updates over one WebSocket per tab at `/api/ws` (plain WebSocket on Tomcat, no STOMP).

- **Signals, not data.** The server pushes `{orgId, entity, entityId, action, actorId}` and the client refetches through
  the normal REST API. Tenant isolation therefore stays in one place (`TenantAccessService`): the socket cannot leak
  anything REST would refuse.
- **Emitted after commit.** `ActivityService.record` (already `MANDATORY` inside every business transaction) publishes an
  `OrgChangedEvent`; `RealtimeService` handles it with `@TransactionalEventListener(AFTER_COMMIT)`. A rolled-back change
  is never announced, and a client that refetches on a signal always sees the committed state. The same pattern pushes
  `notification` signals when the outbox worker creates a notification.
- **Authentication.** The JWT is sent as the first frame (`AUTH <jwt>`), never in the URL (URLs end up in proxy logs).
  Sockets that do not authenticate within 5 s are closed. Subscribing (`SUB <orgId>`) checks membership in the database;
  non-members get the same `not_found` error as for a nonexistent org.
- **Revocation.** Removing a member publishes `MembershipRevokedEvent`, which drops their subscriptions immediately.
  Sockets are closed when the JWT expires (close code 4401).
- **Resilience.** Client reconnects with exponential backoff and jitter, resubscribes, and refetches after every
  reconnect (events may have been missed). Pings every 25 s keep proxies from cutting idle sockets; the server drops
  sockets silent for 90 s. Slow consumers are bounded (5 s send limit, 64 KB buffer) and fan-out runs on virtual
  threads so a slow browser never delays the request that caused the change.
- **Limits.** 10 sockets per user, 20 org subscriptions per socket, 8 KB frames (Tomcat default).
- **Known limitation: single instance.** Connection state is in memory, so a change is pushed only to sockets on the
  instance that handled the request. Before running more than one backend instance, add a cross-instance fan-out
  (PostgreSQL `LISTEN/NOTIFY` fits this stack without new infrastructure; Redis pub/sub is the usual alternative)
  or use sticky routing. Delivery is best effort, not guaranteed: the REST API is the source of truth and the
  60 s notification poll and refetch-on-reconnect cover gaps.

## 7. Testing strategy
- **Unit** (Mockito): services, access rules, auth, outbox processor, paging.
- **Controller** (standalone MockMvc + real exception handler + bean validation): status codes and payloads without a DB.
- **Integration** (Testcontainers PostgreSQL 17 + full security chain): auth flow, **tenant isolation**, RBAC matrix,
  search/filter, outbox -> notification, cascade deletes, and three **concurrency** scenarios.
  They auto-skip when Docker is not available.

## 8. Operations
- `RequestIdFilter`: `X-Request-Id` in/out, in every log line via MDC, plus one access-log line per request with duration.
- Actuator liveness/readiness probes (used by the Docker `HEALTHCHECK`).
- 12-factor config: DB, JWT secret, CORS origin, port all come from environment variables.
- Multi-stage Docker builds, non-root runtime user, compose stack, GitHub Actions (backend verify with Testcontainers, frontend build+test, image build + smoke test).

## 9. Interview talking points
1. "How do you prevent cross-tenant access?" -> the three layers above, 404-not-403, and the dedicated isolation tests.
2. "What if two users edit the same task?" -> optimistic locking, demo the 409 test.
3. "How do you guarantee notifications aren't lost?" -> transactional outbox + SKIP LOCKED workers, at-least-once semantics.
4. "Why check roles from the DB, not the JWT?" -> immediate revocation vs. a small per-request query (cacheable later).
5. "What would you change at 100x scale?" -> RLS, read replicas, keyset pagination, a real broker, cached memberships, refresh-token rotation.

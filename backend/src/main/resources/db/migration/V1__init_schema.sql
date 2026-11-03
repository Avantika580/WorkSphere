-- WorkSphere schema v1. Every tenant-owned table carries organization_id.

CREATE TABLE users (
    id            BIGSERIAL PRIMARY KEY,
    email         VARCHAR(255) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    full_name     VARCHAR(100) NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_users_email UNIQUE (email),
    CONSTRAINT ck_users_email_lower CHECK (email = lower(email))
);

CREATE TABLE organizations (
    id         BIGSERIAL PRIMARY KEY,
    name       VARCHAR(100) NOT NULL,
    created_by BIGINT       NOT NULL REFERENCES users (id),
    created_at TIMESTAMPTZ  NOT NULL
);

CREATE TABLE memberships (
    id              BIGSERIAL PRIMARY KEY,
    organization_id BIGINT      NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    user_id         BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    role            VARCHAR(20) NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_membership UNIQUE (organization_id, user_id),
    CONSTRAINT ck_membership_role CHECK (role IN ('OWNER', 'ADMIN', 'MEMBER'))
);
CREATE INDEX idx_memberships_user ON memberships (user_id);

CREATE TABLE projects (
    id              BIGSERIAL PRIMARY KEY,
    organization_id BIGINT       NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    name            VARCHAR(100) NOT NULL,
    description     VARCHAR(500),
    created_at      TIMESTAMPTZ  NOT NULL,
    version         BIGINT       NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_projects_org_name ON projects (organization_id, lower(name));
CREATE INDEX idx_projects_org_created ON projects (organization_id, created_at DESC);

CREATE TABLE tasks (
    id              BIGSERIAL PRIMARY KEY,
    organization_id BIGINT       NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    project_id      BIGINT       NOT NULL REFERENCES projects (id) ON DELETE CASCADE,
    title           VARCHAR(200) NOT NULL,
    description     VARCHAR(2000),
    status          VARCHAR(20)  NOT NULL,
    priority        VARCHAR(20)  NOT NULL,
    due_date        DATE,
    assignee_id     BIGINT REFERENCES users (id) ON DELETE SET NULL,
    created_by      BIGINT       NOT NULL REFERENCES users (id),
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL,
    version         BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT ck_tasks_status CHECK (status IN ('TODO', 'IN_PROGRESS', 'DONE')),
    CONSTRAINT ck_tasks_priority CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'URGENT'))
);
CREATE INDEX idx_tasks_org_project_status ON tasks (organization_id, project_id, status);
CREATE INDEX idx_tasks_org_assignee ON tasks (organization_id, assignee_id);
CREATE INDEX idx_tasks_org_due ON tasks (organization_id, due_date);

CREATE TABLE comments (
    id              BIGSERIAL PRIMARY KEY,
    organization_id BIGINT        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    task_id         BIGINT        NOT NULL REFERENCES tasks (id) ON DELETE CASCADE,
    author_id       BIGINT        NOT NULL REFERENCES users (id),
    body            VARCHAR(2000) NOT NULL,
    created_at      TIMESTAMPTZ   NOT NULL
);
CREATE INDEX idx_comments_task ON comments (task_id, created_at);

-- Append-only audit trail. No FK on entity_id so history survives deletes.
CREATE TABLE activity_logs (
    id              BIGSERIAL PRIMARY KEY,
    organization_id BIGINT       NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    actor_id        BIGINT       NOT NULL REFERENCES users (id),
    entity_type     VARCHAR(30)  NOT NULL,
    entity_id       BIGINT       NOT NULL,
    action          VARCHAR(50)  NOT NULL,
    details         VARCHAR(500),
    created_at      TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_activity_org_created ON activity_logs (organization_id, created_at DESC);
CREATE INDEX idx_activity_entity ON activity_logs (organization_id, entity_type, entity_id, created_at DESC);

CREATE TABLE notifications (
    id              BIGSERIAL PRIMARY KEY,
    user_id         BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    organization_id BIGINT       NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    message         VARCHAR(500) NOT NULL,
    is_read         BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_notifications_user ON notifications (user_id, is_read, created_at DESC);

-- Transactional outbox: written in the same transaction as the business change,
-- processed asynchronously with FOR UPDATE SKIP LOCKED.
CREATE TABLE domain_events (
    id              BIGSERIAL PRIMARY KEY,
    event_type      VARCHAR(50)  NOT NULL,
    organization_id BIGINT       NOT NULL,
    actor_id        BIGINT       NOT NULL,
    target_user_id  BIGINT,
    aggregate_id    BIGINT       NOT NULL,
    message         VARCHAR(500) NOT NULL,
    status          VARCHAR(20)  NOT NULL,
    attempts        INTEGER      NOT NULL DEFAULT 0,
    last_error      VARCHAR(500),
    created_at      TIMESTAMPTZ  NOT NULL,
    processed_at    TIMESTAMPTZ,
    CONSTRAINT ck_event_status CHECK (status IN ('PENDING', 'PROCESSED', 'FAILED'))
);
CREATE INDEX idx_events_pending ON domain_events (status, id);

-- Idempotency for retried POSTs (Idempotency-Key header).
CREATE TABLE idempotency_keys (
    id            BIGSERIAL PRIMARY KEY,
    user_id       BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    idem_key      VARCHAR(100) NOT NULL,
    resource_type VARCHAR(30)  NOT NULL,
    resource_id   BIGINT,
    created_at    TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_idempotency UNIQUE (user_id, idem_key)
);
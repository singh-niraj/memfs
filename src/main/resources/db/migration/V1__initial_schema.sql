-- =============================================================================
-- V1: Initial schema for In-Memory File Storage System
-- =============================================================================

-- Enum types
CREATE TYPE node_type AS ENUM ('FILE', 'DIRECTORY', 'SYMBOLIC_LINK', 'HARD_LINK');

-- =============================================================================
-- Core node table (files + directories, adjacency list model)
-- =============================================================================
CREATE TABLE file_system_nodes (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    name            VARCHAR(255)    NOT NULL,
    absolute_path   TEXT            NOT NULL UNIQUE,
    node_type       node_type       NOT NULL,
    parent_id       UUID            REFERENCES file_system_nodes(id) ON DELETE CASCADE,
    owner           VARCHAR(255)    NOT NULL,
    group_name      VARCHAR(255)    NOT NULL DEFAULT 'users',
    owner_bits      SMALLINT        NOT NULL DEFAULT 6,   -- rw-
    group_bits      SMALLINT        NOT NULL DEFAULT 4,   -- r--
    other_bits      SMALLINT        NOT NULL DEFAULT 4,   -- r--
    size_bytes      BIGINT          NOT NULL DEFAULT 0,
    checksum        VARCHAR(64),
    hidden          BOOLEAN         NOT NULL DEFAULT FALSE,
    is_deleted      BOOLEAN         NOT NULL DEFAULT FALSE,
    deleted_at      TIMESTAMPTZ,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    modified_at     TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    accessed_at     TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_name_not_blank CHECK (name <> ''),
    CONSTRAINT chk_path_absolute  CHECK (absolute_path LIKE '/%'),
    CONSTRAINT chk_bits_range     CHECK (
        owner_bits BETWEEN 0 AND 7 AND
        group_bits BETWEEN 0 AND 7 AND
        other_bits BETWEEN 0 AND 7
    )
);

-- =============================================================================
-- File content (separate table to avoid loading content on metadata-only queries)
-- =============================================================================
CREATE TABLE file_contents (
    node_id     UUID        PRIMARY KEY REFERENCES file_system_nodes(id) ON DELETE CASCADE,
    content     BYTEA       NOT NULL DEFAULT '\x',
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- =============================================================================
-- Node attributes (key-value extended attributes)
-- =============================================================================
CREATE TABLE node_attributes (
    node_id     UUID            NOT NULL REFERENCES file_system_nodes(id) ON DELETE CASCADE,
    attr_key    VARCHAR(255)    NOT NULL,
    attr_value  TEXT            NOT NULL,
    PRIMARY KEY (node_id, attr_key)
);

-- =============================================================================
-- Symbolic link targets
-- =============================================================================
CREATE TABLE symbolic_links (
    node_id     UUID    PRIMARY KEY REFERENCES file_system_nodes(id) ON DELETE CASCADE,
    target_path TEXT    NOT NULL
);

-- =============================================================================
-- Hard links (share content with a target node)
-- =============================================================================
CREATE TABLE hard_links (
    node_id         UUID    PRIMARY KEY REFERENCES file_system_nodes(id) ON DELETE CASCADE,
    target_node_id  UUID    NOT NULL REFERENCES file_system_nodes(id)
);

-- =============================================================================
-- File version history
-- =============================================================================
CREATE TABLE file_versions (
    id              UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    node_id         UUID        NOT NULL REFERENCES file_system_nodes(id) ON DELETE CASCADE,
    version_number  INT         NOT NULL,
    content         BYTEA       NOT NULL,
    checksum        VARCHAR(64) NOT NULL,
    size_bytes      BIGINT      NOT NULL,
    saved_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    saved_by        VARCHAR(255) NOT NULL,
    UNIQUE (node_id, version_number)
);

-- =============================================================================
-- Snapshots (full filesystem state stored as JSONB)
-- =============================================================================
CREATE TABLE snapshots (
    id              UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    name            VARCHAR(255) NOT NULL UNIQUE,
    description     TEXT,
    node_count      INT         NOT NULL DEFAULT 0,
    total_size_bytes BIGINT     NOT NULL DEFAULT 0,
    snapshot_data   JSONB       NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by      VARCHAR(255) NOT NULL
);

-- =============================================================================
-- File locks (persisted so they survive restarts; Redis also mirrors them)
-- =============================================================================
CREATE TABLE file_locks (
    id          UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    node_path   TEXT        NOT NULL UNIQUE,
    lock_owner  VARCHAR(255) NOT NULL,
    acquired_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    expires_at  TIMESTAMPTZ NOT NULL,
    CONSTRAINT chk_expiry_after_acquire CHECK (expires_at > acquired_at)
);

-- =============================================================================
-- Quota tracking
-- =============================================================================
CREATE TABLE quota_usage (
    identity_id     VARCHAR(255)    PRIMARY KEY,
    used_bytes      BIGINT          NOT NULL DEFAULT 0,
    limit_bytes     BIGINT          NOT NULL,
    updated_at      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_used_non_negative   CHECK (used_bytes >= 0),
    CONSTRAINT chk_limit_positive      CHECK (limit_bytes > 0)
);

-- =============================================================================
-- Audit log
-- =============================================================================
CREATE TABLE audit_log (
    id              UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    operation       VARCHAR(64) NOT NULL,
    node_path       TEXT,
    performed_by    VARCHAR(255) NOT NULL,
    performed_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    status          VARCHAR(16) NOT NULL DEFAULT 'SUCCESS',
    details         JSONB
);

-- =============================================================================
-- Indexes
-- =============================================================================
CREATE INDEX idx_nodes_parent_id    ON file_system_nodes(parent_id) WHERE is_deleted = FALSE;
CREATE INDEX idx_nodes_owner        ON file_system_nodes(owner)      WHERE is_deleted = FALSE;
CREATE INDEX idx_nodes_deleted      ON file_system_nodes(is_deleted, deleted_at);
CREATE INDEX idx_nodes_name         ON file_system_nodes(name)       WHERE is_deleted = FALSE;
CREATE INDEX idx_nodes_type         ON file_system_nodes(node_type)  WHERE is_deleted = FALSE;
CREATE INDEX idx_nodes_path_prefix  ON file_system_nodes USING btree (absolute_path text_pattern_ops);
CREATE INDEX idx_versions_node_id   ON file_versions(node_id, version_number DESC);
CREATE INDEX idx_locks_expires      ON file_locks(expires_at);
CREATE INDEX idx_audit_performed_by ON audit_log(performed_by, performed_at DESC);
CREATE INDEX idx_snapshot_data      ON snapshots USING gin (snapshot_data);

-- =============================================================================
-- Root directory bootstrap
-- =============================================================================
INSERT INTO file_system_nodes (id, name, absolute_path, node_type, parent_id, owner, group_name, owner_bits, group_bits, other_bits)
VALUES (
    '00000000-0000-0000-0000-000000000001',
    '/',
    '/',
    'DIRECTORY',
    NULL,
    'root',
    'root',
    7,
    5,
    5
);

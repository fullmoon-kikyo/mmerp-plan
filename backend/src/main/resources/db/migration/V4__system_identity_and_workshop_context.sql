CREATE TABLE sys_user (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    username VARCHAR(64) NOT NULL CHECK (username ~ '^[A-Za-z0-9][A-Za-z0-9_.-]{0,63}$'),
    username_key VARCHAR(64) GENERATED ALWAYS AS (lower(username COLLATE "C")) STORED UNIQUE,
    display_name VARCHAR(80) NOT NULL CHECK (length(btrim(display_name)) > 0),
    password_hash VARCHAR(512) NOT NULL,
    is_administrator BOOLEAN NOT NULL DEFAULT FALSE,
    created_by BIGINT REFERENCES sys_user(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version INTEGER NOT NULL DEFAULT 0 CHECK (version >= 0)
);
CREATE TABLE sys_workshop (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name VARCHAR(80) NOT NULL CHECK (length(btrim(name)) > 0),
    created_by BIGINT NOT NULL REFERENCES sys_user(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version INTEGER NOT NULL DEFAULT 0 CHECK (version >= 0)
);
CREATE TABLE sys_user_workshop (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES sys_user(id),
    workshop_id BIGINT NOT NULL REFERENCES sys_workshop(id),
    granted_by BIGINT NOT NULL REFERENCES sys_user(id),
    granted_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(user_id, workshop_id)
);
CREATE TABLE sys_session_context (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    token_hash CHAR(64) NOT NULL UNIQUE,
    user_id BIGINT NOT NULL REFERENCES sys_user(id),
    workshop_id BIGINT REFERENCES sys_workshop(id),
    version INTEGER NOT NULL DEFAULT 0 CHECK (version >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE sys_audit (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor_id BIGINT NOT NULL REFERENCES sys_user(id),
    action VARCHAR(40) NOT NULL CHECK(action IN ('ADMIN_INITIALIZED','USER_CREATED','WORKSHOP_CREATED','WORKSHOP_GRANTED','WORKSHOP_SWITCHED','LOGIN','LOGOUT')),
    subject_user_id BIGINT REFERENCES sys_user(id),
    from_workshop_id BIGINT REFERENCES sys_workshop(id),
    to_workshop_id BIGINT REFERENCES sys_workshop(id),
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX ix_sys_user_workshop_user ON sys_user_workshop(user_id, workshop_id);
CREATE INDEX ix_sys_audit_time ON sys_audit(id DESC);

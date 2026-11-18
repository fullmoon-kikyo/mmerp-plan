CREATE TABLE sys_department (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    parent_id BIGINT REFERENCES sys_department(id),
    name VARCHAR(80) NOT NULL CHECK(length(btrim(name))>0),
    sort_order INTEGER NOT NULL DEFAULT 0 CHECK(sort_order>=0),
    version INTEGER NOT NULL DEFAULT 0 CHECK(version>=0),
    created_by BIGINT NOT NULL REFERENCES sys_user(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE NULLS NOT DISTINCT(parent_id,name),
    CHECK(parent_id IS NULL OR parent_id<>id)
);
ALTER TABLE sys_user ADD COLUMN department_id BIGINT REFERENCES sys_department(id);
CREATE INDEX ix_sys_user_department ON sys_user(department_id);
CREATE TABLE sys_role (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    role_key VARCHAR(64) NOT NULL UNIQUE CHECK(role_key ~ '^[a-z][a-z0-9_-]{0,63}$' AND role_key NOT IN ('system-admin','system-user','system-management')),
    name VARCHAR(80) NOT NULL UNIQUE CHECK(length(btrim(name))>0),
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    version INTEGER NOT NULL DEFAULT 0 CHECK(version>=0),
    created_by BIGINT NOT NULL REFERENCES sys_user(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE sys_role_permission (
    role_id BIGINT NOT NULL REFERENCES sys_role(id),
    permission_code VARCHAR(80) NOT NULL,
    PRIMARY KEY(role_id,permission_code)
);
CREATE TABLE sys_user_role (
    user_id BIGINT NOT NULL REFERENCES sys_user(id),
    role_id BIGINT NOT NULL REFERENCES sys_role(id),
    assigned_by BIGINT NOT NULL REFERENCES sys_user(id),
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY(user_id,role_id)
);
CREATE TABLE sys_setting (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    setting_key VARCHAR(80) NOT NULL UNIQUE CHECK(setting_key ~ '^[a-z][a-z0-9_.-]{0,79}$'),
    name VARCHAR(80) NOT NULL CHECK(length(btrim(name))>0),
    value VARCHAR(1024) NOT NULL,
    built_in BOOLEAN NOT NULL DEFAULT FALSE,
    version INTEGER NOT NULL DEFAULT 0 CHECK(version>=0),
    created_by BIGINT REFERENCES sys_user(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
INSERT INTO sys_setting(setting_key,name,value,built_in) VALUES ('app.name','系统名称','模具车间 ERP/MES',TRUE);
ALTER TABLE sys_audit DROP CONSTRAINT sys_audit_action_check;
ALTER TABLE sys_audit ADD CONSTRAINT sys_audit_action_check CHECK(action IN (
 'ADMIN_INITIALIZED','USER_CREATED','WORKSHOP_CREATED','WORKSHOP_GRANTED','WORKSHOP_SWITCHED','LOGIN','LOGOUT',
 'DEPARTMENT_CREATED','DEPARTMENT_UPDATED','DEPARTMENT_DELETED','USER_DEPARTMENT_CHANGED',
 'ROLE_CREATED','ROLE_UPDATED','ROLE_DELETED','USER_ROLES_CHANGED','SETTING_CREATED','SETTING_UPDATED','SETTING_DELETED'));
ALTER TABLE sys_audit ADD COLUMN target_type VARCHAR(32);
ALTER TABLE sys_audit ADD COLUMN target_id BIGINT;
ALTER TABLE sys_audit ADD COLUMN detail_json JSONB;

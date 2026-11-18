CREATE TABLE sys_wf_definition (
 id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 workshop_id BIGINT NOT NULL REFERENCES sys_workshop(id),
 business_type VARCHAR(64) NOT NULL CHECK(business_type ~ '^[A-Z][A-Z0-9_]{0,63}$'),
 name VARCHAR(80) NOT NULL CHECK(length(btrim(name))>0),
 revision INTEGER NOT NULL CHECK(revision>0),
 enabled BOOLEAN NOT NULL,
 nodes JSONB NOT NULL CHECK(nodes->>'schemaVersion'='1'),
 version INTEGER NOT NULL DEFAULT 0 CHECK(version>=0),
 created_by BIGINT NOT NULL REFERENCES sys_user(id),
 created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE(workshop_id,business_type,revision)
);
CREATE UNIQUE INDEX ux_wf_definition_active ON sys_wf_definition(workshop_id,business_type) WHERE enabled;
CREATE TABLE sys_wf_instance (
 id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 workshop_id BIGINT NOT NULL REFERENCES sys_workshop(id),
 definition_id BIGINT NOT NULL REFERENCES sys_wf_definition(id),
 business_type VARCHAR(64) NOT NULL,
 business_id BIGINT NOT NULL CHECK(business_id>0),
 business_version INTEGER NOT NULL CHECK(business_version>=0),
 summary VARCHAR(200) NOT NULL CHECK(length(btrim(summary))>0),
 status VARCHAR(20) NOT NULL CHECK(status IN ('IN_PROGRESS','APPROVED','REJECTED')),
 current_node INTEGER NOT NULL DEFAULT 0 CHECK(current_node>=0),
 snapshot JSONB NOT NULL CHECK(snapshot->>'schemaVersion'='1'),
 applicant_id BIGINT NOT NULL REFERENCES sys_user(id),
 request_key UUID NOT NULL,
 payload_hash CHAR(64) NOT NULL,
 version INTEGER NOT NULL DEFAULT 0 CHECK(version>=0),
 created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
 completed_at TIMESTAMPTZ,
 UNIQUE(workshop_id,request_key)
);
CREATE UNIQUE INDEX ux_wf_instance_pending_business ON sys_wf_instance(workshop_id,business_type,business_id) WHERE status='IN_PROGRESS';
CREATE INDEX ix_wf_instance_applicant ON sys_wf_instance(workshop_id,applicant_id,id DESC);
CREATE TABLE sys_wf_task (
 id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 instance_id BIGINT NOT NULL REFERENCES sys_wf_instance(id),
 node_index INTEGER NOT NULL CHECK(node_index>=0),
 node_key VARCHAR(64) NOT NULL,
 node_name VARCHAR(80) NOT NULL,
 assignee_id BIGINT NOT NULL REFERENCES sys_user(id),
 assignee_name VARCHAR(80) NOT NULL,
 status VARCHAR(20) NOT NULL CHECK(status IN ('WAITING','PENDING','APPROVED','REJECTED','TRANSFERRED','SKIPPED')),
 actual_approver_id BIGINT REFERENCES sys_user(id),
 claimed_at TIMESTAMPTZ,
 completed_at TIMESTAMPTZ,
 transfer_from BIGINT REFERENCES sys_wf_task(id),
 version INTEGER NOT NULL DEFAULT 0 CHECK(version>=0),
 created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX ux_wf_task_seat ON sys_wf_task(instance_id,node_index,assignee_id) WHERE status IN ('WAITING','PENDING','APPROVED','REJECTED');
CREATE INDEX ix_wf_task_assignee ON sys_wf_task(assignee_id,status,id DESC);
CREATE TABLE sys_wf_record (
 id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 workshop_id BIGINT NOT NULL REFERENCES sys_workshop(id),
 instance_id BIGINT NOT NULL REFERENCES sys_wf_instance(id),
 task_id BIGINT REFERENCES sys_wf_task(id),
 action VARCHAR(12) NOT NULL CHECK(action IN ('START','APPROVE','REJECT','TRANSFER')),
 actor_id BIGINT NOT NULL REFERENCES sys_user(id),
 actor_name VARCHAR(80) NOT NULL,
 node_key VARCHAR(64),
 target_user_id BIGINT REFERENCES sys_user(id),
 comment VARCHAR(1000) NOT NULL DEFAULT '',
 request_key UUID NOT NULL,
 payload_hash CHAR(64) NOT NULL,
 result_json JSONB NOT NULL CHECK(result_json->>'schemaVersion'='1'),
 created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE(workshop_id,request_key)
);
CREATE INDEX ix_wf_record_instance ON sys_wf_record(instance_id,id);
CREATE FUNCTION protect_workflow_record() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'workflow records are append only' USING ERRCODE='23514'; END $$;
CREATE TRIGGER protect_workflow_record BEFORE UPDATE OR DELETE ON sys_wf_record FOR EACH ROW EXECUTE FUNCTION protect_workflow_record();
ALTER TABLE sys_role ADD CONSTRAINT ck_sys_role_workflow_identity CHECK(role_key <> 'workflow-user');

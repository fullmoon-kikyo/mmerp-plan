-- Retire workshop-based authorization without rewriting historical business facts.
-- Resolve ambiguous historical namespaces explicitly before applying this upgrade.
DO $$
BEGIN
 IF EXISTS (SELECT 1 FROM sys_wf_definition GROUP BY business_type,revision HAVING count(*)>1) THEN
  RAISE EXCEPTION 'Role-only upgrade blocked: conflicting historical workflow revisions';
 END IF;
 IF EXISTS (SELECT 1 FROM sys_wf_definition WHERE enabled GROUP BY business_type HAVING count(*)>1) THEN
  RAISE EXCEPTION 'Role-only upgrade blocked: multiple enabled workflow definitions for one business type';
 END IF;
 IF EXISTS (SELECT 1 FROM sys_wf_instance GROUP BY request_key HAVING count(*)>1)
    OR EXISTS (SELECT 1 FROM sys_wf_record GROUP BY request_key HAVING count(*)>1) THEN
  RAISE EXCEPTION 'Role-only upgrade blocked: conflicting historical workflow request keys';
 END IF;
 IF EXISTS (SELECT 1 FROM sys_wf_instance WHERE status='IN_PROGRESS' GROUP BY business_type,business_id HAVING count(*)>1) THEN
  RAISE EXCEPTION 'Role-only upgrade blocked: multiple active approvals for one business record';
 END IF;
END $$;

ALTER TABLE sys_wf_definition ALTER COLUMN workshop_id DROP NOT NULL;
ALTER TABLE sys_wf_instance ALTER COLUMN workshop_id DROP NOT NULL;
ALTER TABLE sys_wf_record ALTER COLUMN workshop_id DROP NOT NULL;

ALTER TABLE sys_wf_definition DROP CONSTRAINT sys_wf_definition_workshop_id_business_type_revision_key;
ALTER TABLE sys_wf_definition ADD CONSTRAINT uq_wf_definition_revision UNIQUE(business_type,revision);
DROP INDEX ux_wf_definition_active;
CREATE UNIQUE INDEX ux_wf_definition_active ON sys_wf_definition(business_type) WHERE enabled;

ALTER TABLE sys_wf_instance DROP CONSTRAINT sys_wf_instance_workshop_id_request_key_key;
ALTER TABLE sys_wf_instance ADD CONSTRAINT uq_wf_instance_request UNIQUE(request_key);
DROP INDEX ux_wf_instance_pending_business;
CREATE UNIQUE INDEX ux_wf_instance_pending_business ON sys_wf_instance(business_type,business_id) WHERE status='IN_PROGRESS';
DROP INDEX ix_wf_instance_applicant;
CREATE INDEX ix_wf_instance_applicant ON sys_wf_instance(applicant_id,id DESC);

ALTER TABLE sys_wf_record DROP CONSTRAINT sys_wf_record_workshop_id_request_key_key;
ALTER TABLE sys_wf_record ADD CONSTRAINT uq_wf_record_request UNIQUE(request_key);

COMMENT ON COLUMN sys_wf_definition.workshop_id IS 'Legacy source before V8; new definitions leave NULL; not an authorization scope';
COMMENT ON COLUMN sys_wf_instance.workshop_id IS 'Legacy source before V8; retained for history and original START retry hash only';
COMMENT ON COLUMN sys_wf_record.workshop_id IS 'Legacy source before V8; immutable historical records retained; new records leave NULL';
COMMENT ON TABLE sys_workshop IS 'Legacy metadata retained after V8; no formal workshop management or authorization';
COMMENT ON TABLE sys_user_workshop IS 'Legacy grants retained after V8; not used for formal access decisions';
COMMENT ON TABLE sys_session_context IS 'Legacy session contexts retained after V8; new sessions do not create or read them';

DELETE FROM sys_role_permission WHERE permission_code LIKE 'sys:workshop:%';

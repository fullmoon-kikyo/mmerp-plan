-- V8 is already executed. Do not infer a shared definition lineage from unrelated
-- legacy workshop revisions, even when their revision numbers do not collide.
DO $$
BEGIN
 IF EXISTS (
  SELECT 1 FROM sys_wf_definition
  WHERE workshop_id IS NOT NULL
  GROUP BY business_type HAVING count(DISTINCT workshop_id)>1
 ) THEN
  RAISE EXCEPTION 'Role-only upgrade blocked: ambiguous legacy workflow definition lineages';
 END IF;
 IF EXISTS (
  SELECT 1 FROM sys_wf_definition enabled
  WHERE enabled.enabled AND EXISTS (
   SELECT 1 FROM sys_wf_definition newer
   WHERE newer.business_type=enabled.business_type AND newer.revision>enabled.revision
  )
 ) THEN
  RAISE EXCEPTION 'Role-only upgrade blocked: enabled workflow revision is not the latest';
 END IF;
END $$;

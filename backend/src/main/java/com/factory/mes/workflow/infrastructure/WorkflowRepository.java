package com.factory.mes.workflow.infrastructure;

import com.factory.mes.workflow.dto.WorkflowDtos.*;
import com.factory.mes.workflow.dto.WorkflowDtos.Record;
import com.factory.mes.workflow.contract.WfInstance;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;
import java.util.List;
import java.time.Instant;
import java.util.UUID;

@Repository
public class WorkflowRepository {
 public record InstanceRow(long id,long definitionId,String businessType,long businessId,int businessVersion,String summary,String status,int node,long applicant,int version,Snapshot snapshot,Instant createdAt,String payloadHash) {
  public Instance view(){return new Instance(Long.toString(id),businessType,Long.toString(businessId),summary,status,node,snapshot.revision(),version,createdAt);}
  public WfInstance callback(){return new WfInstance(id,businessType,businessId,businessVersion,applicant,snapshot.revision(),status);}
 }
 public record TaskRow(Task view,int nodeIndex) {}
 public record SavedAction(long actor,long instanceId,Long taskId,String hash,ActionResult result,Long legacyWorkshopId) {}
 private final JdbcTemplate jdbc;
 private final ObjectMapper json;
 public WorkflowRepository(JdbcTemplate jdbc,ObjectMapper json){this.jdbc=jdbc;this.json=json;}
 public String encode(Object value){return json.writeValueAsString(value);}
 public void lockDefinition(String type){jdbc.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?,0))",Object.class,"workflow-definition:"+type);}
 public void lockRequest(UUID key){jdbc.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?,0))",Object.class,"workflow-command:"+key);}
 private Definition mapDefinition(java.sql.ResultSet rs,int n) throws java.sql.SQLException {return new Definition(rs.getString("id"),rs.getString("name"),rs.getString("business_type"),rs.getInt("revision"),rs.getBoolean("enabled"),rs.getInt("version"),json.readValue(rs.getString("nodes"),DefinitionNodes.class).nodes());}
 public Definition definition(long id){return jdbc.query("SELECT * FROM sys_wf_definition WHERE id=?",this::mapDefinition,id).stream().findFirst().orElse(null);}
 public Definition latest(String type){return jdbc.query("SELECT * FROM sys_wf_definition WHERE business_type=? ORDER BY revision DESC LIMIT 1",this::mapDefinition,type).stream().findFirst().orElse(null);}
 public DefinitionPage definitions(String query,int page,int size){
  String where=" WHERE (position(? IN d.name)>0 OR position(? IN d.business_type)>0) AND NOT EXISTS(SELECT 1 FROM sys_wf_definition newer WHERE newer.business_type=d.business_type AND newer.revision>d.revision)";
  long total=jdbc.queryForObject("SELECT count(*) FROM sys_wf_definition d"+where,Long.class,query,query);
  var rows=jdbc.query("SELECT d.* FROM sys_wf_definition d"+where+" ORDER BY d.id DESC LIMIT ? OFFSET ?",this::mapDefinition,query,query,size,(long)(page-1)*size);return new DefinitionPage(rows,total,page,size);
 }
 public Definition saveDefinition(long actor,DefinitionWrite input,Definition previous){
  if(previous!=null)jdbc.update("UPDATE sys_wf_definition SET enabled=FALSE,version=version+1 WHERE id=?",Long.parseLong(previous.id()));
  long id=jdbc.queryForObject("INSERT INTO sys_wf_definition(business_type,name,revision,enabled,nodes,created_by) VALUES (?,?,?,?,?::jsonb,?) RETURNING id",Long.class,input.businessType(),input.name().strip(),previous==null?1:previous.revision()+1,input.enabled(),encode(new DefinitionNodes(1,input.nodes())),actor);return definition(id);
 }
 public boolean referencesRole(long role){return jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM sys_wf_definition WHERE nodes->'nodes' @> ?::jsonb)",Boolean.class,"[{\"roleId\":\""+role+"\"}]");}
 private InstanceRow mapInstance(java.sql.ResultSet r,int n)throws java.sql.SQLException{return new InstanceRow(r.getLong("id"),r.getLong("definition_id"),r.getString("business_type"),r.getLong("business_id"),r.getInt("business_version"),r.getString("summary"),r.getString("status"),r.getInt("current_node"),r.getLong("applicant_id"),r.getInt("version"),json.readValue(r.getString("snapshot"),Snapshot.class),r.getTimestamp("created_at").toInstant(),r.getString("payload_hash"));}
 public InstanceRow instance(long id,boolean lock){return jdbc.query("SELECT * FROM sys_wf_instance WHERE id=?"+(lock?" FOR UPDATE":""),this::mapInstance,id).stream().findFirst().orElse(null);}
 public InstanceRow insertInstance(long actor,Definition def,StartRequest input,Snapshot snapshot,String hash){
  long id=jdbc.queryForObject("INSERT INTO sys_wf_instance(definition_id,business_type,business_id,business_version,summary,status,snapshot,applicant_id,request_key,payload_hash) VALUES (?,?,?,?,?,'IN_PROGRESS',?::jsonb,?,?,?) RETURNING id",Long.class,Long.parseLong(def.id()),def.businessType(),input.businessId(),input.businessVersion(),input.summary(),encode(snapshot),actor,input.requestKey(),hash);return instance(id,false);
 }
 public void insertTask(long instance,int node,NodeSnapshot config,Member member,Long from){jdbc.update("INSERT INTO sys_wf_task(instance_id,node_index,node_key,node_name,assignee_id,assignee_name,status,transfer_from) VALUES (?,?,?,?,?,?,?,?)",instance,node,config.key(),config.name(),Long.parseLong(member.id()),member.name(),node==0 && from==null?"PENDING":from!=null?"PENDING":"WAITING",from);}
 private TaskRow mapTask(java.sql.ResultSet r,int n)throws java.sql.SQLException{return new TaskRow(new Task(r.getString("id"),r.getString("instance_id"),r.getString("node_key"),r.getString("node_name"),r.getString("assignee_id"),r.getString("assignee_name"),TaskState.valueOf(r.getString("status")),r.getInt("version"),r.getString("summary"),r.getString("business_type"),r.getTimestamp("created_at").toInstant(),r.getTimestamp("completed_at")==null?null:r.getTimestamp("completed_at").toInstant()),r.getInt("node_index"));}
 private static final String TASK_SELECT="SELECT t.*,i.summary,i.business_type FROM sys_wf_task t JOIN sys_wf_instance i ON i.id=t.instance_id";
 public TaskRow task(long id){return jdbc.query(TASK_SELECT+" WHERE t.id=?",this::mapTask,id).stream().findFirst().orElse(null);}
 public List<TaskRow> tasks(long instance){return jdbc.query(TASK_SELECT+" WHERE t.instance_id=? ORDER BY t.id",this::mapTask,instance);}
 public TaskPage taskPage(long actor,String box,String query,int page,int size){String filter=" WHERE t.assignee_id=? AND "+(box.equals("PENDING")?"t.status='PENDING'":"t.status IN ('APPROVED','REJECTED','TRANSFERRED')")+" AND position(? IN i.summary)>0";long total=jdbc.queryForObject("SELECT count(*) FROM sys_wf_task t JOIN sys_wf_instance i ON i.id=t.instance_id"+filter,Long.class,actor,query);var items=jdbc.query(TASK_SELECT+filter+" ORDER BY t.id DESC LIMIT ? OFFSET ?",this::mapTask,actor,query,size,(long)(page-1)*size).stream().map(TaskRow::view).toList();return new TaskPage(items,total,page,size);}
 public InstancePage instancePage(long actor,String query,int page,int size){String filter=" WHERE applicant_id=? AND position(? IN summary)>0";long total=jdbc.queryForObject("SELECT count(*) FROM sys_wf_instance"+filter,Long.class,actor,query);return new InstancePage(jdbc.query("SELECT * FROM sys_wf_instance"+filter+" ORDER BY id DESC LIMIT ? OFFSET ?",this::mapInstance,actor,query,size,(long)(page-1)*size).stream().map(InstanceRow::view).toList(),total,page,size);}
 public void finishTask(long task,long actor,String state){jdbc.update("UPDATE sys_wf_task SET status=?,actual_approver_id=?,claimed_at=CURRENT_TIMESTAMP,completed_at=CURRENT_TIMESTAMP,version=version+1 WHERE id=?",state,actor,task);}
 public void skipTasks(long instance,Integer node){jdbc.update("UPDATE sys_wf_task SET status='SKIPPED',completed_at=CURRENT_TIMESTAMP,version=version+1 WHERE instance_id=? AND status IN ('WAITING','PENDING')"+(node==null?"":" AND node_index=?"),node==null?new Object[]{instance}:new Object[]{instance,node});}
 public void activate(long instance,int node){jdbc.update("UPDATE sys_wf_task SET status='PENDING',version=version+1 WHERE instance_id=? AND node_index=? AND status='WAITING'",instance,node);}
 public void updateInstance(long instance,String state,int node){jdbc.update("UPDATE sys_wf_instance SET status=?,current_node=?,version=version+1,completed_at=CASE WHEN ?='IN_PROGRESS' THEN NULL ELSE CURRENT_TIMESTAMP END WHERE id=?",state,node,state,instance);}
 public SavedAction savedAction(UUID key){return jdbc.query("SELECT r.actor_id,r.instance_id,r.task_id,r.payload_hash,r.result_json,i.workshop_id AS legacy_workshop_id FROM sys_wf_record r JOIN sys_wf_instance i ON i.id=r.instance_id WHERE r.request_key=?",(r,n)->new SavedAction(r.getLong("actor_id"),r.getLong("instance_id"),r.getObject("task_id",Long.class),r.getString("payload_hash"),json.readValue(r.getString("result_json"),StoredResult.class).result(),r.getObject("legacy_workshop_id",Long.class)),key).stream().findFirst().orElse(null);}
 public void record(long instance,Long task,String action,long actor,String actorName,String node,Long target,String comment,UUID key,String hash,ActionResult result){jdbc.update("INSERT INTO sys_wf_record(instance_id,task_id,action,actor_id,actor_name,node_key,target_user_id,comment,request_key,payload_hash,result_json) VALUES (?,?,?,?,?,?,?,?,?,?,?::jsonb)",instance,task,action,actor,actorName,node,target,comment,key,hash,encode(new StoredResult(1,result)));}
 public List<Record> records(long instance){return jdbc.query("SELECT * FROM sys_wf_record WHERE instance_id=? ORDER BY id",(r,n)->new Record(r.getString("id"),r.getString("action"),r.getString("actor_id"),r.getString("actor_name"),r.getString("node_key"),r.getString("task_id"),r.getString("target_user_id"),r.getString("comment"),r.getTimestamp("created_at").toInstant()),instance);}
}

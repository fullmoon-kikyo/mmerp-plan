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
 public record InstanceRow(long id,long workshopId,long definitionId,String businessType,long businessId,int businessVersion,String summary,String status,int node,long applicant,int version,Snapshot snapshot,Instant createdAt,String payloadHash) {
  public Instance view(){return new Instance(Long.toString(id),businessType,Long.toString(businessId),summary,status,node,snapshot.revision(),version,createdAt);}
  public WfInstance callback(){return new WfInstance(id,workshopId,businessType,businessId,businessVersion,applicant,snapshot.revision(),status);}
 }
 public record TaskRow(Task view,int nodeIndex) {}
 public record SavedAction(long actor,long instanceId,Long taskId,String hash,ActionResult result) {}
 private final JdbcTemplate jdbc;
 private final ObjectMapper json;
 public WorkflowRepository(JdbcTemplate jdbc,ObjectMapper json){this.jdbc=jdbc;this.json=json;}
 public String encode(Object value){return json.writeValueAsString(value);}
 public void lockDefinition(long workshop,String type){jdbc.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?,0))",Object.class,"workflow-definition:"+workshop+":"+type);}
 public void lockRequest(long workshop,UUID key){jdbc.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?,0))",Object.class,"workflow-command:"+workshop+":"+key);}
 private Definition definition(java.sql.ResultSet rs,int n) throws java.sql.SQLException {return new Definition(rs.getString("id"),rs.getString("name"),rs.getString("business_type"),rs.getInt("revision"),rs.getBoolean("enabled"),rs.getInt("version"),json.readValue(rs.getString("nodes"),DefinitionNodes.class).nodes());}
 public Definition definition(long id,long workshop){return jdbc.query("SELECT * FROM sys_wf_definition WHERE id=? AND workshop_id=?",this::definition,id,workshop).stream().findFirst().orElse(null);}
 public Definition latest(long workshop,String type){return jdbc.query("SELECT * FROM sys_wf_definition WHERE workshop_id=? AND business_type=? ORDER BY revision DESC LIMIT 1",this::definition,workshop,type).stream().findFirst().orElse(null);}
 public DefinitionPage definitions(long workshop,String query,int page,int size){
  String where=" WHERE d.workshop_id=? AND (position(? IN d.name)>0 OR position(? IN d.business_type)>0) AND NOT EXISTS(SELECT 1 FROM sys_wf_definition newer WHERE newer.workshop_id=d.workshop_id AND newer.business_type=d.business_type AND newer.revision>d.revision)";
  long total=jdbc.queryForObject("SELECT count(*) FROM sys_wf_definition d"+where,Long.class,workshop,query,query);
  var rows=jdbc.query("SELECT d.* FROM sys_wf_definition d"+where+" ORDER BY d.id DESC LIMIT ? OFFSET ?",this::definition,workshop,query,query,size,(long)(page-1)*size);return new DefinitionPage(rows,total,page,size);
 }
 public Definition saveDefinition(long workshop,long actor,DefinitionWrite input,Definition previous){
  if(previous!=null)jdbc.update("UPDATE sys_wf_definition SET enabled=FALSE,version=version+1 WHERE id=?",Long.parseLong(previous.id()));
  long id=jdbc.queryForObject("INSERT INTO sys_wf_definition(workshop_id,business_type,name,revision,enabled,nodes,created_by) VALUES (?,?,?,?,?,?::jsonb,?) RETURNING id",Long.class,workshop,input.businessType(),input.name().strip(),previous==null?1:previous.revision()+1,input.enabled(),encode(new DefinitionNodes(1,input.nodes())),actor);return definition(id,workshop);
 }
 public boolean referencesRole(long role){return jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM sys_wf_definition WHERE nodes->'nodes' @> ?::jsonb)",Boolean.class,"[{\"roleId\":\""+role+"\"}]");}
 private InstanceRow instance(java.sql.ResultSet r,int n)throws java.sql.SQLException{return new InstanceRow(r.getLong("id"),r.getLong("workshop_id"),r.getLong("definition_id"),r.getString("business_type"),r.getLong("business_id"),r.getInt("business_version"),r.getString("summary"),r.getString("status"),r.getInt("current_node"),r.getLong("applicant_id"),r.getInt("version"),json.readValue(r.getString("snapshot"),Snapshot.class),r.getTimestamp("created_at").toInstant(),r.getString("payload_hash"));}
 public InstanceRow instance(long id,long workshop,boolean lock){return jdbc.query("SELECT * FROM sys_wf_instance WHERE id=? AND workshop_id=?"+(lock?" FOR UPDATE":""),this::instance,id,workshop).stream().findFirst().orElse(null);}
 public InstanceRow started(long workshop,UUID key){return jdbc.query("SELECT * FROM sys_wf_instance WHERE workshop_id=? AND request_key=?",this::instance,workshop,key).stream().findFirst().orElse(null);}
 public InstanceRow insertInstance(long workshop,long actor,Definition def,StartRequest input,Snapshot snapshot,String hash){
  long id=jdbc.queryForObject("INSERT INTO sys_wf_instance(workshop_id,definition_id,business_type,business_id,business_version,summary,status,snapshot,applicant_id,request_key,payload_hash) VALUES (?,?,?,?,?,?,'IN_PROGRESS',?::jsonb,?,?,?) RETURNING id",Long.class,workshop,Long.parseLong(def.id()),def.businessType(),input.businessId(),input.businessVersion(),input.summary(),encode(snapshot),actor,input.requestKey(),hash);return instance(id,workshop,false);
 }
 public void insertTask(long instance,int node,NodeSnapshot config,Member member,Long from){jdbc.update("INSERT INTO sys_wf_task(instance_id,node_index,node_key,node_name,assignee_id,assignee_name,status,transfer_from) VALUES (?,?,?,?,?,?,?,?)",instance,node,config.key(),config.name(),Long.parseLong(member.id()),member.name(),node==0 && from==null?"PENDING":from!=null?"PENDING":"WAITING",from);}
 private TaskRow task(java.sql.ResultSet r,int n)throws java.sql.SQLException{return new TaskRow(new Task(r.getString("id"),r.getString("instance_id"),r.getString("node_key"),r.getString("node_name"),r.getString("assignee_id"),r.getString("assignee_name"),TaskState.valueOf(r.getString("status")),r.getInt("version"),r.getString("summary"),r.getString("business_type"),r.getTimestamp("created_at").toInstant(),r.getTimestamp("completed_at")==null?null:r.getTimestamp("completed_at").toInstant()),r.getInt("node_index"));}
 private static final String TASK_SELECT="SELECT t.*,i.summary,i.business_type FROM sys_wf_task t JOIN sys_wf_instance i ON i.id=t.instance_id";
 public TaskRow task(long id,long workshop){return jdbc.query(TASK_SELECT+" WHERE t.id=? AND i.workshop_id=?",this::task,id,workshop).stream().findFirst().orElse(null);}
 public List<TaskRow> tasks(long instance){return jdbc.query(TASK_SELECT+" WHERE t.instance_id=? ORDER BY t.id",this::task,instance);}
 public TaskPage taskPage(long workshop,long actor,String box,String query,int page,int size){String filter=" WHERE i.workshop_id=? AND t.assignee_id=? AND "+(box.equals("PENDING")?"t.status='PENDING'":"t.status IN ('APPROVED','REJECTED','TRANSFERRED')")+" AND position(? IN i.summary)>0";long total=jdbc.queryForObject("SELECT count(*) FROM sys_wf_task t JOIN sys_wf_instance i ON i.id=t.instance_id"+filter,Long.class,workshop,actor,query);var items=jdbc.query(TASK_SELECT+filter+" ORDER BY t.id DESC LIMIT ? OFFSET ?",this::task,workshop,actor,query,size,(long)(page-1)*size).stream().map(TaskRow::view).toList();return new TaskPage(items,total,page,size);}
 public InstancePage instancePage(long workshop,long actor,String query,int page,int size){String filter=" WHERE workshop_id=? AND applicant_id=? AND position(? IN summary)>0";long total=jdbc.queryForObject("SELECT count(*) FROM sys_wf_instance"+filter,Long.class,workshop,actor,query);return new InstancePage(jdbc.query("SELECT * FROM sys_wf_instance"+filter+" ORDER BY id DESC LIMIT ? OFFSET ?",this::instance,workshop,actor,query,size,(long)(page-1)*size).stream().map(InstanceRow::view).toList(),total,page,size);}
 public void finishTask(long task,long actor,String state){jdbc.update("UPDATE sys_wf_task SET status=?,actual_approver_id=?,claimed_at=CURRENT_TIMESTAMP,completed_at=CURRENT_TIMESTAMP,version=version+1 WHERE id=?",state,actor,task);}
 public void skipTasks(long instance,Integer node){jdbc.update("UPDATE sys_wf_task SET status='SKIPPED',completed_at=CURRENT_TIMESTAMP,version=version+1 WHERE instance_id=? AND status IN ('WAITING','PENDING')"+(node==null?"":" AND node_index=?"),node==null?new Object[]{instance}:new Object[]{instance,node});}
 public void activate(long instance,int node){jdbc.update("UPDATE sys_wf_task SET status='PENDING',version=version+1 WHERE instance_id=? AND node_index=? AND status='WAITING'",instance,node);}
 public void updateInstance(long instance,String state,int node){jdbc.update("UPDATE sys_wf_instance SET status=?,current_node=?,version=version+1,completed_at=CASE WHEN ?='IN_PROGRESS' THEN NULL ELSE CURRENT_TIMESTAMP END WHERE id=?",state,node,state,instance);}
 public SavedAction savedAction(long workshop,UUID key){return jdbc.query("SELECT actor_id,instance_id,task_id,payload_hash,result_json FROM sys_wf_record WHERE workshop_id=? AND request_key=?",(r,n)->new SavedAction(r.getLong("actor_id"),r.getLong("instance_id"),r.getObject("task_id",Long.class),r.getString("payload_hash"),json.readValue(r.getString("result_json"),StoredResult.class).result()),workshop,key).stream().findFirst().orElse(null);}
 public void record(long workshop,long instance,Long task,String action,long actor,String actorName,String node,Long target,String comment,UUID key,String hash,ActionResult result){jdbc.update("INSERT INTO sys_wf_record(workshop_id,instance_id,task_id,action,actor_id,actor_name,node_key,target_user_id,comment,request_key,payload_hash,result_json) VALUES (?,?,?,?,?,?,?,?,?,?,?,?::jsonb)",workshop,instance,task,action,actor,actorName,node,target,comment,key,hash,encode(new StoredResult(1,result)));}
 public List<Record> records(long instance){return jdbc.query("SELECT * FROM sys_wf_record WHERE instance_id=? ORDER BY id",(r,n)->new Record(r.getString("id"),r.getString("action"),r.getString("actor_id"),r.getString("actor_name"),r.getString("node_key"),r.getString("task_id"),r.getString("target_user_id"),r.getString("comment"),r.getTimestamp("created_at").toInstant()),instance);}
}

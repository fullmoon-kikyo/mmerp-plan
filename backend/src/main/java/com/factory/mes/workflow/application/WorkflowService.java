package com.factory.mes.workflow.application;

import com.factory.mes.system.SystemQueryService;
import com.factory.mes.system.SystemQueryService.Context;
import com.factory.mes.platform.web.BusinessException;
import com.factory.mes.workflow.dto.WorkflowDtos.*;
import com.factory.mes.workflow.contract.ApprovalCallbackHandler;
import com.factory.mes.workflow.contract.WfInstance;
import com.factory.mes.workflow.infrastructure.WorkflowRepository;
import com.factory.mes.workflow.infrastructure.WorkflowRepository.InstanceRow;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.http.HttpStatus;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkflowService {
 private final WorkflowRepository repository;
 private final SystemQueryService system;
 private final com.factory.mes.system.SystemCommandService audit;
 private final Map<String,ApprovalCallbackHandler> callbacks;
 public WorkflowService(WorkflowRepository repository,SystemQueryService system,com.factory.mes.system.SystemCommandService audit,List<ApprovalCallbackHandler> handlers){this.repository=repository;this.system=system;this.audit=audit;var map=new HashMap<String,ApprovalCallbackHandler>();for(var handler:handlers)if(map.put(handler.getBusinessType(),handler)!=null)throw new IllegalStateException("Duplicate approval callback type");this.callbacks=Map.copyOf(map);}
 private BusinessException reject(HttpStatus status,String message){return new BusinessException(status,message);}
 private Context context(int version,String... codes){system.requireAnyPermission(codes);return system.requireWorkshopContext(version);}
 private long id(String value){try{long id=Long.parseLong(value);if(id>0)return id;}catch(RuntimeException ignored){}throw reject(HttpStatus.BAD_REQUEST,"编号格式或范围无效");}
 private String hash(Object value){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(repository.encode(value).getBytes(StandardCharsets.UTF_8)));}catch(java.security.NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}}
 private ApprovalCallbackHandler handler(String type){var found=callbacks.get(type);if(found==null)throw reject(HttpStatus.CONFLICT,"该业务尚未接入审批回调，不能发起或处理");return found;}
 private Member member(SystemQueryService.UserReference user){return new Member(user.id(),user.username(),user.name());}
 public List<Group> groups(int version,String query){var c=context(version,"wf:definition:manage","wf:instance:start");return system.approvalGroups(c.workshopId(),query).stream().map(g->new Group(g.id(),g.name(),g.members().stream().map(this::member).toList())).toList();}
 public DefinitionPage definitions(int version,String query,int page,int size){var c=context(version,"wf:definition:read","wf:definition:manage");return repository.definitions(c.workshopId(),query,page,size);}
 @Transactional public SubmissionOptions submissionOptions(String businessType,int version){
  var c=context(version,"wf:instance:start");handler(businessType);var def=repository.latest(c.workshopId(),businessType);
  if(def==null || !def.enabled())throw reject(HttpStatus.CONFLICT,"该业务尚未配置启用的审批流程");
  var groups=system.approvalGroupsByIds(c.workshopId(),def.nodes().stream().map(n->id(n.roleId())).distinct().toList());
  return new SubmissionOptions(def,groups.stream().map(g->new Group(g.id(),g.name(),g.members().stream().map(this::member).toList())).toList());
 }
 @Transactional public Definition saveDefinition(Long previousId,DefinitionWrite input,int version){
  var c=context(version,"wf:definition:manage");var keys=new HashSet<String>();for(var node:input.nodes())if(!keys.add(node.key()))throw reject(HttpStatus.BAD_REQUEST,"节点编码不能重复");
  var roleIds=input.nodes().stream().map(n->id(n.roleId())).distinct().toList();var groups=system.approvalGroupsByIds(c.workshopId(),roleIds);if(groups.size()!=roleIds.size())throw reject(HttpStatus.BAD_REQUEST,"节点角色组不存在或已停用");
  repository.lockDefinition(c.workshopId(),input.businessType());var previous=repository.latest(c.workshopId(),input.businessType());
  if(previousId==null && previous!=null)throw reject(HttpStatus.CONFLICT,"业务已有流程定义，请创建新修订");
  if(previousId!=null && (previous==null || !previous.id().equals(previousId.toString()) || previous.version()!=input.expectedVersion()))throw reject(HttpStatus.CONFLICT,"流程定义已变化，请刷新后修订");
  var result=repository.saveDefinition(c.workshopId(),c.actor().id(),input,previous);
  audit.auditWorkflow(previous==null?"WORKFLOW_DEFINITION_CREATED":"WORKFLOW_DEFINITION_REVISED",Long.parseLong(result.id()),result.name(),previous==null?null:previous.revision(),result.revision());return result;
 }
 @Transactional public WfInstance start(StartRequest input){
  var c=context(input.contextVersion(),"wf:instance:start");var selected=new TreeMap<String,List<String>>();
  if(input.selectedByNode().size()>20)throw reject(HttpStatus.BAD_REQUEST,"节点选人数量超出范围");
  input.selectedByNode().forEach((key,people)->{if(key==null || people==null || people.isEmpty() || people.size()>100)throw reject(HttpStatus.BAD_REQUEST,"每节点须选择1至100位审批人");people.forEach(this::id);selected.put(key,people.stream().distinct().sorted().toList());});
  String payload=hash(List.of("START",c.actor().id(),c.workshopId(),input.definitionId(),input.businessId(),input.businessVersion(),input.summary(),selected));
  repository.lockRequest(c.workshopId(),input.requestKey());var saved=repository.savedAction(c.workshopId(),input.requestKey());
  if(saved!=null){if(saved.actor()!=c.actor().id() || !saved.hash().equals(payload))throw reject(HttpStatus.CONFLICT,"幂等键已用于不同审批请求");return repository.instance(saved.instanceId(),c.workshopId(),false).callback();}
  var def=repository.definition(input.definitionId(),c.workshopId());if(def==null || !def.enabled())throw reject(HttpStatus.CONFLICT,"流程版本不可用于发起审批");
  var groups=system.approvalGroupsByIds(c.workshopId(),def.nodes().stream().map(n->id(n.roleId())).distinct().toList());repository.lockDefinition(c.workshopId(),def.businessType());
  var latest=repository.latest(c.workshopId(),def.businessType());if(latest==null || !latest.id().equals(def.id()) || !latest.enabled())throw reject(HttpStatus.CONFLICT,"流程定义已变化，请重新确认选人");
  if(!selected.keySet().equals(new HashSet<>(def.nodes().stream().map(NodeConfig::key).toList())))throw reject(HttpStatus.BAD_REQUEST,"选人节点与定义不一致");
  var nodes=new ArrayList<NodeSnapshot>();
  for(var node:def.nodes()){
   var group=groups.stream().filter(g->g.id().equals(node.roleId())).findFirst().orElseThrow(()->reject(HttpStatus.CONFLICT,"审批角色组不可用"));
   var members=group.members().stream().map(this::member).toList();var chosen=new ArrayList<Member>();
   for(String person:selected.get(node.key()))chosen.add(members.stream().filter(m->m.id().equals(person)).findFirst().orElseThrow(()->reject(HttpStatus.BAD_REQUEST,"所选审批人不在该组有效车间成员中")));
   nodes.add(new NodeSnapshot(node.key(),node.name(),node.roleId(),group.name(),node.mode(),members,List.copyOf(chosen)));
  }
  var callback=handler(def.businessType());callback.validateSubmission(input.businessId(),new WfInstance(0,c.workshopId(),def.businessType(),input.businessId(),input.businessVersion(),c.actor().id(),def.revision(),"IN_PROGRESS"));
  InstanceRow instance;
  try{instance=repository.insertInstance(c.workshopId(),c.actor().id(),def,input,new Snapshot(1,def.id(),def.revision(),def.name(),List.copyOf(nodes)),payload);}catch(DuplicateKeyException duplicate){throw reject(HttpStatus.CONFLICT,"该业务已有进行中的审批");}
  for(int i=0;i<nodes.size();i++)for(var person:nodes.get(i).selected())repository.insertTask(instance.id(),i,nodes.get(i),person,null);
  repository.record(c.workshopId(),instance.id(),null,"START",c.actor().id(),c.actor().name(),null,null,"",input.requestKey(),payload,new ActionResult(Long.toString(instance.id()),null,"IN_PROGRESS",0));audit.auditWorkflow("WORKFLOW_STARTED",instance.id(),instance.summary(),null,0);return instance.callback();
 }
 public TaskPage tasks(int version,String box,String query,int page,int size){var c=context(version,"wf:instance:read","wf:task:process");if(!List.of("PENDING","PROCESSED").contains(box))throw reject(HttpStatus.BAD_REQUEST,"任务分类无效");return repository.taskPage(c.workshopId(),c.actor().id(),box,query,page,size);}
 public InstancePage instances(int version,String query,int page,int size){var c=context(version,"wf:instance:read","wf:task:process","wf:instance:start");return repository.instancePage(c.workshopId(),c.actor().id(),query,page,size);}
 private InstanceRow visible(long instance,Context c,boolean lock){var row=repository.instance(instance,c.workshopId(),lock);if(row==null)throw reject(HttpStatus.NOT_FOUND,"审批实例不存在或无权查看");boolean participant=row.applicant()==c.actor().id() || repository.tasks(instance).stream().anyMatch(t->t.view().assigneeId().equals(Long.toString(c.actor().id())));if(!participant)throw reject(HttpStatus.NOT_FOUND,"审批实例不存在或无权查看");return row;}
 @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ) public Detail detail(long instance,int version){var c=context(version,"wf:instance:read","wf:task:process","wf:instance:start");var row=visible(instance,c,false);var tasks=repository.tasks(instance).stream().map(WorkflowRepository.TaskRow::view).toList();boolean process=system.hasPermission("wf:task:process"),transfer=system.hasPermission("wf:task:transfer");var ids=tasks.stream().filter(t->process && row.status().equals("IN_PROGRESS") && t.status()==TaskState.PENDING && t.assigneeId().equals(Long.toString(c.actor().id()))).map(Task::id).toList();return new Detail(row.view(),row.snapshot(),tasks,repository.records(instance),ids,transfer?ids:List.of());}
 @Transactional public ActionResult act(long taskId,ActionWrite input,int version){
  var c=context(version,"wf:task:process");if(input.action()==Action.TRANSFER)system.requirePermission("wf:task:transfer");
  String payload=hash(Arrays.asList("ACTION",c.actor().id(),taskId,input.action(),input.comment(),input.transferToUserId(),input.expectedVersion()));
  repository.lockRequest(c.workshopId(),input.requestKey());var saved=repository.savedAction(c.workshopId(),input.requestKey());
  if(saved!=null){if(saved.actor()!=c.actor().id() || !Objects.equals(saved.taskId(),taskId) || !saved.hash().equals(payload))throw reject(HttpStatus.CONFLICT,"幂等键已用于不同处理请求");return saved.result();}
  var observed=repository.task(taskId,c.workshopId());if(observed==null)throw reject(HttpStatus.NOT_FOUND,"审批任务不存在");
  var instance=repository.instance(Long.parseLong(observed.view().instanceId()),c.workshopId(),true);var task=repository.task(taskId,c.workshopId());
  if(!task.view().assigneeId().equals(Long.toString(c.actor().id())))throw reject(HttpStatus.FORBIDDEN,"只能处理分配给自己的审批任务");
  if(!instance.status().equals("IN_PROGRESS") || task.view().status()!=TaskState.PENDING || task.view().version()!=input.expectedVersion() || task.nodeIndex()!=instance.node())throw reject(HttpStatus.CONFLICT,"任务已变化，请刷新后处理");
  var node=instance.snapshot().nodes().get(instance.node());String state="IN_PROGRESS";int next=instance.node();Long target=null;
  if(input.action()==Action.TRANSFER){
   if(input.transferToUserId()==null)throw reject(HttpStatus.BAD_REQUEST,"请选择转办人员");target=id(input.transferToUserId());
   var person=node.members().stream().filter(m->m.id().equals(input.transferToUserId())).findFirst().orElseThrow(()->reject(HttpStatus.FORBIDDEN,"转办对象不在冻结的同组成员中"));
   if(repository.tasks(instance.id()).stream().anyMatch(t->t.nodeIndex()==instance.node() && t.view().assigneeId().equals(person.id()) && List.of(TaskState.WAITING,TaskState.PENDING,TaskState.APPROVED,TaskState.REJECTED).contains(t.view().status())))throw reject(HttpStatus.CONFLICT,"转办目标已占有本节点审批席位");
   repository.finishTask(taskId,c.actor().id(),"TRANSFERRED");repository.insertTask(instance.id(),instance.node(),node,person,taskId);
  }else if(input.action()==Action.REJECT){
   if(input.comment().isBlank())throw reject(HttpStatus.BAD_REQUEST,"驳回须填写意见");repository.finishTask(taskId,c.actor().id(),"REJECTED");repository.skipTasks(instance.id(),null);state="REJECTED";
  }else{
   repository.finishTask(taskId,c.actor().id(),"APPROVED");boolean complete=node.mode()==Mode.ANY || repository.tasks(instance.id()).stream().noneMatch(t->t.nodeIndex()==instance.node() && t.view().status()==TaskState.PENDING);
   if(complete){repository.skipTasks(instance.id(),instance.node());if(next+1<instance.snapshot().nodes().size()){next++;repository.activate(instance.id(),next);}else state="APPROVED";}
  }
  repository.updateInstance(instance.id(),state,next);var updated=repository.instance(instance.id(),c.workshopId(),false);
  if(state.equals("APPROVED"))handler(instance.businessType()).onApprovalPass(instance.businessId(),updated.callback());
  if(state.equals("REJECTED"))handler(instance.businessType()).onApprovalReject(instance.businessId(),updated.callback(),input.comment());
  var result=new ActionResult(Long.toString(instance.id()),Long.toString(taskId),state,updated.version());
  repository.record(c.workshopId(),instance.id(),taskId,input.action().name(),c.actor().id(),c.actor().name(),node.key(),target,input.comment(),input.requestKey(),payload,result);
  audit.auditWorkflow(input.action()==Action.TRANSFER?"WORKFLOW_TRANSFERRED":input.action()==Action.REJECT?"WORKFLOW_REJECTED":"WORKFLOW_APPROVED",instance.id(),instance.summary(),instance.version(),updated.version());return result;
 }
}

package com.factory.mes.workflow.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class WorkflowDtos {
 private WorkflowDtos() {}
 public enum Mode { ANY,ALL }
 public enum Action { APPROVE,REJECT,TRANSFER }
 public enum TaskState { WAITING,PENDING,APPROVED,REJECTED,TRANSFERRED,SKIPPED }
 public record Member(String id,String username,String name) {}
 public record Group(String id,String name,List<Member> members) {}
 public record NodeConfig(@NotBlank @Pattern(regexp="^[A-Za-z][A-Za-z0-9_-]{0,63}$") String key,@NotBlank @Size(max=80) String name,
   @NotBlank @Pattern(regexp="^[1-9][0-9]*$") String roleId,@NotNull Mode mode) {}
 public record DefinitionNodes(int schemaVersion,List<NodeConfig> nodes) {}
 public record DefinitionWrite(@NotBlank @Pattern(regexp="^[A-Z][A-Z0-9_]{0,63}$") String businessType,@NotBlank @Size(max=80) String name,
   @NotNull Boolean enabled,@NotNull @Size(min=1,max=20) List<@NotNull @Valid NodeConfig> nodes,@NotNull @Min(0) Integer expectedVersion) {}
 public record Definition(String id,String name,String businessType,int revision,boolean enabled,int version,List<NodeConfig> nodes) {}
 public record SubmissionOptions(Definition definition,List<Group> groups) {}
 public record DefinitionPage(List<Definition> items,long total,int page,int pageSize) {}
 public record NodeSnapshot(String key,String name,String roleId,String roleName,Mode mode,List<Member> members,List<Member> selected) {}
 public record Snapshot(int schemaVersion,String definitionId,int revision,String name,List<NodeSnapshot> nodes) {}
 public record Instance(String id,String businessType,String businessId,String summary,String status,int currentNode,int definitionRevision,int version,Instant createdAt) {}
 public record Task(String id,String instanceId,String nodeKey,String nodeName,String assigneeId,String assigneeName,TaskState status,int version,String summary,String businessType,Instant createdAt,Instant completedAt) {}
 public record Record(String id,String action,String actorId,String actorName,String nodeKey,String taskId,String targetUserId,String comment,Instant createdAt) {}
 @io.swagger.v3.oas.annotations.media.Schema(name="WorkflowDetail")
 public record Detail(Instance instance,Snapshot snapshot,List<Task> tasks,List<Record> records,List<String> canProcessTaskIds,List<String> canTransferTaskIds) {}
 public record TaskPage(List<Task> items,long total,int page,int pageSize) {}
 public record InstancePage(List<Instance> items,long total,int page,int pageSize) {}
 public record ActionWrite(@NotNull Action action,@NotNull @Size(max=1000) String comment,@Pattern(regexp="^[1-9][0-9]*$") String transferToUserId,
   @NotNull java.util.UUID requestKey,@NotNull @Min(0) Integer expectedVersion) {}
 public record ActionResult(String instanceId,String taskId,String status,int version) {}
 public record StoredResult(int schemaVersion,ActionResult result) {}
 public record StartRequest(@NotNull @Min(1) Long definitionId,@NotNull @Min(1) Long businessId,@Min(0) int businessVersion,
   @NotBlank @Size(max=200) String summary,@NotNull Map<String,List<String>> selectedByNode,@NotNull java.util.UUID requestKey,@Min(0) int contextVersion) {}
}

package com.factory.mes.workflow.controller;

import com.factory.mes.platform.web.ApiResponse;
import com.factory.mes.workflow.application.WorkflowService;
import com.factory.mes.workflow.dto.WorkflowDtos.*;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping(value="/api/workflow",produces="application/json")
@SecurityRequirement(name="bearerAuth")
public class WorkflowController {
 private final WorkflowService service;
 private final com.factory.mes.workflow.WorkflowQueryService queries;
 public WorkflowController(WorkflowService service,com.factory.mes.workflow.WorkflowQueryService queries){this.service=service;this.queries=queries;}
 @GetMapping("/submission-options") public ApiResponse<SubmissionOptions> submissionOptions(@RequestHeader("X-Workshop-Context-Version") @Min(0) int version,@RequestParam @Pattern(regexp="^[A-Z][A-Z0-9_]{0,63}$") String businessType){return ApiResponse.ok(queries.submissionOptions(businessType,version));}
 @GetMapping("/groups") public ApiResponse<List<Group>> groups(@RequestHeader("X-Workshop-Context-Version") @Min(0) int version,@RequestParam(defaultValue="") @Size(max=80) String query){return ApiResponse.ok(service.groups(version,query));}
 @GetMapping("/definitions") public ApiResponse<DefinitionPage> definitions(@RequestHeader("X-Workshop-Context-Version") @Min(0) int version,@RequestParam(defaultValue="") @Size(max=80) String query,@RequestParam(defaultValue="1") @Min(1) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int pageSize){return ApiResponse.ok(service.definitions(version,query,page,pageSize));}
 @PostMapping("/definitions") public ApiResponse<Definition> create(@RequestHeader("X-Workshop-Context-Version") @Min(0) int version,@Valid @RequestBody DefinitionWrite body){return ApiResponse.ok(service.saveDefinition(null,body,version));}
 @PutMapping("/definitions/{id}") public ApiResponse<Definition> revise(@RequestHeader("X-Workshop-Context-Version") @Min(0) int version,@io.swagger.v3.oas.annotations.Parameter(schema=@io.swagger.v3.oas.annotations.media.Schema(type="string")) @PathVariable @Min(1) long id,@Valid @RequestBody DefinitionWrite body){return ApiResponse.ok(service.saveDefinition(id,body,version));}
 @GetMapping("/tasks") public ApiResponse<TaskPage> tasks(@RequestHeader("X-Workshop-Context-Version") @Min(0) int version,@RequestParam(defaultValue="PENDING") String box,@RequestParam(defaultValue="") @Size(max=200) String query,@RequestParam(defaultValue="1") @Min(1) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int pageSize){return ApiResponse.ok(service.tasks(version,box,query,page,pageSize));}
 @GetMapping("/instances") public ApiResponse<InstancePage> instances(@RequestHeader("X-Workshop-Context-Version") @Min(0) int version,@RequestParam(defaultValue="") @Size(max=200) String query,@RequestParam(defaultValue="1") @Min(1) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int pageSize){return ApiResponse.ok(service.instances(version,query,page,pageSize));}
 @GetMapping("/instances/{id}") public ApiResponse<Detail> detail(@RequestHeader("X-Workshop-Context-Version") @Min(0) int version,@io.swagger.v3.oas.annotations.Parameter(schema=@io.swagger.v3.oas.annotations.media.Schema(type="string")) @PathVariable @Min(1) long id){return ApiResponse.ok(service.detail(id,version));}
 @PostMapping("/tasks/{id}/actions") public ApiResponse<ActionResult> act(@RequestHeader("X-Workshop-Context-Version") @Min(0) int version,@io.swagger.v3.oas.annotations.Parameter(schema=@io.swagger.v3.oas.annotations.media.Schema(type="string")) @PathVariable @Min(1) long id,@Valid @RequestBody ActionWrite body){return ApiResponse.ok(service.act(id,body,version));}
}

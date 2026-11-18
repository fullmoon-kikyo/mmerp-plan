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
 @GetMapping("/submission-options") public ApiResponse<SubmissionOptions> submissionOptions(@RequestParam @Pattern(regexp="^[A-Z][A-Z0-9_]{0,63}$") String businessType){return ApiResponse.ok(queries.submissionOptions(businessType));}
 @GetMapping("/groups") public ApiResponse<List<Group>> groups(@RequestParam(defaultValue="") @Size(max=80) String query){return ApiResponse.ok(service.groups(query));}
 @GetMapping("/definitions") public ApiResponse<DefinitionPage> definitions(@RequestParam(defaultValue="") @Size(max=80) String query,@RequestParam(defaultValue="1") @Min(1) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int pageSize){return ApiResponse.ok(service.definitions(query,page,pageSize));}
 @PostMapping("/definitions") public ApiResponse<Definition> create(@Valid @RequestBody DefinitionWrite body){return ApiResponse.ok(service.saveDefinition(null,body));}
 @PutMapping("/definitions/{id}") public ApiResponse<Definition> revise(@io.swagger.v3.oas.annotations.Parameter(schema=@io.swagger.v3.oas.annotations.media.Schema(type="string")) @PathVariable @Min(1) long id,@Valid @RequestBody DefinitionWrite body){return ApiResponse.ok(service.saveDefinition(id,body));}
 @GetMapping("/tasks") public ApiResponse<TaskPage> tasks(@RequestParam(defaultValue="PENDING") String box,@RequestParam(defaultValue="") @Size(max=200) String query,@RequestParam(defaultValue="1") @Min(1) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int pageSize){return ApiResponse.ok(service.tasks(box,query,page,pageSize));}
 @GetMapping("/instances") public ApiResponse<InstancePage> instances(@RequestParam(defaultValue="") @Size(max=200) String query,@RequestParam(defaultValue="1") @Min(1) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int pageSize){return ApiResponse.ok(service.instances(query,page,pageSize));}
 @GetMapping("/instances/{id}") public ApiResponse<Detail> detail(@io.swagger.v3.oas.annotations.Parameter(schema=@io.swagger.v3.oas.annotations.media.Schema(type="string")) @PathVariable @Min(1) long id){return ApiResponse.ok(service.detail(id));}
 @PostMapping("/tasks/{id}/actions") public ApiResponse<ActionResult> act(@io.swagger.v3.oas.annotations.Parameter(schema=@io.swagger.v3.oas.annotations.media.Schema(type="string")) @PathVariable @Min(1) long id,@Valid @RequestBody ActionWrite body){return ApiResponse.ok(service.act(id,body));}
}

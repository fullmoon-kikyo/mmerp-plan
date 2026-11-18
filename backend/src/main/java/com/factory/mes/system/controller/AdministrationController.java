package com.factory.mes.system.controller;

import com.factory.mes.platform.web.ApiResponse;
import com.factory.mes.system.application.AdministrationService;
import com.factory.mes.system.dto.AdministrationDtos.*;
import com.factory.mes.system.dto.SystemDtos.UserView;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping(value="/api/system",produces="application/json")
@SecurityRequirement(name="bearerAuth")
public class AdministrationController {
    private final AdministrationService service;
    public AdministrationController(AdministrationService service){this.service=service;}
    @GetMapping("/roles/page") public ApiResponse<RolePage> rolePage(@RequestParam(defaultValue="") @Size(max=80) String query,@RequestParam(defaultValue="1") @Min(1) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int pageSize){return ApiResponse.ok(service.rolePage(query,page,pageSize));}
    @GetMapping("/settings/page") public ApiResponse<SettingPage> settingPage(@RequestParam(defaultValue="") @Size(max=80) String query,@RequestParam(defaultValue="1") @Min(1) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int pageSize){return ApiResponse.ok(service.settingPage(query,page,pageSize));}
    @GetMapping("/permissions") public ApiResponse<List<Permission>> permissions(){return ApiResponse.ok(service.permissions());}
    @GetMapping("/roles") public ApiResponse<List<RoleView>> roles(){return ApiResponse.ok(service.roles());}
    @PostMapping("/roles") public ApiResponse<RoleView> createRole(@Valid @RequestBody RoleWrite body){return ApiResponse.ok(service.createRole(body));}
    @PutMapping("/roles/{id}") public ApiResponse<RoleView> updateRole(@io.swagger.v3.oas.annotations.Parameter(schema=@io.swagger.v3.oas.annotations.media.Schema(type="string",pattern="^[1-9][0-9]*$")) @PathVariable @Min(1) long id,@Valid @RequestBody RoleWrite body){return ApiResponse.ok(service.updateRole(id,body));}
    @DeleteMapping("/roles/{id}") public ApiResponse<Void> deleteRole(@io.swagger.v3.oas.annotations.Parameter(schema=@io.swagger.v3.oas.annotations.media.Schema(type="string",pattern="^[1-9][0-9]*$")) @PathVariable @Min(1) long id,@RequestParam @Min(0) int expectedVersion){service.deleteRole(id,expectedVersion);return ApiResponse.ok(null);}
    @PostMapping("/users/{id}/roles") public ApiResponse<UserView> assignRoles(@io.swagger.v3.oas.annotations.Parameter(schema=@io.swagger.v3.oas.annotations.media.Schema(type="string",pattern="^[1-9][0-9]*$")) @PathVariable @Min(1) long id,@Valid @RequestBody RoleAssignment body){return ApiResponse.ok(service.assignRoles(id,body));}
    @GetMapping("/departments") public ApiResponse<List<Department>> departments(){return ApiResponse.ok(service.departments());}
    @PostMapping("/departments") public ApiResponse<Department> createDepartment(@Valid @RequestBody DepartmentWrite body){return ApiResponse.ok(service.createDepartment(body));}
    @PutMapping("/departments/{id}") public ApiResponse<Department> updateDepartment(@io.swagger.v3.oas.annotations.Parameter(schema=@io.swagger.v3.oas.annotations.media.Schema(type="string",pattern="^[1-9][0-9]*$")) @PathVariable @Min(1) long id,@Valid @RequestBody DepartmentWrite body){return ApiResponse.ok(service.updateDepartment(id,body));}
    @DeleteMapping("/departments/{id}") public ApiResponse<Void> deleteDepartment(@io.swagger.v3.oas.annotations.Parameter(schema=@io.swagger.v3.oas.annotations.media.Schema(type="string",pattern="^[1-9][0-9]*$")) @PathVariable @Min(1) long id,@RequestParam @Min(0) int expectedVersion){service.deleteDepartment(id,expectedVersion);return ApiResponse.ok(null);}
    @PostMapping("/users/{id}/department") public ApiResponse<UserView> assignDepartment(@io.swagger.v3.oas.annotations.Parameter(schema=@io.swagger.v3.oas.annotations.media.Schema(type="string",pattern="^[1-9][0-9]*$")) @PathVariable @Min(1) long id,@Valid @RequestBody DepartmentAssignment body){return ApiResponse.ok(service.assignDepartment(id,body));}
    @GetMapping("/settings") public ApiResponse<List<Setting>> settings(){return ApiResponse.ok(service.settings());}
    @PostMapping("/settings") public ApiResponse<Setting> createSetting(@Valid @RequestBody SettingWrite body){return ApiResponse.ok(service.createSetting(body));}
    @PutMapping("/settings/{id}") public ApiResponse<Setting> updateSetting(@io.swagger.v3.oas.annotations.Parameter(schema=@io.swagger.v3.oas.annotations.media.Schema(type="string",pattern="^[1-9][0-9]*$")) @PathVariable @Min(1) long id,@Valid @RequestBody SettingWrite body){return ApiResponse.ok(service.updateSetting(id,body));}
    @DeleteMapping("/settings/{id}") public ApiResponse<Void> deleteSetting(@io.swagger.v3.oas.annotations.Parameter(schema=@io.swagger.v3.oas.annotations.media.Schema(type="string",pattern="^[1-9][0-9]*$")) @PathVariable @Min(1) long id,@RequestParam @Min(0) int expectedVersion){service.deleteSetting(id,expectedVersion);return ApiResponse.ok(null);}
    @GetMapping("/appearance") public ApiResponse<Appearance> appearance(){return ApiResponse.ok(service.appearance());}
}

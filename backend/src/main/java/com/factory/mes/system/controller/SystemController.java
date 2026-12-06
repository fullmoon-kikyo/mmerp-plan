package com.factory.mes.system.controller;

import com.factory.mes.platform.web.ApiResponse;
import com.factory.mes.system.application.SystemService;
import com.factory.mes.system.dto.SystemDtos.*;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping(value="/api/system",produces="application/json")
@SecurityRequirement(name="bearerAuth")
public class SystemController {
    private final SystemService service;
    public SystemController(SystemService service){this.service=service;}
    @PostMapping("/auth/login") public ApiResponse<SystemToken> login(@Valid @RequestBody SystemLogin input){return ApiResponse.ok(service.authenticate(input));}
    @PostMapping("/auth/logout") public ApiResponse<Void> logout(){service.logout();return ApiResponse.ok(null);}
    @GetMapping("/auth/user") public ApiResponse<SystemUser> user(){return ApiResponse.ok(service.user());}
    @GetMapping("/auth/codes") public ApiResponse<List<String>> codes(){return ApiResponse.ok(service.codes());}
    @GetMapping("/context") public ApiResponse<SessionContext> context(){return ApiResponse.ok(service.context());}
    @PostMapping("/context/switch") public ApiResponse<SessionContext> switchWorkshop(@Valid @RequestBody SwitchWorkshop input){return ApiResponse.ok(service.switchWorkshop(input));}
    @GetMapping("/workspace") public ApiResponse<Workspace> workspace(@RequestHeader("X-Workshop-Context-Version") @Min(0) int version){return ApiResponse.ok(service.workspace(version));}
    @GetMapping("/workshops") public ApiResponse<List<Workshop>> workshops(){return ApiResponse.ok(service.workshops());}
    @PostMapping("/workshops") public ApiResponse<Workshop> createWorkshop(@Valid @RequestBody CreateWorkshop input){return ApiResponse.ok(service.createWorkshop(input));}
    @GetMapping("/users") public ApiResponse<UserPage> users(@RequestParam(defaultValue="") @Size(max=80) String query,
            @RequestParam(defaultValue="1") @Min(1) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int pageSize){return ApiResponse.ok(service.users(query,page,pageSize));}
    @PostMapping("/users") public ApiResponse<UserView> createUser(@Valid @RequestBody CreateUser input){return ApiResponse.ok(service.createUser(input));}
    @PostMapping("/users/{id}/workshops") public ApiResponse<UserView> grant(@io.swagger.v3.oas.annotations.Parameter(schema=@io.swagger.v3.oas.annotations.media.Schema(type="string",pattern="^[1-9][0-9]*$")) @PathVariable @Min(1) long id,@Valid @RequestBody GrantWorkshops input){return ApiResponse.ok(service.grantWorkshops(id,input));}
    @GetMapping("/audit") public ApiResponse<AuditPage> audit(@RequestParam(defaultValue="1") @Min(1) int page,
            @RequestParam(defaultValue="20") @Min(1) @Max(100) int pageSize){return ApiResponse.ok(service.audits(page,pageSize));}
}

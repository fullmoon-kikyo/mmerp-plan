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
    @GetMapping("/workspace") public ApiResponse<Workspace> workspace(){return ApiResponse.ok(service.workspace());}
    @GetMapping("/users") public ApiResponse<UserPage> users(@RequestParam(defaultValue="") @Size(max=80) String query,
            @RequestParam(defaultValue="1") @Min(1) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int pageSize){return ApiResponse.ok(service.users(query,page,pageSize));}
    @PostMapping("/users") public ApiResponse<UserView> createUser(@Valid @RequestBody CreateUser input){return ApiResponse.ok(service.createUser(input));}
    @GetMapping("/audit") public ApiResponse<AuditPage> audit(@RequestParam(defaultValue="1") @Min(1) int page,
            @RequestParam(defaultValue="20") @Min(1) @Max(100) int pageSize){return ApiResponse.ok(service.audits(page,pageSize));}
}

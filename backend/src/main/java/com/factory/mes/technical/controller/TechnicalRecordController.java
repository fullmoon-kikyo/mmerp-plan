package com.factory.mes.technical.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import com.factory.mes.platform.web.ApiResponse;
import com.factory.mes.technical.application.TechnicalAccess;
import com.factory.mes.technical.application.TechnicalRecordService;
import com.factory.mes.technical.dto.TechnicalDtos;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;

@RestController
@SecurityRequirement(name="bearerAuth")
@Profile({"local","test"})
@RequestMapping(value="/api/technical/records", produces="application/json")
public class TechnicalRecordController {
    private final TechnicalRecordService service;
    private final TechnicalAccess access;
    public TechnicalRecordController(TechnicalRecordService service,TechnicalAccess access) {
        this.service=service;this.access=access;
    }
    @GetMapping @SaCheckPermission("tech:record:read")
    public ApiResponse<TechnicalDtos.Page> list(@RequestParam(defaultValue="") @Size(max=120) String query,
            @RequestParam(defaultValue="1") @Min(1) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int pageSize,
            @Parameter(description="排序字段；非 id 字段以同方向 id 打破并列", schema=@Schema(allowableValues={"id","title","updatedAt"}))
            @RequestParam(defaultValue="id") @Pattern(regexp="id|title|updatedAt") String sortBy,
            @Parameter(schema=@Schema(allowableValues={"asc","desc"}))
            @RequestParam(defaultValue="desc") @Pattern(regexp="asc|desc") String sortDirection) {
        return ApiResponse.ok(service.list(access.workshop(),query,page,pageSize,sortBy,sortDirection));
    }
    @GetMapping("/{id}") @SaCheckPermission("tech:record:read")
    public ApiResponse<TechnicalDtos.Detail> detail(@Parameter(schema=@Schema(type="string",pattern="^[1-9][0-9]*$")) @PathVariable @Min(1) long id) {
        return ApiResponse.ok(service.detail(access.workshop(),id));
    }
    @PostMapping @SaCheckPermission("tech:record:create")
    public ApiResponse<TechnicalDtos.Detail> create(@Valid @RequestBody TechnicalDtos.Save input) {
        return ApiResponse.ok(service.create(access.workshop(),access.actor(),input));
    }
    @PutMapping("/{id}") @SaCheckPermission("tech:record:update")
    public ApiResponse<TechnicalDtos.Detail> update(@Parameter(schema=@Schema(type="string",pattern="^[1-9][0-9]*$")) @PathVariable @Min(1) long id,@Valid @RequestBody TechnicalDtos.Update input) {
        return ApiResponse.ok(service.update(access.workshop(),id,access.actor(),input));
    }
    @GetMapping("/{id}/audit") @SaCheckPermission("tech:audit:read")
    public ApiResponse<List<TechnicalDtos.Audit>> audits(@Parameter(schema=@Schema(type="string",pattern="^[1-9][0-9]*$")) @PathVariable @Min(1) long id) {
        return ApiResponse.ok(service.audits(access.workshop(),id));
    }
}

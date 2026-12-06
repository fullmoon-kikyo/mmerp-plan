package com.factory.mes.system.dto;

import jakarta.validation.constraints.*;
import java.util.List;

public final class AdministrationDtos {
    private AdministrationDtos() {}
    public record Permission(String code,String name) {}
    public record RoleView(String id,String roleKey,String name,boolean enabled,int version,List<String> permissions) {}
    public record RolePage(List<RoleView> items,long total,int page,int pageSize) {}
    public record SettingPage(List<Setting> items,long total,int page,int pageSize) {}
    public record RoleWrite(@NotBlank @Pattern(regexp="^[a-z][a-z0-9_-]{0,63}$") String roleKey,
        @NotBlank @Size(max=80) String name,@NotNull Boolean enabled,@NotNull @Min(0) Integer expectedVersion,
        @NotNull @Size(max=100) List<@NotBlank @Size(max=80) String> permissions) {}
    public record RoleAssignment(@NotNull @Size(max=100) List<@NotBlank @Pattern(regexp="^[1-9][0-9]*$") String> roleIds,@NotNull @Min(0) Integer expectedVersion) {}
    public record Department(String id,String parentId,String name,int sortOrder,int version) {}
    public record DepartmentWrite(@Pattern(regexp="^[1-9][0-9]*$") String parentId,@NotBlank @Size(max=80) String name,
        @NotNull @Min(0) Integer sortOrder,@NotNull @Min(0) Integer expectedVersion) {}
    public record DepartmentAssignment(@io.swagger.v3.oas.annotations.media.Schema(types={"string","null"}) @Pattern(regexp="^[1-9][0-9]*$") String departmentId,@NotNull @Min(0) Integer expectedVersion) {}
    public record Setting(String id,String settingKey,String name,String value,boolean builtIn,int version) {}
    public record SettingWrite(@NotBlank @Pattern(regexp="^[a-z][a-z0-9_.-]{0,79}$") String settingKey,
        @NotBlank @Size(max=80) String name,@NotNull @Size(max=1024) String value,@NotNull @Min(0) Integer expectedVersion) {}
    public record Appearance(String name) {}
    public record AuditDetail(int schemaVersion,String targetName,Integer beforeVersion,Integer afterVersion,List<String> beforeValues,List<String> afterValues) {}
}

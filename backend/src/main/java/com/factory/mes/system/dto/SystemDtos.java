package com.factory.mes.system.dto;

import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;

public final class SystemDtos {
    private SystemDtos() {}
    public record SystemLogin(@NotBlank @Size(max=64) String username,@NotBlank @Size(max=256) String password) {
        @Override public String toString(){ return "SystemLogin[credentials=REDACTED]"; }
    }
    public record SystemToken(String accessToken) {
        @Override public String toString(){ return "SystemToken[REDACTED]"; }
    }
    public record SystemUser(String userId,String username,String realName,List<String> roles,String homePath,String avatar,String desc) {}
    public record Workshop(String id,String name) {}
    public record SessionContext(String workshopId,String workshopName,int version,List<Workshop> workshops) {}
    public record SwitchWorkshop(@NotBlank @Pattern(regexp="^[1-9][0-9]*$") String workshopId,@NotNull @Min(0) Integer expectedVersion) {}
    public record CreateUser(@NotBlank @Pattern(regexp="^[A-Za-z0-9][A-Za-z0-9_.-]{0,63}$") String username,
            @NotBlank @Size(max=80) String displayName,@NotBlank @Size(min=12,max=256) String password,
            @NotNull @Size(max=100) List<@NotBlank @Pattern(regexp="^[1-9][0-9]*$") String> workshopIds) {
        @Override public String toString(){return "CreateUser[credentials=REDACTED]";}
    }
    public record CreateWorkshop(@NotBlank @Size(max=80) String name) {}
    public record GrantWorkshops(@NotNull @Size(min=1,max=100) List<@NotBlank @Pattern(regexp="^[1-9][0-9]*$") String> workshopIds) {}
    public record UserView(String id,String username,String displayName,List<String> workshopIds,List<String> roleIds,String departmentId,int version) {}
    public record UserPage(List<UserView> items,long total,int page,int pageSize) {}
    public record Workspace(String userId,String username,String workshopId,String workshopName,int contextVersion) {}
    public record AuditView(String id,String actorName,String action,String subjectUsername,String fromWorkshop,String toWorkshop,Instant occurredAt,String targetType,String targetId,String detail) {}
    public record AuditPage(List<AuditView> items,long total,int page,int pageSize) {}
}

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
    public record CreateUser(@NotBlank @Pattern(regexp="^[A-Za-z0-9][A-Za-z0-9_.-]{0,63}$") String username,
            @NotBlank @Size(max=80) String displayName,@NotBlank @Size(min=12,max=256) String password) {
        @Override public String toString(){return "CreateUser[credentials=REDACTED]";}
    }
    public record UserView(String id,String username,String displayName,List<String> roleIds,String departmentId,int version) {}
    public record UserPage(List<UserView> items,long total,int page,int pageSize) {}
    public record Workspace(String userId,String username) {}
    public record AuditView(String id,String actorName,String action,String subjectUsername,Instant occurredAt,String targetType,String targetId,String detail) {}
    public record AuditPage(List<AuditView> items,long total,int page,int pageSize) {}
}

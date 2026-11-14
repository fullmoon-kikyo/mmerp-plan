package com.factory.mes.technical.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

public final class TechnicalDtos {
    private TechnicalDtos() {}
    public record Save(@NotBlank @Size(max=120) String title, @Size(max=1000) String description) {}
    public record Update(@NotBlank @Size(max=120) String title, @Size(max=1000) String description, @Min(0) int version) {}
    public record Detail(String id, String title, String description, int version, Instant updatedAt) {}
    public record Page(List<Detail> items, long total, int page, int pageSize) {}
    public record Audit(String id, String recordId, String action, String actorId, Instant occurredAt) {}
    public record Login(@NotBlank String username, @NotBlank @Size(max=256) String password) {
        @Override public String toString() { return "Login[credentials=REDACTED]"; }
    }
    public record Token(String accessToken) {
        @Override public String toString() { return "Token[accessToken=REDACTED]"; }
    }
    public record User(String userId,String username,String realName,List<String> roles,String homePath,String avatar,String desc) {}
}

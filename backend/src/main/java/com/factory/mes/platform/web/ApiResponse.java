package com.factory.mes.platform.web;

import org.slf4j.MDC;

public record ApiResponse<T>(int code, String message, T data, String requestId) {
    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(0, "成功", data, MDC.get("requestId"));
    }
}

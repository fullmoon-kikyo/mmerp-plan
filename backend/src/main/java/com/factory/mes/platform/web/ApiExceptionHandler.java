package com.factory.mes.platform.web;

import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.exception.NotPermissionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

@RestControllerAdvice
public class ApiExceptionHandler {
    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

    private ResponseEntity<ApiResponse<Void>> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(new ApiResponse<>(status.value(), message, null, MDC.get("requestId")));
    }

    @ExceptionHandler(BusinessException.class)
    ResponseEntity<ApiResponse<Void>> business(BusinessException ex) { return error(ex.status(), ex.getMessage()); }

    @ExceptionHandler(NotLoginException.class)
    ResponseEntity<ApiResponse<Void>> unauthenticated() { return error(HttpStatus.UNAUTHORIZED, "请先登录"); }

    @ExceptionHandler(NotPermissionException.class)
    ResponseEntity<ApiResponse<Void>> forbidden() { return error(HttpStatus.FORBIDDEN, "没有此操作权限"); }

    @ExceptionHandler({org.springframework.web.servlet.resource.NoResourceFoundException.class,
            org.springframework.web.servlet.NoHandlerFoundException.class})
    ResponseEntity<ApiResponse<Void>> missingResource() { return error(HttpStatus.NOT_FOUND, "资源不存在"); }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiResponse<Void>> invalid(MethodArgumentNotValidException ex) {
        var field = ex.getBindingResult().getFieldErrors().stream().findFirst();
        return error(HttpStatus.BAD_REQUEST, field.map(e -> e.getField() + ": " + e.getDefaultMessage()).orElse("请求参数无效"));
    }

    @ExceptionHandler({HandlerMethodValidationException.class, org.springframework.web.bind.MissingRequestHeaderException.class, org.springframework.web.bind.MissingServletRequestParameterException.class, org.springframework.http.converter.HttpMessageNotReadableException.class,
            org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class})
    ResponseEntity<ApiResponse<Void>> invalidRequest() { return error(HttpStatus.BAD_REQUEST, "请求参数格式或范围无效"); }

    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<ApiResponse<Void>> unavailable(DataAccessException ex) {
        LOG.error("dependency_unavailable type={}", ex.getClass().getSimpleName());
        return error(HttpStatus.SERVICE_UNAVAILABLE, "依赖服务暂不可用，请稍后重试");
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiResponse<Void>> unexpected(Exception ex) {
        LOG.error("request_failed type={}", ex.getClass().getSimpleName());
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "请求失败，请凭请求编号联系管理员");
    }
}

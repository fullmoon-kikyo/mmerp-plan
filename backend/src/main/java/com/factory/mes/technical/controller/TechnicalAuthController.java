package com.factory.mes.technical.controller;

import cn.dev33.satoken.stp.StpUtil;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import com.factory.mes.platform.web.ApiResponse;
import com.factory.mes.platform.web.BusinessException;
import com.factory.mes.technical.dto.TechnicalDtos;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Local/test technical accounts only, never a replacement for the formal system module. */
@RestController
@Profile({"local","test"})
@RequestMapping(value="/api/auth", produces="application/json")
public class TechnicalAuthController {
    private final String password;
    public TechnicalAuthController(@Value("${mes.technical-password}") String password) {
        if(password.isBlank()) throw new IllegalStateException("MES_TECHNICAL_PASSWORD must be configured");
        this.password=password;
    }
    @PostMapping("/login")
    public ApiResponse<TechnicalDtos.Token> login(@Valid @RequestBody TechnicalDtos.Login input) {
        if(!List.of("validator","reader","other-workshop").contains(input.username()) ||
                !MessageDigest.isEqual(password.getBytes(StandardCharsets.UTF_8),input.password().getBytes(StandardCharsets.UTF_8))) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED,"账号或密码错误");
        }
        long actor = input.username().equals("reader")?1002:input.username().equals("other-workshop")?1003:1001;
        StpUtil.login(actor);
        var session=StpUtil.getSession();
        session.set("workshopId",actor==1003?2L:1L);
        session.set("username",input.username());
        session.set("permissions",actor==1002?List.of("tech:record:read"):
                List.of("tech:record:read","tech:record:create","tech:record:update","tech:audit:read"));
        return ApiResponse.ok(new TechnicalDtos.Token(StpUtil.getTokenValue()));
    }
    @PostMapping("/logout")
    @SecurityRequirement(name="bearerAuth")
    public ApiResponse<Void> logout() { StpUtil.logout();return ApiResponse.ok(null); }
    @GetMapping("/codes")
    @SecurityRequirement(name="bearerAuth")
    public ApiResponse<List<String>> codes() { return ApiResponse.ok(StpUtil.getPermissionList()); }
    @GetMapping("/user")
    @SecurityRequirement(name="bearerAuth")
    public ApiResponse<TechnicalDtos.User> user() {
        var session=StpUtil.getSession();
        String username=String.valueOf(session.get("username"));
        return ApiResponse.ok(new TechnicalDtos.User(StpUtil.getLoginIdAsString(),username,username,List.of("technical"),"/technical-validation","/mes-mark.svg","技术验证账号"));
    }
}

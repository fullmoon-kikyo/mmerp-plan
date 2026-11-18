package com.factory.mes.technical;

import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.stp.StpInterface;
import cn.dev33.satoken.stp.StpUtil;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class TechnicalSecurityConfiguration implements WebMvcConfigurer {
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new SaInterceptor(handler -> StpUtil.checkLogin()))
                .addPathPatterns("/api/**").excludePathPatterns("/api/auth/login","/api/system/**","/api/workflow/**");
    }
    @Bean
    StpInterface permissions() {
        return new StpInterface() {
            @Override public List<String> getPermissionList(Object loginId,String type) {
                Object stored=StpUtil.getSessionByLoginId(loginId).get("permissions");
                if(stored instanceof List<?> values) return values.stream().map(String::valueOf).toList();
                return List.of();
            }
            @Override public List<String> getRoleList(Object loginId,String type) { return List.of("technical"); }
        };
    }
}

package com.factory.mes.system;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.stp.StpLogic;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class SystemConfiguration implements WebMvcConfigurer {
    private final StpLogic logic=new StpLogic("system");
    public SystemConfiguration(){SaManager.putStpLogic(logic);}
    // A StpLogic Spring bean would replace StpUtil's default logic in Sa-Token's
    // auto-configuration. Keep this secondary login type explicitly owned here.
    public StpLogic loginLogic(){return logic;}
    @Override public void addInterceptors(InterceptorRegistry registry){
        registry.addInterceptor(new SaInterceptor(handler->logic.checkLogin()))
                .addPathPatterns("/api/system/**","/api/workflow/**").excludePathPatterns("/api/system/auth/login");
    }
}

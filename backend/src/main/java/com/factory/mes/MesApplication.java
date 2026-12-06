package com.factory.mes;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@MapperScan("com.factory.mes.technical.infrastructure")
public class MesApplication {
    public static void main(String[] args) {
        var application=new SpringApplication(MesApplication.class);
        if(Boolean.getBoolean("mes.worker")) {
            application.setWebApplicationType(WebApplicationType.NONE);
            application.setAdditionalProfiles("worker");
        }
        var context=application.run(args);
        if(context.getEnvironment().getProperty("mes.system.initialize-admin",Boolean.class,false)) context.close();
    }
}

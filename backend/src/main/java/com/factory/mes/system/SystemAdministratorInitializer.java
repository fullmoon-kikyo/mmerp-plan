package com.factory.mes.system;

import com.factory.mes.system.application.SystemService;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name="mes.system.initialize-admin",havingValue="true")
public class SystemAdministratorInitializer implements ApplicationRunner {
    private final SystemService service;
    private final String name;
    private final String passwordFile;
    public SystemAdministratorInitializer(SystemService service,@Value("${mes.system.admin-name}") String name,
            @Value("${mes.system.admin-password-file}") String passwordFile){this.service=service;this.name=name;this.passwordFile=passwordFile;}
    @Override public void run(ApplicationArguments args) throws Exception {
        String password=Files.readString(Path.of(passwordFile)).replaceFirst("\\r?\\n$","");
        service.initializeAdministrator(name,password);
        org.slf4j.LoggerFactory.getLogger(getClass()).info("system_administrator_initialized");
    }
}

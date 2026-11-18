package com.factory.mes.system.application;

import cn.dev33.satoken.stp.StpLogic;
import cn.dev33.satoken.stp.parameter.SaLoginParameter;
import com.factory.mes.platform.web.BusinessException;
import com.factory.mes.system.domain.PasswordHash;
import com.factory.mes.system.dto.SystemDtos.*;
import com.factory.mes.system.infrastructure.SystemRepository;
import java.util.List;
import com.factory.mes.system.SystemConfiguration;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class SystemService {
    private final SystemRepository repository;
    private final StpLogic login;
    private final TransactionTemplate transaction;
    public SystemService(SystemRepository repository,SystemConfiguration authentication,PlatformTransactionManager manager){
        this.repository=repository;this.login=authentication.loginLogic();this.transaction=new TransactionTemplate(manager);
    }
    private BusinessException refusal(HttpStatus status,String message){return new BusinessException(status,message);}
    private SystemRepository.Identity actor(){
        login.checkLogin();var user=repository.findUser(login.getLoginIdAsLong());
        if(user==null) throw refusal(HttpStatus.UNAUTHORIZED,"账号不存在，请重新登录");return user;
    }
    public long requireSystemIdentity(){return actor().id();}
    public boolean isAdministrator(){return actor().administrator();}
    public long requirePermission(String code){var user=actor();if(!user.administrator() && !repository.permissionCodes(user.id()).contains(code))throw refusal(HttpStatus.FORBIDDEN,"没有操作权限："+code);return user.id();}
    @Transactional
    public long initializeAdministrator(String name,String password){
        if(name==null || !name.matches("[A-Za-z0-9][A-Za-z0-9_.-]{0,63}") || password==null || password.length()<12 || password.length()>256)
            throw refusal(HttpStatus.BAD_REQUEST,"管理员登录名或密码格式无效");
        repository.lockBootstrap();
        if(repository.userCount()!=0)throw refusal(HttpStatus.CONFLICT,"系统已有账号，禁止重复初始化");
        long id=repository.insertUser(name,name,PasswordHash.encode(password),true,null);
        repository.audit(id,"ADMIN_INITIALIZED",id);return id;
    }
    public SystemToken authenticate(SystemLogin input){
        var user=repository.findByName(input.username());
        if(user==null || !PasswordHash.matches(input.password(),user.passwordHash()))throw refusal(HttpStatus.UNAUTHORIZED,"账号或密码错误");
        login.login(user.id(),new SaLoginParameter().setIsShare(false).setIsConcurrent(true));
        String token=login.getTokenValue();
        try {
            transaction.executeWithoutResult(status->{repository.audit(user.id(),"LOGIN",user.id());});
        } catch(RuntimeException failure){
            try{login.logoutByTokenValue(token);}catch(RuntimeException cleanup){failure.addSuppressed(cleanup);}
            throw failure;
        }
        return new SystemToken(token);
    }
    public void logout(){
        var user=actor();String token=login.getTokenValueNotNull();
        transaction.executeWithoutResult(status->{repository.audit(user.id(),"LOGOUT",user.id());});
        login.logoutByTokenValue(token);
    }
    public SystemUser user(){
        var user=actor();var roles=new java.util.ArrayList<>(repository.roleKeys(user.id()));roles.add("system-user");
        if(user.administrator())roles.add("system-admin");else {var codes=repository.permissionCodes(user.id());if(codes.stream().anyMatch(List.of("sys:dept:read","sys:role:read","sys:user:read","sys:setting:read")::contains))roles.add("system-management");if(codes.stream().anyMatch(List.of("wf:definition:read","wf:definition:manage","wf:instance:read","wf:instance:start","wf:task:process")::contains))roles.add("workflow-user");}
        return new SystemUser(Long.toString(user.id()),user.username(),user.displayName(),List.copyOf(roles),"/system/workspace","/mes-mark.svg","ERP/MES");
    }
    public List<String> codes(){var user=actor();return user.administrator()?SystemPermissions.codes():repository.permissionCodes(user.id());}
    public Workspace workspace(){var user=actor();return new Workspace(Long.toString(user.id()),user.username());}
    public UserPage users(String query,int page,int size){requirePermission("sys:user:read");return repository.users(query,page,size);}
    @Transactional
    public UserView createUser(CreateUser input){
        long admin=requirePermission("sys:user:create");long id;
        try{id=repository.insertUser(input.username(),input.displayName().strip(),PasswordHash.encode(input.password()),false,admin);}
        catch(DuplicateKeyException duplicate){throw refusal(HttpStatus.CONFLICT,"登录名已存在（不区分大小写）");}
        repository.audit(admin,"USER_CREATED",id);return repository.userView(id);
    }
    public AuditPage audits(int page,int size){requirePermission("sys:audit:read");return repository.audits(page,size);}
}

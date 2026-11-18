package com.factory.mes.system.application;

import cn.dev33.satoken.stp.StpLogic;
import cn.dev33.satoken.stp.parameter.SaLoginParameter;
import com.factory.mes.platform.web.BusinessException;
import com.factory.mes.system.domain.PasswordHash;
import com.factory.mes.system.dto.SystemDtos.*;
import com.factory.mes.system.infrastructure.SystemRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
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
    private String tokenHash(){return tokenHash(login.getTokenValueNotNull());}
    private String tokenHash(String token){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));}
        catch(java.security.NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}
    }
    @Transactional
    public long initializeAdministrator(String name,String password){
        if(name==null || !name.matches("[A-Za-z0-9][A-Za-z0-9_.-]{0,63}") || password==null || password.length()<12 || password.length()>256)
            throw refusal(HttpStatus.BAD_REQUEST,"管理员登录名或密码格式无效");
        repository.lockBootstrap();
        if(repository.userCount()!=0)throw refusal(HttpStatus.CONFLICT,"系统已有账号，禁止重复初始化");
        long id=repository.insertUser(name,name,PasswordHash.encode(password),true,null);
        repository.audit(id,"ADMIN_INITIALIZED",id,null,null);return id;
    }
    public SystemToken authenticate(SystemLogin input){
        var user=repository.findByName(input.username());
        if(user==null || !PasswordHash.matches(input.password(),user.passwordHash()))throw refusal(HttpStatus.UNAUTHORIZED,"账号或密码错误");
        login.login(user.id(),new SaLoginParameter().setIsShare(false).setIsConcurrent(true));
        String token=login.getTokenValue();
        try {
            transaction.executeWithoutResult(status->{repository.createContext(tokenHash(token),user.id());repository.audit(user.id(),"LOGIN",user.id(),null,null);});
        } catch(RuntimeException failure){
            try{login.logoutByTokenValue(token);}catch(RuntimeException cleanup){failure.addSuppressed(cleanup);}
            throw failure;
        }
        return new SystemToken(token);
    }
    public void logout(){
        var user=actor();String token=login.getTokenValueNotNull();
        transaction.executeWithoutResult(status->{repository.deleteContext(tokenHash(token),user.id());repository.audit(user.id(),"LOGOUT",user.id(),null,null);});
        login.logoutByTokenValue(token);
    }
    public SystemUser user(){
        var user=actor();var roles=new java.util.ArrayList<>(repository.roleKeys(user.id()));roles.add("system-user");
        if(user.administrator())roles.add("system-admin");else {var codes=repository.permissionCodes(user.id());if(codes.stream().anyMatch(c->c.startsWith("sys:")))roles.add("system-management");if(codes.stream().anyMatch(c->c.startsWith("wf:")))roles.add("workflow-user");}
        return new SystemUser(Long.toString(user.id()),user.username(),user.displayName(),List.copyOf(roles),"/system/workspace","/mes-mark.svg","机加（模具）车间");
    }
    public List<String> codes(){var user=actor();return user.administrator()?SystemPermissions.codes():repository.permissionCodes(user.id());}
    private SystemRepository.ContextRow contextRow(long user,boolean lock){
        var ctx=repository.context(tokenHash(),user,lock);if(ctx==null)throw refusal(HttpStatus.UNAUTHORIZED,"会话上下文不存在，请重新登录");return ctx;
    }
    @Transactional(readOnly=true)
    public SessionContext context(){
        var user=actor();var ctx=contextRow(user.id(),false);
        return new SessionContext(ctx.workshopId()==null?null:ctx.workshopId().toString(),ctx.workshopName(),ctx.version(),repository.workshops(user.id()));
    }
    @Transactional
    public SessionContext switchWorkshop(SwitchWorkshop input){
        var user=actor();var ctx=contextRow(user.id(),true);
        if(ctx.version()!=input.expectedVersion())throw refusal(HttpStatus.CONFLICT,"车间上下文已变化，请刷新后重试");
        long target=parseId(input.workshopId());
        if(!repository.authorized(user.id(),target))throw refusal(HttpStatus.FORBIDDEN,"没有目标车间的使用权限");
        if(ctx.workshopId()!=null && ctx.workshopId()==target)return context();
        repository.switchContext(ctx.id(),target);repository.audit(user.id(),"WORKSHOP_SWITCHED",user.id(),ctx.workshopId(),target);
        return context();
    }
    @Transactional(readOnly=true)
    public Workspace workspace(int expectedVersion){
        var user=actor();var ctx=contextRow(user.id(),false);
        if(ctx.version()!=expectedVersion)throw refusal(HttpStatus.CONFLICT,"车间上下文已变化，请刷新后重试");
        if(ctx.workshopId()==null)throw refusal(HttpStatus.CONFLICT,"请先选择当前车间");
        if(!repository.authorized(user.id(),ctx.workshopId()))throw refusal(HttpStatus.FORBIDDEN,"当前车间授权无效");
        return new Workspace(Long.toString(user.id()),user.username(),ctx.workshopId().toString(),ctx.workshopName(),ctx.version());
    }
    public List<Workshop> workshops(){var user=actor();return repository.workshops(user.administrator()?null:user.id());}
    @Transactional
    public Workshop createWorkshop(CreateWorkshop input){
        long admin=requirePermission("sys:workshop:create");long id=repository.insertWorkshop(input.name().strip(),admin);
        repository.audit(admin,"WORKSHOP_CREATED",null,null,id);return new Workshop(Long.toString(id),input.name().strip());
    }
    public UserPage users(String query,int page,int size){requirePermission("sys:user:read");return repository.users(query,page,size);}
    @Transactional
    public UserView createUser(CreateUser input){
        long admin=requirePermission("sys:user:create");long id;
        try{id=repository.insertUser(input.username(),input.displayName().strip(),PasswordHash.encode(input.password()),false,admin);}
        catch(DuplicateKeyException duplicate){throw refusal(HttpStatus.CONFLICT,"登录名已存在（不区分大小写）");}
        if(!input.workshopIds().isEmpty())requirePermission("sys:workshop:grant");
        grant(id,input.workshopIds(),admin);repository.audit(admin,"USER_CREATED",id,null,null);return repository.userView(id);
    }
    @Transactional
    public UserView grantWorkshops(long user,GrantWorkshops input){long admin=requirePermission("sys:workshop:grant");if(repository.findUser(user)==null)throw refusal(HttpStatus.NOT_FOUND,"账号不存在");grant(user,input.workshopIds(),admin);return repository.userView(user);}
    private void grant(long user,List<String> workshops,long actor){
        for(long id:workshops.stream().map(this::parseId).distinct().sorted().toList()){
            if(!repository.workshopExists(id))throw refusal(HttpStatus.BAD_REQUEST,"授权车间不存在");
            if(repository.grant(user,id,actor)>0)repository.audit(actor,"WORKSHOP_GRANTED",user,null,id);
        }
    }
    private long parseId(String value){try{return Long.parseLong(value);}catch(NumberFormatException invalid){throw refusal(HttpStatus.BAD_REQUEST,"车间编号超出有效范围");}}
    public AuditPage audits(int page,int size){requirePermission("sys:audit:read");return repository.audits(page,size);}
}

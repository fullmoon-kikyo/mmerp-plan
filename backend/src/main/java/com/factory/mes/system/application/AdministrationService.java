package com.factory.mes.system.application;

import com.factory.mes.platform.web.BusinessException;
import com.factory.mes.system.dto.AdministrationDtos.*;
import com.factory.mes.system.dto.SystemDtos.UserView;
import com.factory.mes.system.infrastructure.AdministrationRepository;
import com.factory.mes.system.infrastructure.SystemRepository;
import java.util.List;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdministrationService {
    private final AdministrationRepository repository;
    private final SystemService system;
    private final SystemRepository users;
    private final List<com.factory.mes.system.SystemRoleReferenceQuery> references;
    public AdministrationService(AdministrationRepository repository,SystemService system,SystemRepository users,List<com.factory.mes.system.SystemRoleReferenceQuery> references){this.repository=repository;this.system=system;this.users=users;this.references=references;}
    private BusinessException reject(HttpStatus status,String message){return new BusinessException(status,message);}
    private void version(Integer current,int expected){if(current==null)throw reject(HttpStatus.NOT_FOUND,"记录不存在");if(current!=expected)throw reject(HttpStatus.CONFLICT,"数据已变化，请刷新后重试");}
    private Long id(String value){if(value==null)return null;try{return Long.valueOf(value);}catch(NumberFormatException failure){throw reject(HttpStatus.BAD_REQUEST,"编号超出有效范围");}}
    private long command(String code){long actor=system.requirePermission(code);repository.lock();return actor;}
    private AuditDetail detail(String name,Integer before,Integer after,List<String> oldCodes,List<String> newCodes){return new AuditDetail(1,name,before,after,oldCodes,newCodes);}
    public List<Permission> permissions(){system.requireSystemIdentity();return SystemPermissions.CATALOG;}
    public RolePage rolePage(String query,int page,int size){system.requirePermission("sys:role:read");return repository.rolePage(query,page,size);}
    public SettingPage settingPage(String query,int page,int size){system.requirePermission("sys:setting:read");return repository.settingPage(query,page,size);}
    public List<RoleView> roles(){system.requirePermission("sys:role:read");return repository.roles();}
    private void checkRole(RoleWrite input,long actor,Long role){
        if(List.of("system-admin","system-user","system-management","workflow-user").contains(input.roleKey()))throw reject(HttpStatus.BAD_REQUEST,"角色编码为系统保留标识");
        if(!SystemPermissions.codes().containsAll(input.permissions()))throw reject(HttpStatus.BAD_REQUEST,"包含未定义的权限码");
        if(!system.isAdministrator()){
            if(!system.codes().containsAll(input.permissions()))throw reject(HttpStatus.FORBIDDEN,"不能授予自己没有的权限");
            if(role!=null && !system.codes().containsAll(repository.role(role).permissions()))throw reject(HttpStatus.FORBIDDEN,"不能修改超出自身权限的角色");
            if(role!=null && repository.roleAssignedTo(role,actor))throw reject(HttpStatus.FORBIDDEN,"不能修改自己所属角色的权限");
        }
    }
    @Transactional public RoleView createRole(RoleWrite input){
        long actor=command("sys:role:create");checkRole(input,actor,null);long role;
        try{role=repository.insertRole(input,actor);}catch(DuplicateKeyException duplicate){throw reject(HttpStatus.CONFLICT,"角色编码或名称已存在");}
        repository.replacePermissions(role,input.permissions());var result=repository.role(role);
        repository.audit(actor,"ROLE_CREATED","ROLE",role,detail(result.name(),null,0,List.of(),result.permissions()));return result;
    }
    @Transactional public RoleView updateRole(long role,RoleWrite input){
        long actor=command("sys:role:update");var previous=repository.role(role);version(previous==null?null:previous.version(),input.expectedVersion());checkRole(input,actor,role);
        if(!input.enabled() && (repository.roleAssigned(role) || references.stream().anyMatch(r->r.referencesRole(role))))throw reject(HttpStatus.CONFLICT,"角色已分配给用户，不能停用");
        try{repository.updateRole(role,input);}catch(DuplicateKeyException duplicate){throw reject(HttpStatus.CONFLICT,"角色编码或名称已存在");}
        repository.replacePermissions(role,input.permissions());var result=repository.role(role);
        repository.audit(actor,"ROLE_UPDATED","ROLE",role,detail(result.name(),previous.version(),result.version(),previous.permissions(),result.permissions()));return result;
    }
    @Transactional public void deleteRole(long role,int expected){
        long actor=command("sys:role:delete");var previous=repository.role(role);version(previous==null?null:previous.version(),expected);
        if(repository.roleAssigned(role) || references.stream().anyMatch(r->r.referencesRole(role)))throw reject(HttpStatus.CONFLICT,"角色已分配给用户，不能删除");
        repository.deleteRole(role);repository.audit(actor,"ROLE_DELETED","ROLE",role,detail(previous.name(),previous.version(),null,previous.permissions(),List.of()));
    }
    @Transactional public UserView assignRoles(long user,RoleAssignment input){
        long actor=command("sys:user:role");version(repository.userVersion(user),input.expectedVersion());
        boolean administrator=system.isAdministrator();
        List<String> grantable=administrator?List.of():system.codes();
        if(user==actor && !administrator)throw reject(HttpStatus.FORBIDDEN,"不能调整自己的角色");
        var roles=input.roleIds().stream().map(this::id).distinct().sorted().toList();var available=repository.roles();
        for(long role:roles){var found=available.stream().filter(r->r.id().equals(Long.toString(role)) && r.enabled()).findFirst().orElseThrow(()->reject(HttpStatus.BAD_REQUEST,"包含不存在或已停用的角色"));
            if(!administrator && !grantable.containsAll(found.permissions()))throw reject(HttpStatus.FORBIDDEN,"不能分配超出自身权限的角色");}
        var before=repository.userRoles(user);repository.replaceUserRoles(user,roles,actor);
        repository.audit(actor,"USER_ROLES_CHANGED","USER",user,detail(users.findUser(user).username(),input.expectedVersion(),input.expectedVersion()+1,before,roles.stream().map(String::valueOf).toList()));return users.userView(user);
    }
    public List<Department> departments(){system.requirePermission("sys:dept:read");return repository.departments();}
    private Long parent(DepartmentWrite input,Long current){Long parent=id(input.parentId());if(parent!=null){if(repository.department(parent)==null)throw reject(HttpStatus.BAD_REQUEST,"上级部门不存在");if(current!=null && repository.descendant(current,parent))throw reject(HttpStatus.CONFLICT,"不能将自身或下级部门设为上级");}return parent;}
    @Transactional public Department createDepartment(DepartmentWrite input){
        long actor=command("sys:dept:create");Long parent=parent(input,null);long dept;
        try{dept=repository.insertDepartment(parent,input,actor);}catch(DuplicateKeyException duplicate){throw reject(HttpStatus.CONFLICT,"同级部门名称已存在");}
        repository.audit(actor,"DEPARTMENT_CREATED","DEPARTMENT",dept,detail(input.name(),null,0,List.of(),List.of("parent="+parent,"sort="+input.sortOrder())));return repository.department(dept);
    }
    @Transactional public Department updateDepartment(long dept,DepartmentWrite input){
        long actor=command("sys:dept:update");var previous=repository.department(dept);version(previous==null?null:previous.version(),input.expectedVersion());Long parent=parent(input,dept);
        try{repository.updateDepartment(dept,parent,input);}catch(DuplicateKeyException duplicate){throw reject(HttpStatus.CONFLICT,"同级部门名称已存在");}
        repository.audit(actor,"DEPARTMENT_UPDATED","DEPARTMENT",dept,detail(input.name(),previous.version(),previous.version()+1,List.of("name="+previous.name(),"parent="+previous.parentId(),"sort="+previous.sortOrder()),List.of("name="+input.name(),"parent="+parent,"sort="+input.sortOrder())));return repository.department(dept);
    }
    @Transactional public void deleteDepartment(long dept,int expected){
        long actor=command("sys:dept:delete");var previous=repository.department(dept);version(previous==null?null:previous.version(),expected);
        if(repository.departmentReferenced(dept))throw reject(HttpStatus.CONFLICT,"部门存在下级部门或所属用户，不能删除");
        repository.deleteDepartment(dept);repository.audit(actor,"DEPARTMENT_DELETED","DEPARTMENT",dept,detail(previous.name(),previous.version(),null,List.of(),List.of()));
    }
    @Transactional public UserView assignDepartment(long user,DepartmentAssignment input){
        long actor=command("sys:user:department");version(repository.userVersion(user),input.expectedVersion());String previousDepartment=users.userView(user).departmentId();Long dept=id(input.departmentId());
        if(dept!=null && repository.department(dept)==null)throw reject(HttpStatus.BAD_REQUEST,"所属部门不存在");repository.setUserDepartment(user,dept);
        repository.audit(actor,"USER_DEPARTMENT_CHANGED","USER",user,detail(users.findUser(user).username(),input.expectedVersion(),input.expectedVersion()+1,List.of("department="+previousDepartment),List.of("department="+dept)));return users.userView(user);
    }
    public List<Setting> settings(){system.requirePermission("sys:setting:read");return repository.settings();}
    public Appearance appearance(){system.requireSystemIdentity();return new Appearance(repository.applicationName());}
    private void validateSetting(SettingWrite input){if(input.settingKey().equals("app.name") && (input.value().isBlank() || input.value().length()>80))throw reject(HttpStatus.BAD_REQUEST,"系统名称须为1至80位非空文字");}
    @Transactional public Setting createSetting(SettingWrite input){
        long actor=command("sys:setting:create");validateSetting(input);long setting;
        try{setting=repository.insertSetting(input,actor);}catch(DuplicateKeyException duplicate){throw reject(HttpStatus.CONFLICT,"参数键已存在");}
        repository.audit(actor,"SETTING_CREATED","SETTING",setting,detail(input.settingKey(),null,0,List.of(),List.of()));return repository.setting(setting);
    }
    @Transactional public Setting updateSetting(long setting,SettingWrite input){
        long actor=command("sys:setting:update");var previous=repository.setting(setting);version(previous==null?null:previous.version(),input.expectedVersion());
        if(previous.builtIn() && !previous.settingKey().equals(input.settingKey()))throw reject(HttpStatus.CONFLICT,"内置参数不可修改键名");validateSetting(input);
        try{repository.updateSetting(setting,input);}catch(DuplicateKeyException duplicate){throw reject(HttpStatus.CONFLICT,"参数键已存在");}
        repository.audit(actor,"SETTING_UPDATED","SETTING",setting,detail(input.settingKey(),previous.version(),previous.version()+1,List.of(),List.of()));return repository.setting(setting);
    }
    @Transactional public void deleteSetting(long setting,int expected){
        long actor=command("sys:setting:delete");var previous=repository.setting(setting);version(previous==null?null:previous.version(),expected);
        if(previous.builtIn())throw reject(HttpStatus.CONFLICT,"内置参数不可删除");repository.deleteSetting(setting);
        repository.audit(actor,"SETTING_DELETED","SETTING",setting,detail(previous.settingKey(),previous.version(),null,List.of(),List.of()));
    }
}

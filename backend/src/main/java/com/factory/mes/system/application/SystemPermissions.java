package com.factory.mes.system.application;

import com.factory.mes.system.dto.AdministrationDtos.Permission;
import java.util.List;

public final class SystemPermissions {
    private SystemPermissions() {}
    public static final List<Permission> CATALOG=List.of(
        new Permission("sys:user:read","查看账号"),new Permission("sys:user:create","创建账号"),
        new Permission("sys:user:role","分配账号角色"),new Permission("sys:user:department","调整所属部门"),
        new Permission("sys:workshop:read","查看车间"),new Permission("sys:workshop:create","创建车间"),new Permission("sys:workshop:grant","授权车间"),
        new Permission("sys:audit:read","查看操作记录"),
        new Permission("sys:dept:read","查看部门"),new Permission("sys:dept:create","创建部门"),new Permission("sys:dept:update","修改部门"),new Permission("sys:dept:delete","删除部门"),
        new Permission("sys:role:read","查看角色"),new Permission("sys:role:create","创建角色"),new Permission("sys:role:update","修改角色"),new Permission("sys:role:delete","删除角色"),
        new Permission("sys:setting:read","查看系统参数"),new Permission("sys:setting:create","创建系统参数"),new Permission("sys:setting:update","修改系统参数"),new Permission("sys:setting:delete","删除系统参数"),
        new Permission("wf:definition:read","查看审批定义"),new Permission("wf:definition:manage","配置审批定义"),
        new Permission("wf:instance:read","查看本人审批"),new Permission("wf:instance:start","提交业务审批"),
        new Permission("wf:task:process","处理审批任务"),new Permission("wf:task:transfer","转办审批任务"));
    public static List<String> codes(){return CATALOG.stream().map(Permission::code).toList();}
}

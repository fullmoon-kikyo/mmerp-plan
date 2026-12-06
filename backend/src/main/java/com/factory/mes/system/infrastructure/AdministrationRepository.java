package com.factory.mes.system.infrastructure;

import com.factory.mes.system.dto.AdministrationDtos.*;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

@Repository
public class AdministrationRepository {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    public AdministrationRepository(JdbcTemplate jdbc,ObjectMapper json){this.jdbc=jdbc;this.json=json;}
    public void lock(){jdbc.execute("SELECT pg_advisory_xact_lock(61001502)");}
    private static final String ROLE_SELECT="SELECT r.*,COALESCE((SELECT array_agg(permission_code ORDER BY permission_code) FROM sys_role_permission WHERE role_id=r.id),ARRAY[]::varchar[]) AS permissions FROM sys_role r";
    private static final org.springframework.jdbc.core.RowMapper<RoleView> ROLE_MAPPER=(rs,n)->new RoleView(rs.getString("id"),rs.getString("role_key"),rs.getString("name"),rs.getBoolean("enabled"),rs.getInt("version"),List.of((String[])rs.getArray("permissions").getArray()));
    private static final org.springframework.jdbc.core.RowMapper<Setting> SETTING_MAPPER=(rs,n)->new Setting(rs.getString("id"),rs.getString("setting_key"),rs.getString("name"),rs.getString("value"),rs.getBoolean("built_in"),rs.getInt("version"));
    public RolePage rolePage(String query,int page,int size){
        String filter=" WHERE position(? IN r.role_key)>0 OR position(? IN r.name)>0";
        var items=jdbc.query(ROLE_SELECT+filter+" ORDER BY r.id LIMIT ? OFFSET ?",ROLE_MAPPER,query,query,size,(long)(page-1)*size);
        long total=jdbc.queryForObject("SELECT count(*) FROM sys_role r"+filter,Long.class,query,query);return new RolePage(items,total,page,size);
    }
    public SettingPage settingPage(String query,int page,int size){
        String filter=" WHERE position(? IN setting_key)>0 OR position(? IN name)>0";
        var items=jdbc.query("SELECT * FROM sys_setting"+filter+" ORDER BY id LIMIT ? OFFSET ?",SETTING_MAPPER,query,query,size,(long)(page-1)*size);
        long total=jdbc.queryForObject("SELECT count(*) FROM sys_setting"+filter,Long.class,query,query);return new SettingPage(items,total,page,size);
    }
    public List<RoleView> roles(){return jdbc.query(ROLE_SELECT+" ORDER BY r.id",ROLE_MAPPER);}
    public RoleView role(long id){return jdbc.query(ROLE_SELECT+" WHERE r.id=?",ROLE_MAPPER,id).stream().findFirst().orElse(null);}
    public long insertRole(RoleWrite input,long actor){return jdbc.queryForObject("INSERT INTO sys_role(role_key,name,enabled,created_by) VALUES (?,?,?,?) RETURNING id",Long.class,input.roleKey(),input.name().strip(),input.enabled(),actor);}
    public void updateRole(long id,RoleWrite input){jdbc.update("UPDATE sys_role SET role_key=?,name=?,enabled=?,version=version+1,updated_at=CURRENT_TIMESTAMP WHERE id=?",input.roleKey(),input.name().strip(),input.enabled(),id);}
    public void replacePermissions(long id,List<String> codes){jdbc.update("DELETE FROM sys_role_permission WHERE role_id=?",id);for(String code:codes.stream().distinct().sorted().toList())jdbc.update("INSERT INTO sys_role_permission(role_id,permission_code) VALUES (?,?)",id,code);}
    public boolean roleAssigned(long id){return jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM sys_user_role WHERE role_id=?)",Boolean.class,id);}
    public boolean roleAssignedTo(long id,long user){return jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM sys_user_role WHERE role_id=? AND user_id=?)",Boolean.class,id,user);}
    public void deleteRole(long id){jdbc.update("DELETE FROM sys_role_permission WHERE role_id=?",id);jdbc.update("DELETE FROM sys_role WHERE id=?",id);}
    public Integer userVersion(long id){return jdbc.query("SELECT version FROM sys_user WHERE id=? FOR UPDATE",(rs,n)->rs.getInt(1),id).stream().findFirst().orElse(null);}
    public List<String> userRoles(long id){return jdbc.queryForList("SELECT role_id::text FROM sys_user_role WHERE user_id=? ORDER BY role_id",String.class,id);}
    public void replaceUserRoles(long user,List<Long> roles,long actor){jdbc.update("DELETE FROM sys_user_role WHERE user_id=?",user);for(long role:roles)jdbc.update("INSERT INTO sys_user_role(user_id,role_id,assigned_by) VALUES (?,?,?)",user,role,actor);jdbc.update("UPDATE sys_user SET version=version+1 WHERE id=?",user);}
    public List<Department> departments(){return jdbc.query("SELECT id,parent_id,name,sort_order,version FROM sys_department ORDER BY sort_order,id",(rs,n)->new Department(rs.getString("id"),rs.getString("parent_id"),rs.getString("name"),rs.getInt("sort_order"),rs.getInt("version")));}
    public Department department(long id){return departments().stream().filter(d->d.id().equals(Long.toString(id))).findFirst().orElse(null);}
    public boolean descendant(long root,long candidate){return jdbc.queryForObject("WITH RECURSIVE descendants AS (SELECT id FROM sys_department WHERE id=? UNION ALL SELECT d.id FROM sys_department d JOIN descendants p ON d.parent_id=p.id) SELECT EXISTS(SELECT 1 FROM descendants WHERE id=?)",Boolean.class,root,candidate);}
    public long insertDepartment(Long parent,DepartmentWrite input,long actor){return jdbc.queryForObject("INSERT INTO sys_department(parent_id,name,sort_order,created_by) VALUES (?,?,?,?) RETURNING id",Long.class,parent,input.name().strip(),input.sortOrder(),actor);}
    public void updateDepartment(long id,Long parent,DepartmentWrite input){jdbc.update("UPDATE sys_department SET parent_id=?,name=?,sort_order=?,version=version+1,updated_at=CURRENT_TIMESTAMP WHERE id=?",parent,input.name().strip(),input.sortOrder(),id);}
    public boolean departmentReferenced(long id){return jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM sys_department WHERE parent_id=?) OR EXISTS(SELECT 1 FROM sys_user WHERE department_id=?)",Boolean.class,id,id);}
    public void deleteDepartment(long id){jdbc.update("DELETE FROM sys_department WHERE id=?",id);}
    public void setUserDepartment(long user,Long department){jdbc.update("UPDATE sys_user SET department_id=?,version=version+1 WHERE id=?",department,user);}
    public List<Setting> settings(){return jdbc.query("SELECT id,setting_key,name,value,built_in,version FROM sys_setting ORDER BY id",(rs,n)->new Setting(rs.getString("id"),rs.getString("setting_key"),rs.getString("name"),rs.getString("value"),rs.getBoolean("built_in"),rs.getInt("version")));}
    public Setting setting(long id){return settings().stream().filter(s->s.id().equals(Long.toString(id))).findFirst().orElse(null);}
    public String applicationName(){return jdbc.queryForObject("SELECT value FROM sys_setting WHERE setting_key='app.name'",String.class);}
    public long insertSetting(SettingWrite input,long actor){return jdbc.queryForObject("INSERT INTO sys_setting(setting_key,name,value,created_by) VALUES (?,?,?,?) RETURNING id",Long.class,input.settingKey(),input.name().strip(),input.value(),actor);}
    public void updateSetting(long id,SettingWrite input){jdbc.update("UPDATE sys_setting SET setting_key=?,name=?,value=?,version=version+1,updated_at=CURRENT_TIMESTAMP WHERE id=?",input.settingKey(),input.name().strip(),input.value(),id);}
    public void deleteSetting(long id){jdbc.update("DELETE FROM sys_setting WHERE id=?",id);}
    public void audit(long actor,String action,String type,long target,AuditDetail detail){jdbc.update("INSERT INTO sys_audit(actor_id,action,target_type,target_id,detail_json) VALUES (?,?,?,?,?::jsonb)",actor,action,type,target,json.writeValueAsString(detail));}
}

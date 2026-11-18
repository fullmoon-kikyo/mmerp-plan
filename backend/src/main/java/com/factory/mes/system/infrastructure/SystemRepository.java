package com.factory.mes.system.infrastructure;

import com.factory.mes.system.dto.SystemDtos.*;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class SystemRepository {
    private final JdbcTemplate jdbc;
    public SystemRepository(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public record Identity(long id,String username,String displayName,String passwordHash,boolean administrator) {
        @Override public String toString(){return "Identity[id="+id+",credentials=REDACTED]";}
    }
    private static final org.springframework.jdbc.core.RowMapper<Identity> IDENTITY=(rs,n)->
            new Identity(rs.getLong("id"),rs.getString("username"),rs.getString("display_name"),rs.getString("password_hash"),rs.getBoolean("is_administrator"));
    public Identity findByName(String username){return jdbc.query("SELECT * FROM sys_user WHERE username_key=?",IDENTITY,username.toLowerCase(java.util.Locale.ROOT)).stream().findFirst().orElse(null);}
    public List<String> permissionCodes(long user){return jdbc.queryForList("SELECT DISTINCT p.permission_code FROM sys_user_role u JOIN sys_role r ON r.id=u.role_id AND r.enabled JOIN sys_role_permission p ON p.role_id=r.id WHERE u.user_id=? ORDER BY p.permission_code",String.class,user);}
    public List<String> roleKeys(long user){return jdbc.queryForList("SELECT r.role_key FROM sys_user_role u JOIN sys_role r ON r.id=u.role_id AND r.enabled WHERE u.user_id=? ORDER BY r.role_key",String.class,user);}
    public Identity findUser(long id){return jdbc.query("SELECT * FROM sys_user WHERE id=?",IDENTITY,id).stream().findFirst().orElse(null);}
    public void lockBootstrap(){jdbc.execute("SELECT pg_advisory_xact_lock(61001501)");}
    public long userCount(){return jdbc.queryForObject("SELECT count(*) FROM sys_user",Long.class);}
    public long insertUser(String name,String display,String hash,boolean admin,Long actor){
        return jdbc.queryForObject("INSERT INTO sys_user(username,display_name,password_hash,is_administrator,created_by) VALUES (?,?,?,?,?) RETURNING id",Long.class,name,display,hash,admin,actor);
    }
    public void audit(long actor,String action,Long subject){jdbc.update("INSERT INTO sys_audit(actor_id,action,subject_user_id) VALUES (?,?,?)",actor,action,subject);}
    public UserPage users(String query,int page,int size){
        String filter=" WHERE position(lower(?) IN u.username_key)>0 OR position(? IN u.display_name)>0";
        long count=jdbc.queryForObject("SELECT count(*) FROM sys_user u"+filter,Long.class,query,query);
        var rows=jdbc.query("SELECT u.id,u.username,u.display_name,u.department_id,u.version,(SELECT string_agg(role_id::text,',' ORDER BY role_id) FROM sys_user_role WHERE user_id=u.id) AS role_ids FROM sys_user u"+filter+" ORDER BY u.id DESC LIMIT ? OFFSET ?",
                (rs,n)->new UserView(rs.getString("id"),rs.getString("username"),rs.getString("display_name"),rs.getString("role_ids")==null?List.of():List.of(rs.getString("role_ids").split(",")),rs.getString("department_id"),rs.getInt("version")),query,query,size,(long)(page-1)*size);
        return new UserPage(rows,count,page,size);
    }
    public UserView userView(long id){
        Identity user=findUser(id);return new UserView(Long.toString(id),user.username(),user.displayName(),jdbc.queryForList("SELECT role_id::text FROM sys_user_role WHERE user_id=? ORDER BY role_id",String.class,id),jdbc.queryForObject("SELECT department_id::text FROM sys_user WHERE id=?",String.class,id),jdbc.queryForObject("SELECT version FROM sys_user WHERE id=?",Integer.class,id));
    }
    public AuditPage audits(int page,int size){
        var items=jdbc.query("""
                SELECT a.id,u.display_name,a.action,s.username,a.occurred_at,a.target_type,a.target_id,a.detail_json::text
                FROM sys_audit a JOIN sys_user u ON u.id=a.actor_id LEFT JOIN sys_user s ON s.id=a.subject_user_id
                ORDER BY a.id DESC LIMIT ? OFFSET ?
                """,(rs,n)->new AuditView(rs.getString("id"),rs.getString("display_name"),rs.getString("action"),rs.getString("username"),rs.getTimestamp("occurred_at").toInstant(),rs.getString("target_type"),rs.getString("target_id"),rs.getString("detail_json")),size,(long)(page-1)*size);
        return new AuditPage(items,jdbc.queryForObject("SELECT count(*) FROM sys_audit",Long.class),page,size);
    }
}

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
    public record ContextRow(long id,long userId,Long workshopId,String workshopName,int version) {}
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
    public List<Workshop> workshops(Long user){
        String sql=user==null?"SELECT id,name FROM sys_workshop ORDER BY id":"SELECT w.id,w.name FROM sys_workshop w JOIN sys_user_workshop a ON a.workshop_id=w.id WHERE a.user_id=? ORDER BY w.id";
        return user==null?jdbc.query(sql,(rs,n)->new Workshop(rs.getString("id"),rs.getString("name"))):jdbc.query(sql,(rs,n)->new Workshop(rs.getString("id"),rs.getString("name")),user);
    }
    public long insertWorkshop(String name,long actor){return jdbc.queryForObject("INSERT INTO sys_workshop(name,created_by) VALUES (?,?) RETURNING id",Long.class,name,actor);}
    public boolean workshopExists(long id){return jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM sys_workshop WHERE id=?)",Boolean.class,id);}
    public boolean authorized(long user,long workshop){return jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM sys_user_workshop WHERE user_id=? AND workshop_id=?)",Boolean.class,user,workshop);}
    public int grant(long user,long workshop,long actor){return jdbc.update("INSERT INTO sys_user_workshop(user_id,workshop_id,granted_by) VALUES (?,?,?) ON CONFLICT(user_id,workshop_id) DO NOTHING",user,workshop,actor);}
    public void createContext(String hash,long user){jdbc.update("INSERT INTO sys_session_context(token_hash,user_id) VALUES (?,?)",hash,user);}
    public ContextRow context(String hash,long user,boolean lock){
        return jdbc.query("SELECT c.id,c.user_id,c.workshop_id,c.version,w.name FROM sys_session_context c LEFT JOIN sys_workshop w ON w.id=c.workshop_id WHERE c.token_hash=? AND c.user_id=?"+(lock?" FOR UPDATE OF c":""),
                (rs,n)->new ContextRow(rs.getLong("id"),rs.getLong("user_id"),rs.getObject("workshop_id",Long.class),rs.getString("name"),rs.getInt("version")),hash,user).stream().findFirst().orElse(null);
    }
    public void switchContext(long id,long workshop){jdbc.update("UPDATE sys_session_context SET workshop_id=?,version=version+1,updated_at=CURRENT_TIMESTAMP WHERE id=?",workshop,id);}
    public void deleteContext(String hash,long user){jdbc.update("DELETE FROM sys_session_context WHERE token_hash=? AND user_id=?",hash,user);}
    public void audit(long actor,String action,Long subject,Long from,Long to){jdbc.update("INSERT INTO sys_audit(actor_id,action,subject_user_id,from_workshop_id,to_workshop_id) VALUES (?,?,?,?,?)",actor,action,subject,from,to);}
    public UserPage users(String query,int page,int size){
        String filter=" WHERE position(lower(?) IN u.username_key)>0 OR position(? IN u.display_name)>0";
        long count=jdbc.queryForObject("SELECT count(*) FROM sys_user u"+filter,Long.class,query,query);
        var rows=jdbc.query("SELECT u.id,u.username,u.display_name,u.department_id,u.version,(SELECT string_agg(role_id::text,',' ORDER BY role_id) FROM sys_user_role WHERE user_id=u.id) AS role_ids,string_agg(a.workshop_id::text,',' ORDER BY a.workshop_id) AS workshop_ids FROM sys_user u LEFT JOIN sys_user_workshop a ON a.user_id=u.id"+filter+" GROUP BY u.id ORDER BY u.id DESC LIMIT ? OFFSET ?",
                (rs,n)->new UserView(rs.getString("id"),rs.getString("username"),rs.getString("display_name"),rs.getString("workshop_ids")==null?List.of():List.of(rs.getString("workshop_ids").split(",")),rs.getString("role_ids")==null?List.of():List.of(rs.getString("role_ids").split(",")),rs.getString("department_id"),rs.getInt("version")),query,query,size,(long)(page-1)*size);
        return new UserPage(rows,count,page,size);
    }
    public UserView userView(long id){
        Identity user=findUser(id);return new UserView(Long.toString(id),user.username(),user.displayName(),workshops(id).stream().map(Workshop::id).toList(),jdbc.queryForList("SELECT role_id::text FROM sys_user_role WHERE user_id=? ORDER BY role_id",String.class,id),jdbc.queryForObject("SELECT department_id::text FROM sys_user WHERE id=?",String.class,id),jdbc.queryForObject("SELECT version FROM sys_user WHERE id=?",Integer.class,id));
    }
    public AuditPage audits(int page,int size){
        var items=jdbc.query("""
                SELECT a.id,u.display_name,a.action,s.username,f.name AS from_name,t.name AS to_name,a.occurred_at,a.target_type,a.target_id,a.detail_json::text
                FROM sys_audit a JOIN sys_user u ON u.id=a.actor_id LEFT JOIN sys_user s ON s.id=a.subject_user_id
                LEFT JOIN sys_workshop f ON f.id=a.from_workshop_id LEFT JOIN sys_workshop t ON t.id=a.to_workshop_id
                ORDER BY a.id DESC LIMIT ? OFFSET ?
                """,(rs,n)->new AuditView(rs.getString("id"),rs.getString("display_name"),rs.getString("action"),rs.getString("username"),rs.getString("from_name"),rs.getString("to_name"),rs.getTimestamp("occurred_at").toInstant(),rs.getString("target_type"),rs.getString("target_id"),rs.getString("detail_json")),size,(long)(page-1)*size);
        return new AuditPage(items,jdbc.queryForObject("SELECT count(*) FROM sys_audit",Long.class),page,size);
    }
}

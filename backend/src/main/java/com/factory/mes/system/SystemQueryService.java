package com.factory.mes.system;

import com.factory.mes.system.application.SystemService;
import com.factory.mes.platform.web.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.ArrayList;

@Service
public class SystemQueryService {
 public record Actor(long id,String name) {}
 public record Context(Actor actor,long workshopId,int version) {}
 public record UserReference(String id,String username,String name) {}
 public record RoleGroup(String id,String name,List<UserReference> members) {}
 private final SystemService system;
 private final JdbcTemplate jdbc;
 public SystemQueryService(SystemService system,JdbcTemplate jdbc){this.system=system;this.jdbc=jdbc;}
 public Actor requirePermission(String code){system.requirePermission(code);var user=system.user();return new Actor(Long.parseLong(user.userId()),user.realName());}
 public Actor requireAnyPermission(String... codes){var current=system.codes();if(java.util.Arrays.stream(codes).noneMatch(current::contains))throw new BusinessException(HttpStatus.FORBIDDEN,"没有审批访问权限");var user=system.user();return new Actor(Long.parseLong(user.userId()),user.realName());}
 public boolean hasPermission(String code){return system.codes().contains(code);}
 public Context requireWorkshopContext(int expected){var current=system.workspace(expected);var user=system.user();return new Context(new Actor(Long.parseLong(user.userId()),user.realName()),Long.parseLong(current.workshopId()),current.contextVersion());}
 @Transactional public List<RoleGroup> approvalGroups(long workshopId,String query){
  jdbc.execute("SELECT pg_advisory_xact_lock(61001502)");
  var groups=jdbc.query("SELECT id,name FROM sys_role WHERE enabled AND position(? IN name)>0 ORDER BY id LIMIT 100",(rs,n)->new RoleGroup(rs.getString("id"),rs.getString("name"),new ArrayList<>()),query);
  return members(workshopId,groups);
 }
 @Transactional public List<RoleGroup> approvalGroupsByIds(long workshopId,List<Long> roleIds){
  jdbc.execute("SELECT pg_advisory_xact_lock(61001502)");
  if(roleIds.isEmpty())return List.of();
  String slots=String.join(",",java.util.Collections.nCopies(roleIds.size(),"?"));
  return members(workshopId,jdbc.query("SELECT id,name FROM sys_role WHERE enabled AND id IN ("+slots+") ORDER BY id",(rs,n)->new RoleGroup(rs.getString("id"),rs.getString("name"),new ArrayList<>()),roleIds.toArray()));
 }
 private List<RoleGroup> members(long workshopId,List<RoleGroup> groups){
  if(groups.isEmpty())return List.of();
  String slots=String.join(",",java.util.Collections.nCopies(groups.size(),"?"));
  var args=new ArrayList<Object>();args.add(workshopId);groups.forEach(g->args.add(Long.parseLong(g.id())));
  var rows=jdbc.query("""
   SELECT g.role_id,u.id,u.username,u.display_name FROM sys_user_role g JOIN sys_user u ON u.id=g.user_id
   JOIN sys_user_workshop w ON w.user_id=u.id AND w.workshop_id=?
   WHERE (u.is_administrator OR EXISTS(SELECT 1 FROM sys_user_role a JOIN sys_role r ON r.id=a.role_id AND r.enabled
     JOIN sys_role_permission p ON p.role_id=r.id WHERE a.user_id=u.id AND p.permission_code='wf:task:process'))
   """+" AND g.role_id IN ("+slots+") ORDER BY g.role_id,u.id",(rs,n)->new Object[]{rs.getString("role_id"),new UserReference(rs.getString("id"),rs.getString("username"),rs.getString("display_name"))},args.toArray());
  var index=new java.util.HashMap<String,RoleGroup>();groups.forEach(g->index.put(g.id(),g));
  for(var row:rows)index.get(row[0]).members().add((UserReference)row[1]);
  return groups.stream().map(g->new RoleGroup(g.id(),g.name(),List.copyOf(g.members()))).toList();
 }
}

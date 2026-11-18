package com.factory.mes;

import com.factory.mes.technical.application.TechnicalRecordService;
import com.factory.mes.technical.dto.TechnicalDtos;
import com.factory.mes.platform.web.BusinessException;
import com.factory.mes.technical.infrastructure.TechnicalRecordMapper;
import com.factory.mes.technical.application.TechnicalJobService;
import org.apache.ibatis.session.SqlSessionFactory;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.SpringApplication;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.beans.factory.annotation.Value;
import tools.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import static org.assertj.core.api.Assertions.*;

@Testcontainers
@org.springframework.context.annotation.Import(ApprovalFixtureConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={"debug=false","logging.level.org.springframework=INFO"})
class TechnicalIntegrationTest {
    @Container static final PostgreSQLContainer postgres=new PostgreSQLContainer("postgres:18.6");
    @Container static final GenericContainer<?> valkey=new GenericContainer<>("valkey/valkey:8.1.11").withExposedPorts(6379);
    @DynamicPropertySource static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url",postgres::getJdbcUrl);r.add("spring.datasource.username",postgres::getUsername);
        r.add("spring.datasource.password",postgres::getPassword);
        r.add("spring.data.redis.host",valkey::getHost);r.add("spring.data.redis.port",()->valkey.getMappedPort(6379));
        r.add("spring.data.redis.password",()->"");r.add("mes.technical-password",()->"technical-test-only");
    }
    @Autowired TechnicalRecordService service;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactions;
    @Autowired Flyway flyway;
    @Autowired TechnicalRecordMapper mapper;
    @Autowired SqlSessionFactory sqlSessionFactory;
    @Autowired ObjectMapper json;
    @Autowired TechnicalJobService jobs;
    @Autowired @org.springframework.beans.factory.annotation.Qualifier("physicalDataSource")
    com.zaxxer.hikari.HikariDataSource physicalDataSource;
    @Autowired io.micrometer.core.instrument.MeterRegistry metrics;
    @Value("${local.server.port}") int port;
    @Autowired com.factory.mes.system.application.SystemService system;

    private String systemLogin(String name) throws Exception {
        var response=request("POST","/api/system/auth/login",Map.of("username",name,"password","S1-01-test-only-password"),null);
        assertThat(response.statusCode()).isEqualTo(200);
        return json.readTree(response.body()).path("data").path("accessToken").asString();
    }
    private String systemAdmin() throws Exception {
        if(jdbc.queryForObject("SELECT count(*) FROM sys_user",Long.class)==0) system.initializeAdministrator("SystemAdmin","S1-01-test-only-password");
        return systemLogin("systemadmin");
    }
    private String newSystemUser(String token) throws Exception {
        String name="User"+java.util.UUID.randomUUID().toString().replace("-","");
        var response=request("POST","/api/system/users",Map.of("username",name,"displayName","模具人员","password","S1-01-test-only-password"),token);
        assertThat(response.statusCode()).isEqualTo(200);return name;
    }
    @Test void systemAccountsAreCaseInsensitiveAndSeparateFromTechnicalSessions() throws Exception {
        String admin=systemAdmin(),name=newSystemUser(admin);
        var duplicate=request("POST","/api/system/users",Map.of("username",name.toLowerCase(java.util.Locale.ROOT),"displayName","重复","password","S1-01-test-only-password"),admin);
        assertThat(duplicate.statusCode()).isEqualTo(409);
        assertThat(jdbc.queryForObject("SELECT password_hash FROM sys_user WHERE username_key=?",String.class,name.toLowerCase(java.util.Locale.ROOT)))
                .startsWith("pbkdf2-sha256$").doesNotContain("S1-01-test-only-password");
        String token=systemLogin(name.toUpperCase(java.util.Locale.ROOT));
        assertThat(request("GET","/api/system/users",null,token).statusCode()).isEqualTo(403);
        assertThat(request("GET","/api/system/workspace",null,login("validator")).statusCode()).isEqualTo(401);
        assertThat(request("GET","/api/technical/records",null,token).statusCode()).isEqualTo(401);
        assertThatThrownBy(()->system.initializeAdministrator("another","S1-01-test-only-password")).isInstanceOf(BusinessException.class);
    }
    @Test void systemLoginNeedsNoWorkshopAndSessionsRemainIndependent() throws Exception {
        String admin=systemAdmin(),name=newSystemUser(admin),token=systemLogin(name);
        var workspace=systemData(request("GET","/api/system/workspace",null,token));
        assertThat(workspace.path("username").asString()).isEqualTo(name);
        assertThat(workspace.has("workshopId")).isFalse();
        assertThat(workspace.has("contextVersion")).isFalse();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sys_user_workshop WHERE user_id=?",Long.class,workspace.path("userId").asLong())).isZero();
        String another=systemLogin(name);assertThat(another).isNotEqualTo(token);
        assertThat(request("GET","/api/system/workspace",null,another).statusCode()).isEqualTo(200);
        assertThat(request("POST","/api/system/auth/logout",null,another).statusCode()).isEqualTo(200);
        assertThat(request("GET","/api/system/workspace",null,another).statusCode()).isEqualTo(401);
        assertThat(request("GET","/api/system/workspace",null,token).statusCode()).isEqualTo(200);
    }
    @Test void removedWorkshopEndpointsCannotMutateLegacyDataAndDisappearFromContract() throws Exception {
        String admin=systemAdmin();
        long workshops=jdbc.queryForObject("SELECT count(*) FROM sys_workshop",Long.class);
        long grants=jdbc.queryForObject("SELECT count(*) FROM sys_user_workshop",Long.class);
        long contexts=jdbc.queryForObject("SELECT count(*) FROM sys_session_context",Long.class);
        for(String path:java.util.List.of("/api/system/context","/api/system/workshops"))
            assertThat(request("GET",path,null,admin).statusCode()).isEqualTo(404);
        for(String path:java.util.List.of("/api/system/context/switch","/api/system/workshops","/api/system/users/1/workshops"))
            assertThat(request("POST",path,Map.of("name","retired","workshopId","1","expectedVersion",0,"workshopIds",java.util.List.of("1")),admin).statusCode()).isEqualTo(404);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sys_workshop",Long.class)).isEqualTo(workshops);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sys_user_workshop",Long.class)).isEqualTo(grants);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sys_session_context",Long.class)).isEqualTo(contexts);
        var schema=json.readTree(request("GET","/v3/api-docs",null,null).body());
        assertThat(schema.path("paths").has("/api/system/context")).isFalse();
        assertThat(schema.path("paths").has("/api/system/context/switch")).isFalse();
        assertThat(schema.path("paths").has("/api/system/workshops")).isFalse();
        assertThat(schema.path("paths").has("/api/system/users/{id}/workshops")).isFalse();
        assertThat(schema.path("paths").toString()).doesNotContain("X-Workshop-Context-Version");
        assertThat(schema.path("components").path("schemas").path("CreateUser").path("properties").has("workshopIds")).isFalse();
        assertThat(schema.path("components").path("schemas").path("UserView").path("properties").has("workshopIds")).isFalse();
        assertThat(systemData(request("GET","/api/system/auth/codes",null,admin)).toString()).doesNotContain("sys:workshop:");
    }
    @Test void systemConcurrentAccountCreationUsesDatabaseCaseInsensitiveUniqueness() throws Exception {
        String admin=systemAdmin(),name="Race"+java.util.UUID.randomUUID().toString().replace("-","");
        var ready=new java.util.concurrent.CountDownLatch(2);
        var start=new java.util.concurrent.CountDownLatch(1);
        try(var executor=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var futures=new java.util.ArrayList<java.util.concurrent.Future<Integer>>();
            for(String variant:java.util.List.of(name.toUpperCase(java.util.Locale.ROOT),name.toLowerCase(java.util.Locale.ROOT))) {
                futures.add(executor.submit(()->{
                    ready.countDown();
                    if(!start.await(5,java.util.concurrent.TimeUnit.SECONDS))throw new IllegalStateException("fixture start timed out");
                    return request("POST","/api/system/users",Map.of("username",variant,"displayName","并发夹具","password","S1-01-test-only-password"),admin).statusCode();
                }));
            }
            assertThat(ready.await(5,java.util.concurrent.TimeUnit.SECONDS)).isTrue();start.countDown();
            assertThat(java.util.List.of(futures.get(0).get(),futures.get(1).get())).containsExactlyInAnyOrder(200,409);
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sys_user WHERE username_key=?",Long.class,name.toLowerCase(java.util.Locale.ROOT))).isEqualTo(1);
    }
    @Test void systemUserAuditFailureRollsBackCreation() throws Exception {
        String admin=systemAdmin(),name="Rollback"+java.util.UUID.randomUUID().toString().replace("-","");
        jdbc.execute("CREATE FUNCTION system_audit_failure_fixture() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.action='USER_CREATED' THEN RAISE EXCEPTION 'controlled audit failure'; END IF; RETURN NEW; END $$");
        jdbc.execute("CREATE TRIGGER system_audit_failure_fixture BEFORE INSERT ON sys_audit FOR EACH ROW EXECUTE FUNCTION system_audit_failure_fixture()");
        try {
            assertThat(request("POST","/api/system/users",Map.of("username",name,"displayName","回滚夹具","password","S1-01-test-only-password"),admin).statusCode()).isEqualTo(503);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM sys_user WHERE username=?",Long.class,name)).isZero();
        } finally {jdbc.execute("DROP TRIGGER system_audit_failure_fixture ON sys_audit");jdbc.execute("DROP FUNCTION system_audit_failure_fixture()");}
    }
    @Test void systemMigrationUpgradesV3WithoutChangingTechnicalFacts() {
        var old=Flyway.configure().dataSource(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword()).schemas("system_upgrade").target("3").load();old.migrate();
        jdbc.update("INSERT INTO system_upgrade.tech_validation_record(workshop_id,title,created_by,updated_by) VALUES (1,'preserved',1,1)");
        var current=Flyway.configure().dataSource(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword()).schemas("system_upgrade").load();
        assertThat(current.migrate().migrationsExecuted).isEqualTo(6);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM system_upgrade.tech_validation_record",Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM system_upgrade.sys_user",Long.class)).isZero();
    }

    private JdbcTemplate legacyDatabase(String schema) {
        Flyway.configure().dataSource(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword()).schemas(schema).target("7").load().migrate();
        String url=postgres.getJdbcUrl()+(postgres.getJdbcUrl().contains("?")?"&":"?")+"currentSchema="+schema;
        return new JdbcTemplate(new org.springframework.jdbc.datasource.DriverManagerDataSource(url,postgres.getUsername(),postgres.getPassword()));
    }
    private Flyway upgradeDatabase(String schema) {
        return Flyway.configure().dataSource(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword()).schemas(schema).group(true).load();
    }
    private record LegacyWorkflow(long actor,long role,long firstWorkshop,long otherWorkshop,long definition,long instance,java.util.UUID requestKey,String nodes,String snapshot) {}
    private LegacyWorkflow legacyWorkflow(JdbcTemplate legacy) {
        long actor=legacy.queryForObject("INSERT INTO sys_user(username,display_name,password_hash,is_administrator) VALUES ('LegacyAdmin','历史管理员','legacy-test-only-hash',TRUE) RETURNING id",Long.class);
        long first=legacy.queryForObject("INSERT INTO sys_workshop(name,created_by) VALUES ('旧车间甲',?) RETURNING id",Long.class,actor);
        long other=legacy.queryForObject("INSERT INTO sys_workshop(name,created_by) VALUES ('旧车间乙',?) RETURNING id",Long.class,actor);
        legacy.update("INSERT INTO sys_user_workshop(user_id,workshop_id,granted_by) VALUES (?,?,?)",actor,first,actor);
        legacy.update("INSERT INTO sys_session_context(token_hash,user_id,workshop_id,version) VALUES (?,?,?,3)","b".repeat(64),actor,first);
        long role=legacy.queryForObject("INSERT INTO sys_role(role_key,name,created_by) VALUES ('legacy-role','历史角色',?) RETURNING id",Long.class,actor);
        legacy.update("INSERT INTO sys_role_permission(role_id,permission_code) VALUES (?,'sys:workshop:create'),(?,'sys:workshop:grant'),(?,'sys:user:read')",role,role,role);
        legacy.update("INSERT INTO sys_user_role(user_id,role_id,assigned_by) VALUES (?,?,?)",actor,role,actor);
        legacy.update("INSERT INTO sys_audit(actor_id,action,subject_user_id,to_workshop_id) VALUES (?,'WORKSHOP_GRANTED',?,?)",actor,actor,first);
        String nodes=json.writeValueAsString(Map.of("schemaVersion",1,"nodes",java.util.List.of(Map.of("key","N0","name","历史审批","roleId",Long.toString(role),"mode","ANY"))));
        long definition=legacy.queryForObject("INSERT INTO sys_wf_definition(workshop_id,business_type,name,revision,enabled,nodes,created_by) VALUES (?,'LEGACY_APPROVAL','历史流程',1,TRUE,?::jsonb,?) RETURNING id",Long.class,first,nodes,actor);
        String snapshot=json.writeValueAsString(Map.of("schemaVersion",1,"definitionId",Long.toString(definition),"revision",1,"name","历史流程","nodes",java.util.List.of(Map.of("key","N0","name","历史审批","roleId",Long.toString(role),"roleName","历史角色","mode","ANY","members",java.util.List.of(Map.of("id",Long.toString(actor),"username","LegacyAdmin","name","历史管理员")),"selected",java.util.List.of(Map.of("id",Long.toString(actor),"username","LegacyAdmin","name","历史管理员"))))));
        var key=java.util.UUID.randomUUID();
        long instance=legacy.queryForObject("INSERT INTO sys_wf_instance(workshop_id,definition_id,business_type,business_id,business_version,summary,status,snapshot,applicant_id,request_key,payload_hash) VALUES (?,?,'LEGACY_APPROVAL',31,0,'历史审批单','IN_PROGRESS',?::jsonb,?,?,?) RETURNING id",Long.class,first,definition,snapshot,actor,key,"a".repeat(64));
        legacy.update("INSERT INTO sys_wf_task(instance_id,node_index,node_key,node_name,assignee_id,assignee_name,status) VALUES (?,0,'N0','历史审批',?,'历史管理员','PENDING')",instance,actor);
        String result=json.writeValueAsString(Map.of("schemaVersion",1,"result",Map.of("instanceId",Long.toString(instance),"status","IN_PROGRESS","version",0)));
        legacy.update("INSERT INTO sys_wf_record(workshop_id,instance_id,action,actor_id,actor_name,request_key,payload_hash,result_json) VALUES (?,?,'START',?,'历史管理员',?,?,?::jsonb)",first,instance,actor,key,"a".repeat(64),result);
        return new LegacyWorkflow(actor,role,first,other,definition,instance,key,nodes,snapshot);
    }
    private Map<String,String> legacyFacts(JdbcTemplate legacy) {
        var facts=new java.util.TreeMap<String,String>();
        for(String table:java.util.List.of("sys_user","sys_workshop","sys_user_workshop","sys_session_context","sys_audit","sys_wf_definition","sys_wf_instance","sys_wf_task","sys_wf_record"))
            facts.put(table,legacy.queryForObject("SELECT json_agg(row_to_json(t) ORDER BY id)::text FROM "+table+" t",String.class));
        return facts;
    }
    @Test void roleOnlyMigrationPreservesLegacyFactsAndMakesWorkflowScopeGlobal() {
        String schema="role_only_upgrade";var legacy=legacyDatabase(schema);var fixture=legacyWorkflow(legacy);var before=legacyFacts(legacy);
        var current=upgradeDatabase(schema);assertThat(current.migrate().migrationsExecuted).isEqualTo(2);
        assertThat(current.validateWithResult().validationSuccessful).isTrue();
        assertThat(legacyFacts(legacy)).isEqualTo(before);
        assertThat(legacy.queryForList("SELECT permission_code FROM sys_role_permission WHERE role_id=? ORDER BY permission_code",String.class,fixture.role())).containsExactly("sys:user:read");
        assertThat(legacy.queryForObject("SELECT count(*) FROM sys_user_role WHERE user_id=? AND role_id=?",Long.class,fixture.actor(),fixture.role())).isEqualTo(1);
        // New global workflow rows require no workshop, and old history remains immutable.
        long definition=legacy.queryForObject("INSERT INTO sys_wf_definition(business_type,name,revision,enabled,nodes,created_by) VALUES ('NEW_GLOBAL','全局流程',1,TRUE,?::jsonb,?) RETURNING id",Long.class,fixture.nodes(),fixture.actor());
        assertThat(legacy.queryForObject("SELECT workshop_id FROM sys_wf_definition WHERE id=?",Long.class,definition)).isNull();
        assertThatThrownBy(()->legacy.update("UPDATE sys_wf_record SET comment='changed' WHERE instance_id=?",fixture.instance())).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThatThrownBy(()->legacy.update("INSERT INTO sys_wf_definition(workshop_id,business_type,name,revision,enabled,nodes,created_by) VALUES (?,'LEGACY_APPROVAL','重复修订',1,FALSE,?::jsonb,?)",fixture.otherWorkshop(),fixture.nodes(),fixture.actor())).isInstanceOf(org.springframework.dao.DuplicateKeyException.class);
    }
    @Test void roleOnlyMigrationRejectsHistoricalRevisionCollisionWithoutChangingFacts() {
        String schema="role_only_revision_conflict";var legacy=legacyDatabase(schema);var fixture=legacyWorkflow(legacy);
        legacy.update("INSERT INTO sys_wf_definition(workshop_id,business_type,name,revision,enabled,nodes,created_by) VALUES (?,'LEGACY_APPROVAL','冲突旧流程',1,FALSE,?::jsonb,?)",fixture.otherWorkshop(),fixture.nodes(),fixture.actor());
        var before=legacyFacts(legacy);
        assertThatThrownBy(()->upgradeDatabase(schema).migrate()).isInstanceOf(org.flywaydb.core.api.FlywayException.class);
        assertThat(legacyFacts(legacy)).isEqualTo(before);
        assertThat(legacy.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE version='8'",Long.class)).isZero();
        assertThat(legacy.queryForList("SELECT permission_code FROM sys_role_permission WHERE role_id=? ORDER BY permission_code",String.class,fixture.role())).containsExactly("sys:user:read","sys:workshop:create","sys:workshop:grant");
    }
    @Test void roleOnlyMigrationRejectsHistoricalIdempotencyAndActiveBusinessCollisions() {
        for(String conflict:java.util.List.of("instance_key","record_key","active_business","enabled_definition")) {
            String schema="role_only_"+conflict;var legacy=legacyDatabase(schema);var fixture=legacyWorkflow(legacy);
            if(conflict.equals("enabled_definition"))legacy.update("INSERT INTO sys_wf_definition(workshop_id,business_type,name,revision,enabled,nodes,created_by) VALUES (?,'LEGACY_APPROVAL','另一启用流程',2,TRUE,?::jsonb,?)",fixture.otherWorkshop(),fixture.nodes(),fixture.actor());
            else if(conflict.equals("record_key")) {
                String result=json.writeValueAsString(Map.of("schemaVersion",1,"result",Map.of("instanceId",Long.toString(fixture.instance()),"status","IN_PROGRESS","version",0)));
                legacy.update("INSERT INTO sys_wf_record(workshop_id,instance_id,action,actor_id,actor_name,request_key,payload_hash,result_json) VALUES (?,?,'START',?,'历史管理员',?,?,?::jsonb)",fixture.otherWorkshop(),fixture.instance(),fixture.actor(),fixture.requestKey(),"a".repeat(64),result);
            } else legacy.update("INSERT INTO sys_wf_instance(workshop_id,definition_id,business_type,business_id,business_version,summary,status,snapshot,applicant_id,request_key,payload_hash) VALUES (?,?,'LEGACY_APPROVAL',?,0,'冲突旧审批',?,?::jsonb,?,?,?)",fixture.otherWorkshop(),fixture.definition(),conflict.equals("active_business")?31:32,conflict.equals("active_business")?"IN_PROGRESS":"APPROVED",fixture.snapshot(),fixture.actor(),conflict.equals("instance_key")?fixture.requestKey():java.util.UUID.randomUUID(),"a".repeat(64));
            var before=legacyFacts(legacy);
            assertThatThrownBy(()->upgradeDatabase(schema).migrate()).as(conflict).isInstanceOf(org.flywaydb.core.api.FlywayException.class);
            assertThat(legacyFacts(legacy)).as(conflict).isEqualTo(before);
            assertThat(legacy.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE version='8'",Long.class)).as(conflict).isZero();
        }
    }

    @Test void roleOnlyMigrationRejectsMixedLegacyLineagesAndRollsBackAllPendingMigrations() {
        String schema="role_only_lineage_conflict";var legacy=legacyDatabase(schema);var fixture=legacyWorkflow(legacy);
        legacy.update("INSERT INTO sys_wf_definition(workshop_id,business_type,name,revision,enabled,nodes,created_by) VALUES (?,'LEGACY_APPROVAL','另一旧流程',2,FALSE,?::jsonb,?)",fixture.otherWorkshop(),fixture.nodes(),fixture.actor());
        var before=legacyFacts(legacy);
        assertThatThrownBy(()->upgradeDatabase(schema).migrate()).isInstanceOf(org.flywaydb.core.api.FlywayException.class).hasStackTraceContaining("ambiguous legacy workflow definition lineages");
        assertThat(legacyFacts(legacy)).isEqualTo(before);
        assertThat(legacy.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE version IN ('8','9')",Long.class)).isZero();
        assertThat(legacy.queryForList("SELECT permission_code FROM sys_role_permission WHERE role_id=? ORDER BY permission_code",String.class,fixture.role())).containsExactly("sys:user:read","sys:workshop:create","sys:workshop:grant");
    }

    private tools.jackson.databind.JsonNode systemData(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(200);return json.readTree(response.body()).path("data");
    }
    private Map<String,Object> roleBody(String key,String name,int version,java.util.List<String> permissions) {
        return Map.of("roleKey",key,"name",name,"enabled",true,"expectedVersion",version,"permissions",permissions);
    }
    private String newRole(String admin,java.util.List<String> permissions) throws Exception {
        String key="r"+java.util.UUID.randomUUID().toString().replace("-","");
        return systemData(request("POST","/api/system/roles",roleBody(key,key,0,permissions),admin)).path("id").asString();
    }
    private tools.jackson.databind.JsonNode findSystemUser(String admin,String name) throws Exception {
        var page=systemData(request("GET","/api/system/users?query="+name,null,admin));
        assertThat(page.path("items").size()).isEqualTo(1);return page.path("items").get(0);
    }
    @Test void administrationRolePermissionsApplyImmediatelyWithoutWorkshopAuthorization() throws Exception {
        String admin=systemAdmin(),name=newSystemUser(admin),token=systemLogin(name);
        var user=findSystemUser(admin,name);String role=newRole(admin,java.util.List.of("sys:setting:read"));
        assertThat(request("GET","/api/system/settings",null,token).statusCode()).isEqualTo(403);
        systemData(request("POST","/api/system/users/"+user.path("id").asString()+"/roles",Map.of("roleIds",java.util.List.of(role),"expectedVersion",0),admin));
        assertThat(request("GET","/api/system/settings",null,token).statusCode()).isEqualTo(200);
        assertThat(request("POST","/api/system/settings",Map.of("settingKey","blocked","name","越权","value","x","expectedVersion",0),token).statusCode()).isEqualTo(403);
        assertThat(systemData(request("GET","/api/system/workspace",null,token)).path("username").asString()).isEqualTo(name);
        var stored=jdbc.queryForMap("SELECT role_key,name FROM sys_role WHERE id=?",Long.parseLong(role));
        var rolePage=systemData(request("GET","/api/system/roles/page?query="+stored.get("role_key")+"&pageSize=1",null,admin));
        assertThat(rolePage.path("total").asLong()).isEqualTo(1);assertThat(rolePage.path("items").size()).isEqualTo(1);
        assertThat(systemData(request("GET","/api/system/roles/page?query="+stored.get("role_key")+"&pageSize=1&page=2",null,admin)).path("items").size()).isZero();
        var disabled=new java.util.HashMap<String,Object>(roleBody((String)stored.get("role_key"),(String)stored.get("name"),0,java.util.List.of("sys:setting:read")));disabled.put("enabled",false);
        assertThat(request("PUT","/api/system/roles/"+role,disabled,admin).statusCode()).isEqualTo(409);
        systemData(request("PUT","/api/system/roles/"+role,roleBody((String)stored.get("role_key"),(String)stored.get("name"),0,java.util.List.of()),admin));
        assertThat(request("GET","/api/system/settings",null,token).statusCode()).isEqualTo(403);
        assertThat(request("DELETE","/api/system/roles/"+role+"?expectedVersion=1",null,admin).statusCode()).isEqualTo(409);
        assertThat(request("POST","/api/system/users/"+user.path("id").asString()+"/roles",Map.of("roleIds",java.util.List.of(),"expectedVersion",0),admin).statusCode()).isEqualTo(409);
    }
    @Test void rolePermissionsOnlyExposeMenusWithUsablePageContent() throws Exception {
        String admin=systemAdmin();
        for(String permission:java.util.List.of("sys:audit:read","sys:user:create","wf:task:transfer")) {
            String name=newSystemUser(admin),token=systemLogin(name),role=newRole(admin,java.util.List.of(permission));
            var user=findSystemUser(admin,name);
            systemData(request("POST","/api/system/users/"+user.path("id").asString()+"/roles",Map.of("roleIds",java.util.List.of(role),"expectedVersion",0),admin));
            var roles=systemData(request("GET","/api/system/auth/user",null,token)).path("roles").toString();
            assertThat(roles).contains("system-user").doesNotContain("system-management","workflow-user");
            assertThat(systemData(request("GET","/api/system/auth/codes",null,token)).toString()).contains(permission);
            String reader=newRole(admin,java.util.List.of("sys:setting:read","wf:definition:read"));
            systemData(request("POST","/api/system/users/"+user.path("id").asString()+"/roles",Map.of("roleIds",java.util.List.of(role,reader),"expectedVersion",1),admin));
            assertThat(systemData(request("GET","/api/system/auth/user",null,token)).path("roles").toString()).contains("system-management","workflow-user");
        }
    }
    @Test void administrationRejectsReservedKeysUnknownPermissionsAndSelfEscalation() throws Exception {
        String admin=systemAdmin();
        assertThat(request("POST","/api/system/roles",roleBody("system-admin","占用",0,java.util.List.of()),admin).statusCode()).isEqualTo(400);
        assertThat(request("POST","/api/system/roles",roleBody("unknown","未实现权限",0,java.util.List.of("inv:post:anything")),admin).statusCode()).isEqualTo(400);
        String removable=newRole(admin,java.util.List.of());
        assertThat(request("DELETE","/api/system/roles/"+removable,null,admin).statusCode()).isEqualTo(400);
        assertThat(request("DELETE","/api/system/roles/"+removable+"?expectedVersion=0",null,admin).statusCode()).isEqualTo(200);
        String name=newSystemUser(admin),token=systemLogin(name),role=newRole(admin,java.util.List.of("sys:role:create","sys:role:update","sys:user:role"));var user=findSystemUser(admin,name);
        systemData(request("POST","/api/system/users/"+user.path("id").asString()+"/roles",Map.of("roleIds",java.util.List.of(role),"expectedVersion",0),admin));
        assertThat(request("POST","/api/system/roles",roleBody("overreach","越权角色",0,java.util.List.of("sys:setting:update")),token).statusCode()).isEqualTo(403);
        assertThat(request("POST","/api/system/users/"+user.path("id").asString()+"/roles",Map.of("roleIds",java.util.List.of(),"expectedVersion",1),token).statusCode()).isEqualTo(403);
    }
    @Test void administrationDepartmentTreeProtectsDescendantsReferencesAndDoesNotGrantPermissions() throws Exception {
        String admin=systemAdmin(),name="部门"+java.util.UUID.randomUUID();
        String root=systemData(request("POST","/api/system/departments",Map.of("name",name,"sortOrder",0,"expectedVersion",0),admin)).path("id").asString();
        String child=systemData(request("POST","/api/system/departments",Map.of("name","下级","parentId",root,"sortOrder",1,"expectedVersion",0),admin)).path("id").asString();
        assertThat(request("PUT","/api/system/departments/"+root,Map.of("name",name,"parentId",child,"sortOrder",0,"expectedVersion",0),admin).statusCode()).isEqualTo(409);
        assertThat(request("POST","/api/system/departments",Map.of("name","下级","parentId",root,"sortOrder",0,"expectedVersion",0),admin).statusCode()).isEqualTo(409);
        assertThat(request("DELETE","/api/system/departments/"+root+"?expectedVersion=0",null,admin).statusCode()).isEqualTo(409);
        String username=newSystemUser(admin);var user=findSystemUser(admin,username);
        systemData(request("POST","/api/system/users/"+user.path("id").asString()+"/department",Map.of("departmentId",child,"expectedVersion",0),admin));
        assertThat(request("DELETE","/api/system/departments/"+child+"?expectedVersion=0",null,admin).statusCode()).isEqualTo(409);
        assertThat(findSystemUser(admin,username).path("departmentId").asString()).isEqualTo(child);
        var clear=new java.util.HashMap<String,Object>();clear.put("departmentId",null);clear.put("expectedVersion",1);
        systemData(request("POST","/api/system/users/"+user.path("id").asString()+"/department",clear,admin));
        assertThat(request("DELETE","/api/system/departments/"+child+"?expectedVersion=0",null,admin).statusCode()).isEqualTo(200);
        assertThat(request("GET","/api/system/settings",null,systemLogin(username)).statusCode()).isEqualTo(403);
    }
    @Test void administrationSettingsUniqueBuiltInProtectedAndAppearanceActuallyChanges() throws Exception {
        String admin=systemAdmin();String before=systemData(request("GET","/api/system/appearance",null,admin)).path("name").asString();
        long id=jdbc.queryForObject("SELECT id FROM sys_setting WHERE setting_key='app.name'",Long.class);
        int version=jdbc.queryForObject("SELECT version FROM sys_setting WHERE id=?",Integer.class,id);
        var settingPage=systemData(request("GET","/api/system/settings/page?query=app.name&pageSize=1",null,admin));
        assertThat(settingPage.path("total").asLong()).isEqualTo(1);assertThat(settingPage.path("items").size()).isEqualTo(1);
        String custom=systemData(request("POST","/api/system/settings",Map.of("settingKey","test."+java.util.UUID.randomUUID(),"name","测试参数","value","plain","expectedVersion",0),admin)).path("id").asString();
        assertThat(request("DELETE","/api/system/settings/"+custom+"?expectedVersion=0",null,admin).statusCode()).isEqualTo(200);
        systemData(request("PUT","/api/system/settings/"+id,Map.of("settingKey","app.name","name","系统名称","value","机加参数验收","expectedVersion",version),admin));
        assertThat(systemData(request("GET","/api/system/appearance",null,admin)).path("name").asString()).isEqualTo("机加参数验收");
        assertThat(request("DELETE","/api/system/settings/"+id+"?expectedVersion="+(version+1),null,admin).statusCode()).isEqualTo(409);
        assertThat(request("PUT","/api/system/settings/"+id,Map.of("settingKey","app.name","name","系统名称","value",before,"expectedVersion",version),admin).statusCode()).isEqualTo(409);
        assertThat(request("POST","/api/system/settings",Map.of("settingKey","app.name","name","重复","value","x","expectedVersion",0),admin).statusCode()).isEqualTo(409);
        systemData(request("PUT","/api/system/settings/"+id,Map.of("settingKey","app.name","name","系统名称","value",before,"expectedVersion",version+1),admin));
    }
    @Test void administrationConcurrentDepartmentMovesCannotCreateCycle() throws Exception {
        String admin=systemAdmin();
        String one=systemData(request("POST","/api/system/departments",Map.of("name","a"+java.util.UUID.randomUUID(),"sortOrder",0,"expectedVersion",0),admin)).path("id").asString();
        String two=systemData(request("POST","/api/system/departments",Map.of("name","b"+java.util.UUID.randomUUID(),"sortOrder",0,"expectedVersion",0),admin)).path("id").asString();
        try(var executor=java.util.concurrent.Executors.newFixedThreadPool(2)){
            var a=executor.submit(()->request("PUT","/api/system/departments/"+one,Map.of("name","A","parentId",two,"sortOrder",0,"expectedVersion",0),admin).statusCode());
            var b=executor.submit(()->request("PUT","/api/system/departments/"+two,Map.of("name","B","parentId",one,"sortOrder",0,"expectedVersion",0),admin).statusCode());
            assertThat(java.util.List.of(a.get(),b.get())).containsExactlyInAnyOrder(200,409);
        }
    }
    @Test void administrationAuditFailureRollsBackPermissionReplacement() throws Exception {
        String admin=systemAdmin(),role=newRole(admin,java.util.List.of("sys:setting:read"));
        var previous=jdbc.queryForMap("SELECT role_key,name FROM sys_role WHERE id=?",Long.parseLong(role));
        jdbc.execute("CREATE FUNCTION admin_audit_failure() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.action='ROLE_UPDATED' THEN RAISE EXCEPTION 'controlled admin audit failure'; END IF; RETURN NEW; END $$");
        jdbc.execute("CREATE TRIGGER admin_audit_failure BEFORE INSERT ON sys_audit FOR EACH ROW EXECUTE FUNCTION admin_audit_failure()");
        try{
            assertThat(request("PUT","/api/system/roles/"+role,roleBody((String)previous.get("role_key"),(String)previous.get("name"),0,java.util.List.of()),admin).statusCode()).isEqualTo(503);
            assertThat(jdbc.queryForObject("SELECT version FROM sys_role WHERE id=?",Integer.class,Long.parseLong(role))).isZero();
            assertThat(jdbc.queryForList("SELECT permission_code FROM sys_role_permission WHERE role_id=?",String.class,Long.parseLong(role))).containsExactly("sys:setting:read");
        }finally{jdbc.execute("DROP TRIGGER admin_audit_failure ON sys_audit");jdbc.execute("DROP FUNCTION admin_audit_failure()");}
    }

    @Autowired ApprovalFixtureConfiguration.FixtureCallback workflowCallback;
    private record WorkflowCase(String admin,String a,String b,String c,String aId,String bId,String cId,String group,String definition) {}
    private HttpResponse<String> wfRequest(String method,String path,Object body,String token) throws Exception {
        return request(method,path,body,token);
    }
    private Object wfDefinition(String role,String mode,int version,int nodes) {
        var list=new java.util.ArrayList<Map<String,Object>>();for(int i=0;i<nodes;i++)list.add(Map.of("key","N"+i,"name","审核"+i,"roleId",role,"mode",mode));
        return Map.of("businessType","TEST_APPROVAL","name","审批测试","enabled",true,"nodes",list,"expectedVersion",version);
    }
    private WorkflowCase wfCase(String mode,int nodes) throws Exception {
        String admin=systemAdmin();
        var codes=java.util.List.of("wf:instance:read","wf:instance:start","wf:task:process","wf:task:transfer");
        String group=newRole(admin,codes),base=newRole(admin,codes);var tokens=new java.util.ArrayList<String>();var ids=new java.util.ArrayList<String>();
        for(int i=0;i<3;i++){
            String name=newSystemUser(admin);var user=findSystemUser(admin,name);String id=user.path("id").asString();ids.add(id);
            systemData(request("POST","/api/system/users/"+id+"/roles",Map.of("roleIds",java.util.List.of(group,base),"expectedVersion",0),admin));
            tokens.add(systemLogin(name));
        }
        var previous=jdbc.queryForList("SELECT id,version FROM sys_wf_definition WHERE business_type='TEST_APPROVAL' ORDER BY revision DESC LIMIT 1");
        String def;
        if(previous.isEmpty())def=systemData(wfRequest("POST","/api/workflow/definitions",wfDefinition(group,mode,0,nodes),admin)).path("id").asString();
        else {var row=previous.get(0);def=systemData(wfRequest("PUT","/api/workflow/definitions/"+row.get("id"),wfDefinition(group,mode,((Number)row.get("version")).intValue(),nodes),admin)).path("id").asString();}
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sys_user_workshop WHERE user_id IN (?,?,?)",Long.class,Long.parseLong(ids.get(0)),Long.parseLong(ids.get(1)),Long.parseLong(ids.get(2)))).isZero();
        return new WorkflowCase(admin,tokens.get(0),tokens.get(1),tokens.get(2),ids.get(0),ids.get(1),ids.get(2),group,def);
    }
    private Map<String,Object> wfStartBody(WorkflowCase c,int nodes,java.util.List<String> selected) {
        long business=jdbc.queryForObject("INSERT INTO wf_business_test_fixture DEFAULT VALUES RETURNING id",Long.class);
        var chosen=new java.util.TreeMap<String,Object>();for(int i=0;i<nodes;i++)chosen.put("N"+i,selected);
        return new java.util.HashMap<>(Map.of("definitionId",Long.parseLong(c.definition()),"businessId",business,"businessVersion",0,"summary","真实PG审批夹具","selectedByNode",chosen,"requestKey",java.util.UUID.randomUUID().toString()));
    }
    private String wfStart(WorkflowCase c,Map<String,Object> body) throws Exception {return systemData(wfRequest("POST","/api/workflow/test/start",body,c.a())).path("id").asString();}
    private tools.jackson.databind.JsonNode wfDetail(WorkflowCase c,String instance) throws Exception {return systemData(wfRequest("GET","/api/workflow/instances/"+instance,null,c.a()));}
    private String wfTask(WorkflowCase c,String instance,String assignee,String state) throws Exception {
        for(var t:wfDetail(c,instance).path("tasks"))if(t.path("assigneeId").asString().equals(assignee) && t.path("status").asString().equals(state))return t.path("id").asString();
        throw new AssertionError("Expected assigned task missing");
    }
    private Map<String,Object> wfAction(String action,int version,String comment){return new java.util.HashMap<>(Map.of("action",action,"expectedVersion",version,"comment",comment,"requestKey",java.util.UUID.randomUUID().toString()));}
    @Test void workflowSelfApprovalAnySkipsOtherSeatsAndKeepsDefinitionSnapshot() throws Exception {
        var c=wfCase("ANY",1);var body=wfStartBody(c,1,java.util.List.of(c.aId(),c.bId()));String instance=wfStart(c,body),task=wfTask(c,instance,c.aId(),"PENDING");
        int revision=jdbc.queryForObject("SELECT revision FROM sys_wf_definition WHERE id=?",Integer.class,Long.parseLong(c.definition()));
        systemData(wfRequest("PUT","/api/workflow/definitions/"+c.definition(),wfDefinition(c.group(),"ALL",0,1),c.admin()));
        var options=systemData(wfRequest("GET","/api/workflow/submission-options?businessType=TEST_APPROVAL",null,c.a()));
        assertThat(options.path("definition").path("revision").asInt()).isEqualTo(revision+1);
        var action=wfAction("APPROVE",0,"允许自审");var result=wfRequest("POST","/api/workflow/tasks/"+task+"/actions",action,c.a());systemData(result);
        assertThat(wfDetail(c,instance).path("snapshot").path("nodes").get(0).path("mode").asString()).isEqualTo("ANY");
        assertThat(wfTask(c,instance,c.bId(),"SKIPPED")).isNotEmpty();
        assertThat(jdbc.queryForObject("SELECT publications FROM wf_business_test_fixture WHERE id=?",Integer.class,body.get("businessId"))).isEqualTo(1);
        var repeated=wfRequest("POST","/api/workflow/tasks/"+task+"/actions",action,c.a());assertThat(json.readTree(repeated.body()).path("data")).isEqualTo(json.readTree(result.body()).path("data"));
        assertThat(wfStart(c,body)).isEqualTo(instance);
        assertThat(jdbc.queryForObject("SELECT workshop_id FROM sys_wf_instance WHERE id=?",Long.class,Long.parseLong(instance))).isNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sys_wf_record WHERE instance_id=? AND workshop_id IS NOT NULL",Long.class,Long.parseLong(instance))).isZero();
        action.put("comment","同键不同内容");assertThat(wfRequest("POST","/api/workflow/tasks/"+task+"/actions",action,c.a()).statusCode()).isEqualTo(409);
        assertThat(request("GET","/api/workflow/instances/"+instance,null,login("validator")).statusCode()).isEqualTo(401);
    }
    @Test void workflowLegacyStartKeyRetriesAndPendingTaskCompletesWithoutWorkshopAuthorization() throws Exception {
        var c=wfCase("ANY",1);var body=wfStartBody(c,1,java.util.List.of(c.aId()));long actor=Long.parseLong(c.aId());
        long shop=jdbc.queryForObject("INSERT INTO sys_workshop(name,created_by) VALUES ('历史范围-兼容性夹具',?) RETURNING id",Long.class,actor);
        int revision=jdbc.queryForObject("SELECT revision FROM sys_wf_definition WHERE id=?",Integer.class,Long.parseLong(c.definition()));
        String roleName=jdbc.queryForObject("SELECT name FROM sys_role WHERE id=?",String.class,Long.parseLong(c.group()));
        var member=new com.factory.mes.workflow.dto.WorkflowDtos.Member(c.aId(),jdbc.queryForObject("SELECT username FROM sys_user WHERE id=?",String.class,actor),"模具人员");
        var node=new com.factory.mes.workflow.dto.WorkflowDtos.NodeSnapshot("N0","审核0",c.group(),roleName,com.factory.mes.workflow.dto.WorkflowDtos.Mode.ANY,java.util.List.of(member),java.util.List.of(member));
        var snapshot=new com.factory.mes.workflow.dto.WorkflowDtos.Snapshot(1,c.definition(),revision,"审批测试",java.util.List.of(node));
        String payload=json.writeValueAsString(java.util.List.of("START",actor,shop,body.get("definitionId"),body.get("businessId"),body.get("businessVersion"),body.get("summary"),body.get("selectedByNode")));
        String hash=java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(payload.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        var key=java.util.UUID.fromString((String)body.get("requestKey"));
        long instance=jdbc.queryForObject("INSERT INTO sys_wf_instance(workshop_id,definition_id,business_type,business_id,business_version,summary,status,snapshot,applicant_id,request_key,payload_hash) VALUES (?,?,'TEST_APPROVAL',?,0,?,'IN_PROGRESS',?::jsonb,?,?,?) RETURNING id",Long.class,shop,Long.parseLong(c.definition()),body.get("businessId"),body.get("summary"),json.writeValueAsString(snapshot),actor,key,hash);
        long task=jdbc.queryForObject("INSERT INTO sys_wf_task(instance_id,node_index,node_key,node_name,assignee_id,assignee_name,status) VALUES (?,0,'N0','审核0',?,'模具人员','PENDING') RETURNING id",Long.class,instance,actor);
        String result=json.writeValueAsString(new com.factory.mes.workflow.dto.WorkflowDtos.StoredResult(1,new com.factory.mes.workflow.dto.WorkflowDtos.ActionResult(Long.toString(instance),null,"IN_PROGRESS",0)));
        jdbc.update("INSERT INTO sys_wf_record(workshop_id,instance_id,action,actor_id,actor_name,request_key,payload_hash,result_json) VALUES (?,?,'START',?,'模具人员',?,?,?::jsonb)",shop,instance,actor,key,hash,result);
        assertThat(wfStart(c,body)).isEqualTo(Long.toString(instance));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sys_wf_record WHERE instance_id=?",Long.class,instance)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sys_user_workshop WHERE user_id=?",Long.class,actor)).isZero();
        systemData(wfRequest("POST","/api/workflow/tasks/"+task+"/actions",wfAction("APPROVE",0,"迁移后继续办理"),c.a()));
        assertThat(jdbc.queryForObject("SELECT publications FROM wf_business_test_fixture WHERE id=?",Integer.class,body.get("businessId"))).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sys_wf_record WHERE instance_id=? AND workshop_id IS NOT NULL",Long.class,instance)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT payload_hash FROM sys_wf_record WHERE instance_id=? AND action='START'",String.class,instance)).isEqualTo(hash);
        body.put("summary","同键异负载");assertThat(wfRequest("POST","/api/workflow/test/start",body,c.a()).statusCode()).isEqualTo(409);
    }
    @Test void workflowAllTransferUsesFrozenGroupWithoutMergingSeats() throws Exception {
        var c=wfCase("ALL",1);var body=wfStartBody(c,1,java.util.List.of(c.aId(),c.bId()));String instance=wfStart(c,body),taskA=wfTask(c,instance,c.aId(),"PENDING");
        assertThat(wfRequest("GET","/api/workflow/instances/"+instance,null,c.c()).statusCode()).isEqualTo(404);
        var transfer=wfAction("TRANSFER",0,"转给同组人员");transfer.put("transferToUserId","999999999");assertThat(wfRequest("POST","/api/workflow/tasks/"+taskA+"/actions",transfer,c.a()).statusCode()).isEqualTo(403);
        transfer.put("transferToUserId",c.bId());assertThat(wfRequest("POST","/api/workflow/tasks/"+taskA+"/actions",transfer,c.a()).statusCode()).isEqualTo(409);
        // Removing group membership after start must not rewrite its frozen candidate universe.
        jdbc.update("DELETE FROM sys_user_role WHERE user_id=? AND role_id=?",Long.parseLong(c.cId()),Long.parseLong(c.group()));
        transfer.put("transferToUserId",c.cId());systemData(wfRequest("POST","/api/workflow/tasks/"+taskA+"/actions",transfer,c.a()));
        assertThat(wfTask(c,instance,c.aId(),"TRANSFERRED")).isEqualTo(taskA);
        String taskB=wfTask(c,instance,c.bId(),"PENDING");systemData(wfRequest("POST","/api/workflow/tasks/"+taskB+"/actions",wfAction("APPROVE",0,""),c.b()));
        assertThat(wfDetail(c,instance).path("instance").path("status").asString()).isEqualTo("IN_PROGRESS");
        String taskC=wfTask(c,instance,c.cId(),"PENDING");systemData(wfRequest("POST","/api/workflow/tasks/"+taskC+"/actions",wfAction("APPROVE",0,""),c.c()));
        assertThat(jdbc.queryForObject("SELECT publications FROM wf_business_test_fixture WHERE id=?",Integer.class,body.get("businessId"))).isEqualTo(1);
        assertThat(wfRequest("POST","/api/workflow/tasks/"+taskA+"/actions",wfAction("APPROVE",0,""),c.a()).statusCode()).isEqualTo(409);
    }
    @Test void workflowCallbackFailureRollsBackBusinessTasksAndHistoryThenSameKeyRetries() throws Exception {
        var c=wfCase("ANY",1);var body=wfStartBody(c,1,java.util.List.of(c.aId()));String instance=wfStart(c,body),task=wfTask(c,instance,c.aId(),"PENDING");var action=wfAction("APPROVE",0,"");
        workflowCallback.fail.set(true);
        try{assertThat(wfRequest("POST","/api/workflow/tasks/"+task+"/actions",action,c.a()).statusCode()).isEqualTo(500);}finally{workflowCallback.fail.set(false);}
        assertThat(wfTask(c,instance,c.aId(),"PENDING")).isEqualTo(task);assertThat(wfDetail(c,instance).path("records").size()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT publications FROM wf_business_test_fixture WHERE id=?",Integer.class,body.get("businessId"))).isZero();
        systemData(wfRequest("POST","/api/workflow/tasks/"+task+"/actions",action,c.a()));assertThat(wfDetail(c,instance).path("records").size()).isEqualTo(2);
    }
    @Test void workflowConcurrentAnyDecisionsOnlyPublishOnce() throws Exception {
        var c=wfCase("ANY",1);var body=wfStartBody(c,1,java.util.List.of(c.aId(),c.bId()));String instance=wfStart(c,body),a=wfTask(c,instance,c.aId(),"PENDING"),b=wfTask(c,instance,c.bId(),"PENDING");
        try(var executor=java.util.concurrent.Executors.newFixedThreadPool(2)){
            var first=executor.submit(()->wfRequest("POST","/api/workflow/tasks/"+a+"/actions",wfAction("APPROVE",0,""),c.a()).statusCode());
            var second=executor.submit(()->wfRequest("POST","/api/workflow/tasks/"+b+"/actions",wfAction("APPROVE",0,""),c.b()).statusCode());
            assertThat(java.util.List.of(first.get(),second.get())).containsExactlyInAnyOrder(200,409);
        }
        assertThat(jdbc.queryForObject("SELECT publications FROM wf_business_test_fixture WHERE id=?",Integer.class,body.get("businessId"))).isEqualTo(1);
    }
    @Test void workflowDuplicateConcurrentActionAndStartAreDatabaseIdempotent() throws Exception {
        var c=wfCase("ANY",1);var body=wfStartBody(c,1,java.util.List.of(c.aId()));String instance;
        try(var executor=java.util.concurrent.Executors.newFixedThreadPool(2)){
            var first=executor.submit(()->wfStart(c,body));var second=executor.submit(()->wfStart(c,body));instance=first.get();assertThat(second.get()).isEqualTo(instance);
            String task=wfTask(c,instance,c.aId(),"PENDING");var action=wfAction("APPROVE",0,"");
            var a=executor.submit(()->wfRequest("POST","/api/workflow/tasks/"+task+"/actions",action,c.a()));var b=executor.submit(()->wfRequest("POST","/api/workflow/tasks/"+task+"/actions",action,c.a()));
            assertThat(a.get().statusCode()).isEqualTo(200);assertThat(b.get().statusCode()).isEqualTo(200);
        }
        assertThat(wfDetail(c,instance).path("records").size()).isEqualTo(2);
    }
    @Test void workflowRejectEndsFlowAndHistoryCannotBeRewrittenOrWithdrawn() throws Exception {
        var c=wfCase("ALL",2);var body=wfStartBody(c,2,java.util.List.of(c.aId(),c.bId()));String instance=wfStart(c,body),task=wfTask(c,instance,c.aId(),"PENDING");
        assertThat(wfRequest("POST","/api/workflow/tasks/"+task+"/actions",wfAction("REJECT",0,""),c.a()).statusCode()).isEqualTo(400);
        systemData(wfRequest("POST","/api/workflow/tasks/"+task+"/actions",wfAction("REJECT",0,"需要修订"),c.a()));
        assertThat(wfDetail(c,instance).path("instance").path("status").asString()).isEqualTo("REJECTED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sys_wf_task WHERE instance_id=? AND status IN ('PENDING','WAITING')",Long.class,Long.parseLong(instance))).isZero();
        assertThatThrownBy(()->jdbc.update("DELETE FROM sys_wf_record WHERE instance_id=?",Long.parseLong(instance))).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThat(wfRequest("POST","/api/workflow/instances/"+instance+"/cancel",Map.of(),c.a()).statusCode()).isEqualTo(404);
    }
    @Test void workflowSequentialNodesEnforceAssigneePermissionsAndCallbackReadiness() throws Exception {
        var c=wfCase("ALL",2);var body=wfStartBody(c,2,java.util.List.of(c.aId()));String instance=wfStart(c,body),first=wfTask(c,instance,c.aId(),"PENDING");
        assertThat(wfRequest("POST","/api/workflow/tasks/"+first+"/actions",wfAction("APPROVE",0,""),c.admin()).statusCode()).isEqualTo(403);
        systemData(wfRequest("POST","/api/workflow/tasks/"+first+"/actions",wfAction("APPROVE",0,""),c.a()));String next=wfTask(c,instance,c.aId(),"PENDING");
        jdbc.update("UPDATE wf_business_test_fixture SET version=version+1 WHERE id=?",body.get("businessId"));
        assertThat(wfRequest("POST","/api/workflow/tasks/"+next+"/actions",wfAction("APPROVE",1,""),c.a()).statusCode()).isEqualTo(409);
        assertThat(wfTask(c,instance,c.aId(),"PENDING")).isEqualTo(next);
        assertThat(wfRequest("GET","/api/workflow/instances/"+instance,null,c.admin()).statusCode()).isEqualTo(404);
        jdbc.update("DELETE FROM sys_user_role WHERE user_id=?",Long.parseLong(c.aId()));
        assertThat(wfRequest("GET","/api/workflow/instances/"+instance,null,c.a()).statusCode()).isEqualTo(403);
        assertThat(wfRequest("POST","/api/workflow/tasks/"+next+"/actions",wfAction("APPROVE",1,""),c.a()).statusCode()).isEqualTo(403);
    }
    @Test void workflowSelectionAndReferencedGroupsAreProtected() throws Exception {
        var c=wfCase("ANY",1);var bad=wfStartBody(c,1,java.util.List.of("999999999"));assertThat(wfRequest("POST","/api/workflow/test/start",bad,c.a()).statusCode()).isEqualTo(400);
        assertThat(jdbc.queryForObject("SELECT status FROM wf_business_test_fixture WHERE id=?",String.class,bad.get("businessId"))).isEqualTo("DRAFT");
        jdbc.update("DELETE FROM sys_user_role WHERE role_id=?",Long.parseLong(c.group()));
        assertThat(request("DELETE","/api/system/roles/"+c.group()+"?expectedVersion=0",null,c.admin()).statusCode()).isEqualTo(409);
        assertThat(wfRequest("PUT","/api/workflow/definitions/"+c.definition(),wfDefinition(c.group(),"ALL",1,1),c.admin()).statusCode()).isEqualTo(409);
    }

    @Test void workflowOperationAuditFailureAlsoRollsBackPublication() throws Exception {
        var c=wfCase("ANY",1);var body=wfStartBody(c,1,java.util.List.of(c.aId()));String instance=wfStart(c,body),task=wfTask(c,instance,c.aId(),"PENDING");var action=wfAction("APPROVE",0,"");
        jdbc.execute("CREATE FUNCTION wf_operation_audit_failure() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.action='WORKFLOW_APPROVED' THEN RAISE EXCEPTION 'controlled operation audit failure'; END IF; RETURN NEW; END $$");
        jdbc.execute("CREATE TRIGGER wf_operation_audit_failure BEFORE INSERT ON sys_audit FOR EACH ROW EXECUTE FUNCTION wf_operation_audit_failure()");
        try{
            assertThat(wfRequest("POST","/api/workflow/tasks/"+task+"/actions",action,c.a()).statusCode()).isEqualTo(503);
            assertThat(wfTask(c,instance,c.aId(),"PENDING")).isEqualTo(task);
            assertThat(wfDetail(c,instance).path("records").size()).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT publications FROM wf_business_test_fixture WHERE id=?",Integer.class,body.get("businessId"))).isZero();
        }finally{jdbc.execute("DROP TRIGGER wf_operation_audit_failure ON sys_audit");jdbc.execute("DROP FUNCTION wf_operation_audit_failure()");}
        systemData(wfRequest("POST","/api/workflow/tasks/"+task+"/actions",action,c.a()));
    }
    @Test void workflowAndTechnicalDetailsHaveDistinctOpenApiShapes() throws Exception {
        var schema=json.readTree(request("GET","/v3/api-docs",null,null).body());
        assertThat(schema.path("components").path("schemas").path("WorkflowDetail").path("properties").has("instance")).isTrue();
        assertThat(schema.path("components").path("schemas").path("Detail").path("properties").has("title")).isTrue();
    }

    @Test void workflowTransferRacingOriginalApprovalKeepsOneDecisionAndOnePublication() throws Exception {
        var c=wfCase("ANY",1);var body=wfStartBody(c,1,java.util.List.of(c.aId()));String instance=wfStart(c,body),task=wfTask(c,instance,c.aId(),"PENDING");
        var transfer=wfAction("TRANSFER",0,"转办竞争");transfer.put("transferToUserId",c.cId());
        try(var executor=java.util.concurrent.Executors.newFixedThreadPool(2)){
            var first=executor.submit(()->wfRequest("POST","/api/workflow/tasks/"+task+"/actions",transfer,c.a()).statusCode());
            var second=executor.submit(()->wfRequest("POST","/api/workflow/tasks/"+task+"/actions",wfAction("APPROVE",0,""),c.a()).statusCode());
            assertThat(java.util.List.of(first.get(),second.get())).containsExactlyInAnyOrder(200,409);
        }
        if(wfDetail(c,instance).path("instance").path("status").asString().equals("IN_PROGRESS")) {
            String target=wfTask(c,instance,c.cId(),"PENDING");
            systemData(wfRequest("POST","/api/workflow/tasks/"+target+"/actions",wfAction("APPROVE",0,""),c.c()));
        }
        assertThat(jdbc.queryForObject("SELECT publications FROM wf_business_test_fixture WHERE id=?",Integer.class,body.get("businessId"))).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sys_wf_record WHERE task_id=?",Long.class,Long.parseLong(task))).isEqualTo(1);
    }

    private double poolGauge(String suffix) {
        return metrics.get("hikaricp.connections."+suffix).tag("pool",physicalDataSource.getPoolName()).gauge().value();
    }

    @Test void poolMetricsFollowBorrowReturnAndRollback() throws Exception {
        org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(3)).untilAsserted(()->assertThat(poolGauge("active")).isZero());
        for(String suffix:java.util.List.of("active","idle","pending","max","min")) {
            var response=request("GET","/actuator/metrics/hikaricp.connections."+suffix,null,null);
            assertThat(response.statusCode()).as(suffix).isEqualTo(200);
            assertThat(json.readTree(response.body()).path("measurements").get(0).path("value").asDouble()).isGreaterThanOrEqualTo(0);
        }
        assertThat(poolGauge("max")).isEqualTo(physicalDataSource.getMaximumPoolSize());
        try(var connection=physicalDataSource.getConnection()) {
            assertThat(connection.isValid(2)).isTrue();
            org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(3)).untilAsserted(()->assertThat(poolGauge("active")).isEqualTo(1));
        }
        org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(3)).untilAsserted(()->assertThat(poolGauge("active")).isZero());
        assertThatThrownBy(()->new TransactionTemplate(transactions).execute(status->{
            assertThat(jdbc.queryForObject("SELECT 1",Integer.class)).isEqualTo(1);
            org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(3)).untilAsserted(()->assertThat(poolGauge("active")).isEqualTo(1));
            throw new IllegalStateException("pool-release-rollback-fixture");
        })).isInstanceOf(IllegalStateException.class);
        org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(3)).untilAsserted(()->assertThat(poolGauge("active")).isZero());
        assertThat(metrics.get("hikaricp.connections.usage").tag("pool",physicalDataSource.getPoolName()).timer().count()).isPositive();
    }

    @Test void saturatedPoolReportsPendingAndRecoversAfterReturn() throws Exception {
        var held=new java.util.ArrayList<java.sql.Connection>();
        var executor=java.util.concurrent.Executors.newSingleThreadExecutor();
        try {
            for(int i=0;i<physicalDataSource.getMaximumPoolSize();i++) held.add(physicalDataSource.getConnection());
            org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(3)).untilAsserted(()->{
                assertThat(poolGauge("active")).isEqualTo(physicalDataSource.getMaximumPoolSize());
                assertThat(poolGauge("idle")).isZero();
            });
            var waiting=executor.submit(()->{
                try(var connection=physicalDataSource.getConnection()) { return connection.isValid(2); }
            });
            org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(3)).untilAsserted(()->assertThat(poolGauge("pending")).isEqualTo(1));
            held.removeLast().close();
            assertThat(waiting.get(3,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        } finally {
            for(var connection:held) connection.close();
            executor.shutdownNow();
        }
        org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(3)).untilAsserted(()->{
            assertThat(poolGauge("pending")).isZero();assertThat(poolGauge("active")).isZero();
        });
    }

    private HttpResponse<String> request(String method,String path,Object body,String token) throws Exception {
        var builder=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+path)).timeout(Duration.ofSeconds(8))
                .header("Content-Type","application/json");
        if(token!=null) builder.header("Authorization","Bearer "+token);
        builder.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        return HttpClient.newHttpClient().send(builder.build(),HttpResponse.BodyHandlers.ofString());
    }
    private String login(String user) throws Exception {
        var response=request("POST","/api/auth/login",Map.of("username",user,"password","technical-test-only"),null);
        assertThat(response.statusCode()).isEqualTo(200);
        return json.readTree(response.body()).path("data").path("accessToken").asString();
    }

    @Test void authenticationPermissionScopeAndLogoutAreEnforced() throws Exception {
        assertThat(request("GET","/api/technical/records",null,null).statusCode()).isEqualTo(401);
        assertThat(request("POST","/api/auth/login",Map.of("username","validator","password","wrong"),null).statusCode()).isEqualTo(401);
        var reader=login("reader");
        assertThat(request("GET","/api/technical/records",null,reader).statusCode()).isEqualTo(200);
        assertThat(request("POST","/api/technical/records",Map.of("title","forbidden"),reader).statusCode()).isEqualTo(403);
        var writer=login("validator");
        var created=request("POST","/api/technical/records",Map.of("title","http-scope","workshopId",2),writer);
        assertThat(created.statusCode()).isEqualTo(200);
        String id=json.readTree(created.body()).path("data").path("id").asString();
        assertThat(request("GET","/api/technical/records/"+id,null,login("other-workshop")).statusCode()).isEqualTo(404);
        var invalid=request("GET","/api/technical/records?pageSize=1000",null,writer);
        assertThat(invalid.statusCode()).isEqualTo(400);
        assertThat(invalid.body()).doesNotContain("SQLException","stackTrace");
        assertThat(request("POST","/api/auth/logout",null,writer).statusCode()).isEqualTo(200);
        assertThat(request("GET","/api/technical/records",null,writer).statusCode()).isEqualTo(401);
    }

    @Test void unmappedResourcesReturn404WithoutInternalDetails() throws Exception {
        var response=request("GET","/api/technical/missing-resource-fixture",null,login("reader"));
        assertThat(response.statusCode()).isEqualTo(404);
        var body=json.readTree(response.body());
        assertThat(body.path("code").asInt()).isEqualTo(404);
        assertThat(body.path("requestId").asString()).isEqualTo(response.headers().firstValue("X-Request-Id").orElseThrow());
        assertThat(response.body()).doesNotContain("NoResourceFoundException","stackTrace","SQLException");
    }

    @Test void expiredTechnicalSessionIsRejected() throws Exception {
        String token=login("reader");
        assertThat(request("GET","/api/technical/records",null,token).statusCode()).isEqualTo(200);
        // Test-only short TTL on this unique session; the configured default stays 3600s.
        cn.dev33.satoken.stp.StpUtil.renewTimeout(token,1);
        org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(4)).untilAsserted(()->
                assertThat(request("GET","/api/technical/records",null,token).statusCode()).isEqualTo(401));
    }

    @Test void valkeyFailureNeverAllowsAuthenticatedAccess() throws Exception {
        String token=login("validator");
        var docker=org.testcontainers.DockerClientFactory.instance().client();
        docker.pauseContainerCmd(valkey.getContainerId()).exec();
        try {
            assertThat(request("GET","/api/technical/records",null,token).statusCode()).isEqualTo(503);
        } finally { docker.unpauseContainerCmd(valkey.getContainerId()).exec(); }
        assertThat(request("GET","/api/technical/records",null,token).statusCode()).isEqualTo(200);
    }

    @Test void migrationUpgradesFromPreviousVersion() {
        var previous=Flyway.configure().dataSource(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword())
                .schemas("upgrade_verification").target("1").load();
        previous.migrate();
        assertThat(previous.info().current().getVersion().getVersion()).isEqualTo("1");
        var current=Flyway.configure().dataSource(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword())
                .schemas("upgrade_verification").load();
        assertThat(current.migrate().migrationsExecuted).isEqualTo(8);
        assertThat(current.validateWithResult().validationSuccessful).isTrue();
    }

    @Test void migrationFailureStopsStartupAndUnappliedSqlCanBeRecovered(
            @org.junit.jupiter.api.io.TempDir java.nio.file.Path directory) throws Exception {
        var script=directory.resolve("V10__deliberately_failed_probe.sql");
        java.nio.file.Files.writeString(script,"""
                CREATE TABLE failure_probe (id BIGINT PRIMARY KEY);
                SELECT * FROM intentionally_missing_migration_dependency;
                """);
        String schema="failed_upgrade_verification";
        String locations="classpath:db/migration,filesystem:"+directory;
        Flyway.configure().dataSource(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword()).schemas(schema).defaultSchema(schema).load().migrate();
        var application=new SpringApplication(MesApplication.class);
        application.setWebApplicationType(org.springframework.boot.WebApplicationType.NONE);
        assertThatThrownBy(()->application.run(
                "--spring.profiles.active=test", "--debug=false", "--logging.level.root=OFF",
                "--spring.main.banner-mode=off",
                "--spring.datasource.url="+postgres.getJdbcUrl(),
                "--spring.datasource.username="+postgres.getUsername(),
                "--spring.datasource.password="+postgres.getPassword(),
                "--spring.data.redis.host="+valkey.getHost(),
                "--spring.data.redis.port="+valkey.getMappedPort(6379),
                "--spring.data.redis.password=", "--mes.technical-password=technical-test-only",
                "--spring.flyway.schemas="+schema, "--spring.flyway.default-schema="+schema,
                "--spring.flyway.locations="+locations))
                .hasStackTraceContaining("V10__deliberately_failed_probe.sql")
                .hasStackTraceContaining("intentionally_missing_migration_dependency");
        assertThat(jdbc.queryForObject("SELECT to_regclass(?)",String.class,schema+".failure_probe")).isNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM "+schema+".flyway_schema_history WHERE version='10'",Long.class)).isZero();

        // This is an unapplied, temporary test fixture, never a repository migration.
        java.nio.file.Files.writeString(script,"CREATE TABLE failure_probe (id BIGINT PRIMARY KEY);");
        var recovered=Flyway.configure().dataSource(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword())
                .schemas(schema).defaultSchema(schema).locations(locations.split(",")).load();
        assertThat(recovered.migrate().migrationsExecuted).isEqualTo(1);
        assertThat(recovered.validateWithResult().validationSuccessful).isTrue();
        assertThat(jdbc.queryForObject("SELECT to_regclass(?)",String.class,schema+".failure_probe")).isNotNull();
    }

    @Test void jobClaimIsExclusiveAndExpiredOwnerCannotCommit() {
        var key=java.util.UUID.randomUUID();
        var input=new TechnicalJobService.Payload(1,"lease-verification",100);
        long id=jobs.submit(key,input);
        assertThat(jobs.submit(key,input)).isEqualTo(id);
        assertThatThrownBy(()->jobs.submit(key,new TechnicalJobService.Payload(1,"changed",100))).isInstanceOf(BusinessException.class);
        var first=jobs.claim("worker-one").orElseThrow();
        assertThat(jobs.claim("worker-two")).isEmpty();
        jdbc.update("UPDATE tech_validation_job SET lease_until=CURRENT_TIMESTAMP-INTERVAL '1 second' WHERE id=?",id);
        assertThat(jobs.complete(first)).isFalse();
        jobs.claim("recovery-scan");
        jdbc.update("UPDATE tech_validation_job SET available_at=CURRENT_TIMESTAMP WHERE id=?",id);
        var recovered=jobs.claim("worker-two").orElseThrow();
        assertThat(recovered.leaseToken()).isNotEqualTo(first.leaseToken());
        assertThat(jobs.heartbeat(first)).isFalse();
        assertThat(jobs.complete(recovered)).isTrue();
        assertThat(jobs.view(id).state()).isEqualTo("SUCCEEDED");
        assertThat(jobs.view(id).attempts()).isEqualTo(2);
    }

    @Test void jobFailureRetriesHaveAnUpperBound() {
        long id=jobs.submit(java.util.UUID.randomUUID(),new TechnicalJobService.Payload(1,"retry-limit",0));
        for(int attempt=1;attempt<=3;attempt++) {
            var claim=jobs.claim("retry-worker").orElseThrow();
            assertThat(jobs.fail(claim)).isTrue();
            jdbc.update("UPDATE tech_validation_job SET available_at=CURRENT_TIMESTAMP WHERE id=?",id);
        }
        assertThat(jobs.view(id).state()).isEqualTo("FAILED");
        assertThat(jobs.view(id).attempts()).isEqualTo(3);
        assertThat(jobs.claim("later-worker")).isEmpty();
    }

    @Test void expiredWorkerCannotFailBeforeOrAfterReclaim() {
        long id=jobs.submit(java.util.UUID.randomUUID(),new TechnicalJobService.Payload(1,"failure-fencing",0));
        var expired=jobs.claim("expired-worker").orElseThrow();
        jdbc.update("UPDATE tech_validation_job SET lease_until=CURRENT_TIMESTAMP-INTERVAL '1 second' WHERE id=?",id);
        var expiredState=jdbc.queryForMap("SELECT state,attempts,worker_id,lease_token,lease_until,available_at,finished_at,error_code FROM tech_validation_job WHERE id=?",id);
        assertThat(jobs.fail(expired)).isFalse();
        assertThat(jdbc.queryForMap("SELECT state,attempts,worker_id,lease_token,lease_until,available_at,finished_at,error_code FROM tech_validation_job WHERE id=?",id))
                .isEqualTo(expiredState);

        assertThat(jobs.claim("expiry-recovery-scan")).isEmpty();
        jdbc.update("UPDATE tech_validation_job SET available_at=CURRENT_TIMESTAMP WHERE id=?",id);
        var recovered=jobs.claim("recovered-worker").orElseThrow();
        assertThat(recovered.leaseToken()).isNotEqualTo(expired.leaseToken());
        var recoveredState=jobs.view(id);
        assertThat(jobs.fail(expired)).isFalse();
        assertThat(jobs.view(id)).isEqualTo(recoveredState);
        assertThat(jobs.complete(recovered)).isTrue();
    }

    @Test void migrationIsValid() { assertThat(flyway.validateWithResult().validationSuccessful).isTrue(); }

    @Test void liveOpenApiMatchesSavedContract() throws Exception {
        var response=request("GET","/v3/api-docs",null,null);
        assertThat(response.statusCode()).isEqualTo(200);
        var type=new tools.jackson.core.type.TypeReference<Map<String,Object>>() {};
        var actual=json.readValue(response.body(),type);
        var expected=json.readValue(java.nio.file.Files.readString(java.nio.file.Path.of("../docs/api/openapi.json")),type);
        actual.remove("servers");
        expected.remove("servers");
        assertThat(actual).as("Runtime OpenAPI must match the saved contract; re-export and regenerate clients for intentional API changes")
                .isEqualTo(expected);
    }

    @Test void jdbcAndMapperShareDataAndRespectScope() {
        assertThat(jdbc.getDataSource()).isSameAs(sqlSessionFactory.getConfiguration().getEnvironment().getDataSource());
        assertThat(sqlSessionFactory.getConfiguration().getEnvironment().getTransactionFactory())
                .isInstanceOf(org.mybatis.spring.transaction.SpringManagedTransactionFactory.class);
        var record=service.create(1,1001,new TechnicalDtos.Save("Mapper/JDBC","same datasource"));
        assertThat(service.list(1,"Mapper/JDBC",1,20,"id","desc").items()).extracting(TechnicalDtos.Detail::id).contains(record.id());
        assertThat(service.list(2,"Mapper/JDBC",1,20,"id","desc").items()).isEmpty();
        assertThatThrownBy(()->service.detail(2,Long.parseLong(record.id()))).isInstanceOf(BusinessException.class);
    }

    @Test void serverSortingIsStableAcrossPagesAndPreservesScope() throws Exception {
        String prefix="sort-"+java.util.UUID.randomUUID()+"-";
        var records=new java.util.ArrayList<TechnicalDtos.Detail>();
        for (String suffix : java.util.List.of("B","A","A","C")) {
            records.add(service.create(1,1001,new TechnicalDtos.Save(prefix+suffix,"")));
        }
        int[] seconds={2,3,1,1};
        for (int i=0;i<records.size();i++) {
            jdbc.update("UPDATE tech_validation_record SET updated_at=? WHERE id=?",
                    java.sql.Timestamp.from(java.time.Instant.parse("2026-01-01T00:00:00Z").plusSeconds(seconds[i])),
                    Long.parseLong(records.get(i).id()));
        }
        service.create(2,2001,new TechnicalDtos.Save(prefix+"A","other workshop"));
        String token=login("reader");
        for (String field : java.util.List.of("id","title","updatedAt")) {
            var ascending=switch(field) {
                case "title" -> java.util.List.of(1,2,0,3);
                case "updatedAt" -> java.util.List.of(2,3,0,1);
                default -> java.util.List.of(0,1,2,3);
            };
            for (String direction : java.util.List.of("asc","desc")) {
                var order=direction.equals("asc")?ascending:ascending.reversed();
                var actual=new java.util.ArrayList<String>();
                for (int page=1;page<=2;page++) {
                    var response=request("GET","/api/technical/records?query="+prefix+"&page="+page+
                            "&pageSize=2&sortBy="+field+"&sortDirection="+direction,null,token);
                    assertThat(response.statusCode()).isEqualTo(200);
                    var data=json.readTree(response.body()).path("data");
                    assertThat(data.path("total").asLong()).isEqualTo(4);
                    data.path("items").forEach(item->actual.add(item.path("id").asString()));
                }
                assertThat(actual).containsExactlyElementsOf(order.stream().map(index->records.get(index).id()).toList());
            }
        }
        var defaultResponse=request("GET","/api/technical/records?query="+prefix,null,token);
        var explicitResponse=request("GET","/api/technical/records?query="+prefix+"&sortBy=id&sortDirection=desc",null,token);
        assertThat(json.readTree(defaultResponse.body()).path("data"))
                .isEqualTo(json.readTree(explicitResponse.body()).path("data"));
    }

    @Test void sortingRejectsUnknownFieldsDirectionsAndSqlFragments() throws Exception {
        String token=login("reader");
        for (String parameters : java.util.List.of("sortBy=description","sortBy=title%20DESC%3BSELECT%201",
                "sortBy=updated_at","sortDirection=ASC","sortDirection=desc%20NULLS%20FIRST","pageSize=101&sortBy=title")) {
            var response=request("GET","/api/technical/records?"+parameters,null,token);
            assertThat(response.statusCode()).as(parameters).isEqualTo(400);
            assertThat(response.body()).doesNotContain("SQLException","stackTrace","SELECT 1");
        }
        assertThat(request("GET","/api/technical/records?sortBy=title&sortDirection=asc",null,null).statusCode()).isEqualTo(401);
        assertThatThrownBy(()->service.list(1,"",1,20,"title DESC","asc"))
                .isInstanceOf(BusinessException.class).hasMessage("排序字段或方向无效");
    }

    @Test void moreThanAThousandRecordsAreFilteredAndSortedBeforePagination() {
        String prefix="large-"+java.util.UUID.randomUUID()+"-";
        // Test-only fixture, scoped by a unique prefix in the disposable Testcontainers database.
        jdbc.update("""
                INSERT INTO tech_validation_record(workshop_id,title,created_by,updated_by)
                SELECT 1, ? || (n % 7)::text,1001,1001 FROM generate_series(1,1205) n
                """,prefix);
        service.create(2,2001,new TechnicalDtos.Save(prefix+"0","must not count"));
        var expected=jdbc.query("SELECT id FROM tech_validation_record WHERE workshop_id=1 AND title LIKE ? ORDER BY title ASC,id ASC",
                (rs,n)->rs.getString(1),prefix+"%");
        var seen=new java.util.ArrayList<String>();
        for (int page=1;page<=13;page++) {
            var result=service.list(1,prefix,page,100,"title","asc");
            assertThat(result.total()).isEqualTo(1205);
            assertThat(result.items()).hasSize(page==13?5:100);
            seen.addAll(result.items().stream().map(TechnicalDtos.Detail::id).toList());
        }
        assertThat(seen).hasSize(1205).doesNotHaveDuplicates().containsExactlyElementsOf(expected);
        assertThat(service.list(1,prefix,14,100,"title","asc").items()).isEmpty();
    }

    @Test void staleUpdateDoesNotOverwriteOrAddAudit() {
        var record=service.create(1,1001,new TechnicalDtos.Save("Before",""));
        long id=Long.parseLong(record.id());
        service.update(1,id,1001,new TechnicalDtos.Update("After","",0));
        assertThatThrownBy(()->service.update(1,id,1001,new TechnicalDtos.Update("Stale","",0)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("已被修改");
        assertThat(service.detail(1,id).title()).isEqualTo("After");
        assertThat(service.audits(1,id)).hasSize(2);
    }

    @Test void outerTransactionRollsBackRecordAndAudit() {
        var before=jdbc.queryForObject("SELECT count(*) FROM tech_validation_audit",Long.class);
        assertThatThrownBy(()->new TransactionTemplate(transactions).execute(status->{
            service.create(1,1001,new TechnicalDtos.Save("rollback-marker",""));
            mapper.insertForValidation(1,"rollback-marker-mapper");
            assertThat(service.list(1,"rollback-marker",1,20,"id","desc").total()).isEqualTo(2);
            throw new IllegalStateException("simulated failure");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(service.list(1,"rollback-marker",1,20,"id","desc").total()).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM tech_validation_record WHERE title LIKE 'rollback-marker%'",Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM tech_validation_audit",Long.class)).isEqualTo(before);
    }
}

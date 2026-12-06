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
    private String newWorkshop(String token) throws Exception {
        var response=request("POST","/api/system/workshops",Map.of("name","机加-"+java.util.UUID.randomUUID()),token);
        assertThat(response.statusCode()).isEqualTo(200);return json.readTree(response.body()).path("data").path("id").asString();
    }
    private String newSystemUser(String token,java.util.List<String> workshops) throws Exception {
        String name="User"+java.util.UUID.randomUUID().toString().replace("-","");
        var response=request("POST","/api/system/users",Map.of("username",name,"displayName","模具人员","password","S1-01-test-only-password","workshopIds",workshops),token);
        assertThat(response.statusCode()).isEqualTo(200);return name;
    }
    private HttpResponse<String> scopedWorkspace(String token,int version) throws Exception {
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/system/workspace?workshopId=999999"))
                .header("Authorization","Bearer "+token).header("X-Workshop-Context-Version",Integer.toString(version)).GET().build(),HttpResponse.BodyHandlers.ofString());
    }
    @Test void systemAccountsAreCaseInsensitiveAndSeparateFromTechnicalSessions() throws Exception {
        String admin=systemAdmin(),name=newSystemUser(admin,java.util.List.of());
        var duplicate=request("POST","/api/system/users",Map.of("username",name.toLowerCase(java.util.Locale.ROOT),"displayName","重复","password","S1-01-test-only-password","workshopIds",java.util.List.of()),admin);
        assertThat(duplicate.statusCode()).isEqualTo(409);
        assertThat(jdbc.queryForObject("SELECT password_hash FROM sys_user WHERE username_key=?",String.class,name.toLowerCase(java.util.Locale.ROOT)))
                .startsWith("pbkdf2-sha256$").doesNotContain("S1-01-test-only-password");
        String token=systemLogin(name.toUpperCase(java.util.Locale.ROOT));
        assertThat(request("GET","/api/system/users",null,token).statusCode()).isEqualTo(403);
        assertThat(request("GET","/api/system/context",null,login("validator")).statusCode()).isEqualTo(401);
        assertThat(request("GET","/api/technical/records",null,token).statusCode()).isEqualTo(401);
        assertThatThrownBy(()->system.initializeAdministrator("another","S1-01-test-only-password")).isInstanceOf(BusinessException.class);
    }
    @Test void systemWorkshopContextRejectsUnauthorizedAndStaleTabs() throws Exception {
        String admin=systemAdmin(),one=newWorkshop(admin),two=newWorkshop(admin),other=newWorkshop(admin);
        String name=newSystemUser(admin,java.util.List.of(one,two)),token=systemLogin(name);
        assertThat(scopedWorkspace(token,0).statusCode()).isEqualTo(409);
        assertThat(request("POST","/api/system/context/switch",Map.of("workshopId",one),token).statusCode()).isEqualTo(400);
        assertThat(request("POST","/api/system/context/switch",Map.of("workshopId",one,"expectedVersion",-1),token).statusCode()).isEqualTo(400);
        assertThat(request("POST","/api/system/context/switch",Map.of("workshopId",one,"expectedVersion",0),token).statusCode()).isEqualTo(200);
        assertThat(request("POST","/api/system/context/switch",Map.of("workshopId",other,"expectedVersion",1),token).statusCode()).isEqualTo(403);
        assertThat(request("POST","/api/system/context/switch",Map.of("workshopId",two,"expectedVersion",0),token).statusCode()).isEqualTo(409);
        assertThat(request("POST","/api/system/context/switch",Map.of("workshopId",two,"expectedVersion",1),token).statusCode()).isEqualTo(200);
        assertThat(scopedWorkspace(token,1).statusCode()).isEqualTo(409);
        assertThat(json.readTree(scopedWorkspace(token,2).body()).path("data").path("workshopId").asString()).isEqualTo(two);
        String another=systemLogin(name);assertThat(another).isNotEqualTo(token);
        assertThat(scopedWorkspace(another,0).statusCode()).isEqualTo(409);
        assertThat(request("POST","/api/system/auth/logout",null,another).statusCode()).isEqualTo(200);
        assertThat(request("GET","/api/system/context",null,another).statusCode()).isEqualTo(401);
        assertThat(scopedWorkspace(token,2).statusCode()).isEqualTo(200);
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
                    return request("POST","/api/system/users",Map.of("username",variant,"displayName","并发夹具","password","S1-01-test-only-password","workshopIds",java.util.List.of()),admin).statusCode();
                }));
            }
            assertThat(ready.await(5,java.util.concurrent.TimeUnit.SECONDS)).isTrue();start.countDown();
            assertThat(java.util.List.of(futures.get(0).get(),futures.get(1).get())).containsExactlyInAnyOrder(200,409);
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sys_user WHERE username_key=?",Long.class,name.toLowerCase(java.util.Locale.ROOT))).isEqualTo(1);
    }
    @Test void systemConcurrentSwitchesOnlyCommitOneContextVersion() throws Exception {
        String admin=systemAdmin(),one=newWorkshop(admin),two=newWorkshop(admin);
        String token=systemLogin(newSystemUser(admin,java.util.List.of(one,two)));
        try(var executor=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.List<java.util.concurrent.Callable<Integer>> tasks=java.util.List.of(
                    ()->request("POST","/api/system/context/switch",Map.of("workshopId",one,"expectedVersion",0),token).statusCode(),
                    ()->request("POST","/api/system/context/switch",Map.of("workshopId",two,"expectedVersion",0),token).statusCode());
            var futures=executor.invokeAll(tasks);
            assertThat(java.util.List.of(futures.get(0).get(),futures.get(1).get())).containsExactlyInAnyOrder(200,409);
        }
        assertThat(json.readTree(request("GET","/api/system/context",null,token).body()).path("data").path("version").asInt()).isEqualTo(1);
    }
    @Test void systemUserAndSwitchAuditsRollbackWithTheirCommands() throws Exception {
        String admin=systemAdmin(),workshop=newWorkshop(admin),name="Rollback"+java.util.UUID.randomUUID().toString().replace("-","");
        var bad=request("POST","/api/system/users",Map.of("username",name,"displayName","回滚夹具","password","S1-01-test-only-password","workshopIds",java.util.List.of("999999999")),admin);
        assertThat(bad.statusCode()).isEqualTo(400);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sys_user WHERE username=?",Long.class,name)).isZero();
        String token=systemLogin(newSystemUser(admin,java.util.List.of(workshop)));
        jdbc.execute("CREATE FUNCTION system_audit_failure_fixture() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.action='WORKSHOP_SWITCHED' THEN RAISE EXCEPTION 'controlled audit failure'; END IF; RETURN NEW; END $$");
        jdbc.execute("CREATE TRIGGER system_audit_failure_fixture BEFORE INSERT ON sys_audit FOR EACH ROW EXECUTE FUNCTION system_audit_failure_fixture()");
        try {
            assertThat(request("POST","/api/system/context/switch",Map.of("workshopId",workshop,"expectedVersion",0),token).statusCode()).isEqualTo(503);
            assertThat(json.readTree(request("GET","/api/system/context",null,token).body()).path("data").path("version").asInt()).isZero();
        } finally {jdbc.execute("DROP TRIGGER system_audit_failure_fixture ON sys_audit");jdbc.execute("DROP FUNCTION system_audit_failure_fixture()");}
    }
    @Test void systemMigrationUpgradesV3WithoutChangingTechnicalFacts() {
        var old=Flyway.configure().dataSource(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword()).schemas("system_upgrade").target("3").load();old.migrate();
        jdbc.update("INSERT INTO system_upgrade.tech_validation_record(workshop_id,title,created_by,updated_by) VALUES (1,'preserved',1,1)");
        var current=Flyway.configure().dataSource(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword()).schemas("system_upgrade").load();
        assertThat(current.migrate().migrationsExecuted).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM system_upgrade.tech_validation_record",Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM system_upgrade.sys_user",Long.class)).isZero();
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
        assertThat(current.migrate().migrationsExecuted).isEqualTo(3);
        assertThat(current.validateWithResult().validationSuccessful).isTrue();
    }

    @Test void migrationFailureStopsStartupAndUnappliedSqlCanBeRecovered(
            @org.junit.jupiter.api.io.TempDir java.nio.file.Path directory) throws Exception {
        var script=directory.resolve("V5__deliberately_failed_probe.sql");
        java.nio.file.Files.writeString(script,"""
                CREATE TABLE failure_probe (id BIGINT PRIMARY KEY);
                SELECT * FROM intentionally_missing_migration_dependency;
                """);
        String schema="failed_upgrade_verification";
        String locations="classpath:db/migration,filesystem:"+directory;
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
                .hasStackTraceContaining("V5__deliberately_failed_probe.sql")
                .hasStackTraceContaining("intentionally_missing_migration_dependency");
        assertThat(jdbc.queryForObject("SELECT to_regclass(?)",String.class,schema+".failure_probe")).isNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM "+schema+".flyway_schema_history WHERE version='5'",Long.class)).isZero();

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

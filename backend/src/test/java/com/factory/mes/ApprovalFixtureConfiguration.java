package com.factory.mes;

import com.factory.mes.workflow.WorkflowCommandService;
import com.factory.mes.workflow.contract.ApprovalCallbackHandler;
import com.factory.mes.workflow.contract.WfInstance;
import com.factory.mes.workflow.dto.WorkflowDtos.StartRequest;
import com.factory.mes.platform.web.ApiResponse;
import com.factory.mes.platform.web.BusinessException;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.validation.Valid;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.DependsOn;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.util.concurrent.atomic.AtomicBoolean;

@TestConfiguration
public class ApprovalFixtureConfiguration {
 @Bean @DependsOn("flywayInitializer") FixtureCallback fixtureCallback(JdbcTemplate jdbc){
  jdbc.execute("CREATE TABLE IF NOT EXISTS wf_business_test_fixture(id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,workshop_id BIGINT NOT NULL,status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',version INTEGER NOT NULL DEFAULT 0,publications INTEGER NOT NULL DEFAULT 0)");return new FixtureCallback(jdbc);
 }
 public static class FixtureCallback implements ApprovalCallbackHandler {
  private final JdbcTemplate jdbc;
  public final AtomicBoolean fail=new AtomicBoolean();
  FixtureCallback(JdbcTemplate jdbc){this.jdbc=jdbc;}
  @Override public String getBusinessType(){return "TEST_APPROVAL";}
  @Override public void validateSubmission(Long id,WfInstance instance){
   var rows=jdbc.queryForList("SELECT * FROM wf_business_test_fixture WHERE id=? AND workshop_id=? AND version=? AND status='IN_REVIEW'",id,instance.workshopId(),instance.businessVersion());
   if(rows.size()!=1)throw new BusinessException(HttpStatus.CONFLICT,"测试单据不满足提交条件");
  }
  @Override public void onApprovalPass(Long id,WfInstance instance){
   if(jdbc.update("UPDATE wf_business_test_fixture SET status='PUBLISHED',publications=publications+1,version=version+1 WHERE id=? AND workshop_id=? AND version=? AND status='IN_REVIEW'",id,instance.workshopId(),instance.businessVersion())!=1)throw new BusinessException(HttpStatus.CONFLICT,"测试发布就绪检查失败");
   if(fail.get())throw new IllegalStateException("controlled approval callback failure");
  }
  @Override public void onApprovalReject(Long id,WfInstance instance,String reason){jdbc.update("UPDATE wf_business_test_fixture SET status='REJECTED',version=version+1 WHERE id=? AND workshop_id=?",id,instance.workshopId());}
 }
 @TestComponent @RestController @Hidden
 public static class FixtureStartEndpoint {
  private final WorkflowCommandService commands;
  private final JdbcTemplate jdbc;
  FixtureStartEndpoint(WorkflowCommandService commands,JdbcTemplate jdbc){this.commands=commands;this.jdbc=jdbc;}
  @PostMapping("/api/workflow/test/start") @Transactional
  public ApiResponse<WfInstance> start(@Valid @RequestBody StartRequest body){
   jdbc.update("UPDATE wf_business_test_fixture SET status='IN_REVIEW' WHERE id=? AND status='DRAFT'",body.businessId());return ApiResponse.ok(commands.start(body));
  }
 }
}

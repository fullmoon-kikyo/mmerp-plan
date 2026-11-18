package com.factory.mes.workflow;

import com.factory.mes.workflow.application.WorkflowService;
import com.factory.mes.workflow.dto.WorkflowDtos.SubmissionOptions;
import org.springframework.stereotype.Service;

/** Business submit forms retrieve the enabled revision and selectable members without definition-management privileges. */
@Service
public class WorkflowQueryService {
 private final WorkflowService service;
 public WorkflowQueryService(WorkflowService service){this.service=service;}
 public SubmissionOptions submissionOptions(String businessType,int contextVersion){return service.submissionOptions(businessType,contextVersion);}
}

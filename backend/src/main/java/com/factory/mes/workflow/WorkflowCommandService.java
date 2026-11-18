package com.factory.mes.workflow;

import com.factory.mes.workflow.application.WorkflowService;
import com.factory.mes.workflow.dto.WorkflowDtos.StartRequest;
import com.factory.mes.workflow.contract.WfInstance;
import jakarta.validation.Valid;
import org.springframework.stereotype.Service;
import org.springframework.validation.annotation.Validated;
import org.springframework.transaction.annotation.Transactional;

/** Business module calls this inside its submit transaction; no arbitrary-ID HTTP start endpoint. */
@Service
@Validated
public class WorkflowCommandService {
 private final WorkflowService service;
 public WorkflowCommandService(WorkflowService service){this.service=service;}
 @Transactional public WfInstance start(@Valid StartRequest request){return service.start(request);}
}

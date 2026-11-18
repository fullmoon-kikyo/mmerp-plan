package com.factory.mes.system;

import com.factory.mes.system.application.SystemService;
import com.factory.mes.system.infrastructure.AdministrationRepository;
import com.factory.mes.system.dto.AdministrationDtos.AuditDetail;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

/** Cross-module audit writes join the caller's transaction; no independent audit commit. */
@Service
public class SystemCommandService {
 private final SystemService system;
 private final AdministrationRepository repository;
 public SystemCommandService(SystemService system,AdministrationRepository repository){this.system=system;this.repository=repository;}
 @Transactional(propagation=Propagation.MANDATORY)
 public void auditWorkflow(String action,long target,String label,Integer before,Integer after){
  if(!List.of("WORKFLOW_DEFINITION_CREATED","WORKFLOW_DEFINITION_REVISED","WORKFLOW_STARTED","WORKFLOW_APPROVED","WORKFLOW_REJECTED","WORKFLOW_TRANSFERRED").contains(action))throw new IllegalArgumentException("Unsupported workflow audit action");
  long actor=system.requireSystemIdentity();
  repository.audit(actor,action,action.startsWith("WORKFLOW_DEFINITION")?"WORKFLOW_DEFINITION":"WORKFLOW_INSTANCE",target,new AuditDetail(1,label,before,after,List.of(),List.of()));
 }
}

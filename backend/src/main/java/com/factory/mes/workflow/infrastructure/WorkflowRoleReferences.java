package com.factory.mes.workflow.infrastructure;

import com.factory.mes.system.SystemRoleReferenceQuery;
import org.springframework.stereotype.Component;

@Component
public class WorkflowRoleReferences implements SystemRoleReferenceQuery {
 private final WorkflowRepository repository;
 public WorkflowRoleReferences(WorkflowRepository repository){this.repository=repository;}
 @Override public boolean referencesRole(long roleId){return repository.referencesRole(roleId);}
}

package com.factory.mes.workflow.contract;

public record WfInstance(long id,String businessType,long businessId,int businessVersion,long applicantId,int definitionRevision,String status) {}

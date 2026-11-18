package com.factory.mes.workflow.contract;

/** Business handlers validate authority/readiness and write business state in the caller's local transaction. */
public interface ApprovalCallbackHandler {
 String getBusinessType();
 void validateSubmission(Long businessId,WfInstance proposedInstance);
 void onApprovalPass(Long businessId,WfInstance instance);
 void onApprovalReject(Long businessId,WfInstance instance,String rejectReason);
 default void onApprovalCancel(Long businessId,WfInstance instance){throw new UnsupportedOperationException("Withdrawal is not enabled");}
}

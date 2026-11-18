# 审批公开契约

更新：2026-11-18，依据 [ADR-030](../adr/ADR-030-role-only-access.md) 取消多车间。正式 system 登录类型，前缀 `/api/workflow`；所有接口移除 X-Workshop-Context-Version 请求头，不再校验车间上下文。技术令牌401，权限不足403；列表分页默认1/20，最大100。

| 接口 | 用途 / 权限 |
|---|---|
| GET /definitions?query&page&pageSize | 按业务类型的最新修订列表；wf:definition:read 或 manage |
| POST /definitions | 创建首次定义；wf:definition:manage |
| PUT /definitions/{id} | 按 expectedVersion 创建新修订，不覆盖旧节点；wf:definition:manage |
| GET /groups?query | 角色组及具有效处理权限的成员，最多100组，支持名称搜索；wf:definition:manage 或 wf:instance:start |
| GET /submission-options?businessType | 全系统启用修订及对应组成员，业务表单选人；wf:instance:start |
| GET /tasks?box=PENDING或PROCESSED&query&page&pageSize | 本人分配任务；wf:instance:read 或 wf:task:process |
| GET /instances?query&page&pageSize | 本人发起；上项权限或 wf:instance:start |
| GET /instances/{id} | 仅申请人/曾受派参与人可看冻结定义、任务和历史；上项读取权限；管理员不能仅凭身份旁观或代办 |
| POST /tasks/{id}/actions | APPROVE/REJECT/TRANSFER；wf:task:process，转办另需 wf:task:transfer；必须实际分配人 |

定义输入：businessType（大写编码，最多64）、name（80）、enabled、expectedVersion、1～20节点。节点 key（64）、name（80）、roleId 字符串、mode ANY/ALL，节点编码不得重复，角色组须存在且启用。定义绑定角色组，实际选人由业务提交决定。

动作输入：action、comment（最多1000，驳回非空）、transferToUserId（转办必填）、UUID requestKey、expectedVersion。返回 ActionResult(instanceId,taskId,status,version)，同键重复返回原结果，页面重新 GET 详情。409须刷新，不能更改负载后沿用同一键，也不能以乐观更新显示关键结果已成功。

转办名单来自实例 Snapshot 当前节点 members，排除已占用席位；不以当前角色查询替换冻结组。自审须申请人实际受派。没有取消、撤回、任意状态更新或实例删除接口。

公开入口：WorkflowQueryService.submissionOptions 与 WorkflowCommandService.start(StartRequest)。StartRequest 包含 definitionId、businessId、businessVersion、summary、selectedByNode、requestKey，移除 contextVersion。WfInstance 回调契约移除 workshopId。业务模块在自身事务中校验单据授权与提交状态，Workflow 校验回调及组内选人；浏览器无任意 businessId 发起入口。

ApprovalCallbackHandler 的 validateSubmission/onApprovalPass/onApprovalReject 与任务、实例、历史及审计使用同一个本地事务。最终回调重新校验版本和就绪条件，失败全部回滚。未接入真实业务回调时，定义可配置不代表 BOM 已发布。

请求键、定义修订和进行中业务约束改为全系统范围。旧字段、旧版本头和旧公开 Java 方法参数均有兼容性变化，业务调用方与生成客户端必须同步更新。OpenAPI 保留独立 WorkflowDetail 模型，正式路由角色标识由服务端有效 wf 权限生成；具体访问仍由权限码和任务资格校验。

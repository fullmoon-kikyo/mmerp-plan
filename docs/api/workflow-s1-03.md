# S1-03 审批公开契约

2026-11-15，正式system登录类型，`/api/workflow/**`；每个接口必填 `X-Workshop-Context-Version`。车间从服务端取得，旧上下文409；技术令牌401。列表分页默认1/20，最大100。

| 接口 | 用途 / 权限 |
|---|---|
| GET /definitions?query&page&pageSize | 最新修订列表；wf:definition:read或manage |
| POST /definitions | 创建首次定义；wf:definition:manage |
| PUT /definitions/{id} | 按expectedVersion创建新修订；不覆盖旧节点；wf:definition:manage |
| GET /groups?query | 角色组参考及当前车间有效审批成员，最多100组，可按名称搜索；wf:definition:manage或wf:instance:start |
| GET /submission-options?businessType | 当前启用修订和其节点对应组成员，供业务提交表单选人；wf:instance:start，不要求定义管理权限 |
| GET /tasks?box=PENDING或PROCESSED&query&page&pageSize | 本人分配任务；wf:instance:read或wf:task:process |
| GET /instances?query&page&pageSize | 本人发起；上项权限或wf:instance:start |
| GET /instances/{id} | 仅申请人/曾被分配任务的参与人可看冻结定义、任务和历史；上项读取权限。管理员不能仅凭身份旁观或代办 |
| POST /tasks/{id}/actions | APPROVE/REJECT/TRANSFER；wf:task:process；TRANSFER另需wf:task:transfer；必须当前分配人 |

定义输入：businessType（大写编码，最多64）、name（80）、enabled、expectedVersion、1～20节点。节点key（64）、name（80）、roleId字符串、mode ANY/ALL；节点key不可重复，组须存在且启用。节点绑定组，实际选人由业务提交时决定，定义页不写真实审批人。

动作输入：action、comment（最多1000，驳回非空）、transferToUserId（转办必填）、UUID requestKey、expectedVersion。返回 ActionResult(instanceId,taskId,status,version)，同键重复返回保存的原结果，页面随后重新GET详情。409须刷新；不可改负载后静默使用同一键，也不可在关键结果上做乐观更新。

转办名单来自实例Snapshot当前节点members，排除本节点已占用席位；不查询当前角色成员代替冻结组。允许申请人作为正常分配人自审，不能越过分配资格。没有取消、撤回、任意状态更新或实例删除接口。

跨模块公开入口：`WorkflowQueryService.submissionOptions` 和 `WorkflowCommandService.start(StartRequest)`。StartRequest包含definitionId、businessId、businessVersion、summary、selectedByNode、requestKey、contextVersion；业务模块必须在自身事务内验证单据并提交，Workflow校验注册的ApprovalCallbackHandler及组内选人。没有给浏览器开放任意businessId的发起接口。

`ApprovalCallbackHandler`提供getBusinessType、validateSubmission、onApprovalPass、onApprovalReject；取消合同保留但不启用。发布前必须重新检查业务版本与就绪条件，失败回滚整个本地事务。没有业务回调注册时不能发起，不能把定义可配置宣称为BOM已能发布。

OpenAPI使用独立 `WorkflowDetail`，避免与技术样例 `Detail` 重名；TypeScript通过真实应用导出生成，不能手改。正式路由标识workflow-user仅由服务端有效wf权限生成，是保留标识，普通角色不能占用；sys与wf菜单标识分别按权限来源计算。

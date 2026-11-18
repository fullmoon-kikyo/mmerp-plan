# S1-03 审批数据与事务

> 现行范围更新（2026-11-18）：负责人取消多车间，依据 [ADR-030](../adr/ADR-030-role-only-access.md)。以下保留 V6/V7 审批 的历史结构说明；其中车间授权、当前车间和范围过滤不再是当前运行规则。已执行 V1～V7 不改写，本轮使用新增 V8__role_only_access.sql 与 V9__guard_workflow_definition_lineage.sql。原验收只证明历史版本，现行验证见[角色访问调整](../acceptance/role-only-access.md)。


2026-11-15，规则见 [workflow](../domain/workflow.md)。V6 新增四表和历史保护；V7 扩充系统操作审计事件，V1～V5不改写。

| 表 | 关键字段及约束 |
|---|---|
| sys_wf_definition | BIGINT id/workshop_id/created_by；business_type；name；revision；enabled；nodes JSONB(DefinitionNodes,schemaVersion=1)；version；created_at。车间+业务类型+修订唯一，同范围最多一条启用定义 |
| sys_wf_instance | 车间、定义FK、业务类型/id/版本、摘要、状态、当前节点、申请人、UUID请求键/负载摘要、版本、时间和Snapshot(schemaVersion=1)。同车间请求键唯一，同业务单据最多一个进行中实例 |
| sys_wf_task | 实例FK、节点索引/编码/名称、分配人/冻结姓名、状态、实际处理人、领取/完成时间、transfer_from任务FK、版本。节点内活跃/已审批席位按处理人唯一 |
| sys_wf_record | 车间/实例/任务FK、动作、操作者/冻结姓名、节点、转办目标、意见、UUID请求键/负载摘要、StoredResult(schemaVersion=1)、时间。请求键按车间唯一；触发器拒绝UPDATE/DELETE |

时间均TIMESTAMPTZ，主键/FK BIGINT，版本INTEGER；HTTP ID为字符串。实例状态IN_PROGRESS/APPROVED/REJECTED；任务WAITING/PENDING/APPROVED/REJECTED/TRANSFERRED/SKIPPED；记录START/APPROVE/REJECT/TRANSFER。没有撤回状态或删除接口。

流程定义修改生成新id/修订，旧行只失效并增加版本，旧节点内容保留；运行实例从自己的冻结Snapshot读取。节点组成员全集与实际选择集合分开保存，姓名/组名也快照化。角色引用通过system公开引用查询SPI保护删除/停用，避免system反向依赖workflow。

启动锁顺序：请求幂等键 → system角色目录短事务锁 → 业务类型定义锁；处理锁顺序：请求幂等键 → 实例行锁，再校验任务版本/处理人。系统角色写与定义引用校验共享角色目录锁，避免引用创建和删除竞争。接收命令后使用服务端车间快照，不反复读取可变的当前车间。

ANY通过一席后跳过本节点其它席位；ALL需全部席位通过。转办保留旧任务，追加新任务并指向旧任务；目标不能占用该节点当前或已审批席位。转办不执行最终业务回调。

启动/动作同键同负载返回原实例/原动作结果；键重用于另一操作者、任务、动作、意见或目标时409。原动作结果在INSERT记录时一次写入，不为幂等重放修改历史。

实例状态、任务变化、记录、业务回调及独立系统操作审计使用同一个本地事务。回调发布就绪失败或SQL/系统审计失败整体回滚；业务模块不得使用独立事务/外部网络调用绕开一致性。业务模块通过公开CommandService提交，必须先验证单据授权和提交状态；handler在启动及最终发布再次校验业务版本/就绪条件。

详情读取使用只读REPEATABLE_READ以避免并发提交后混合实例、任务和记录。列表按服务端条件/分页读取，非跨请求稳定快照。

测试专用 wf_business_test_fixture 和隐藏启动控制器仅在测试源码中，未进入生产JAR/公开契约；它们用于证明真实PG提交、回滚、幂等和并发，不代表真实BOM或订单发布。

## V8 后的审批范围与历史

- sys_wf_definition、sys_wf_instance、sys_wf_record 的 workshop_id 调整为可空历史来源；旧值和外键保留，新记录不依赖该字段，查询及授权不再按它过滤。
- 定义 business_type+revision 全局唯一，每个 business_type 至多一个启用定义；进行中实例按 business_type+business_id 全局唯一；实例与动作记录的 request_key 各自全局唯一。相应列表索引使用全局申请人/实例维度。
- 迁移在改变约束前检查旧车间范围内的全局键冲突；发生冲突即失败并回滚，原数据供负责人定向处理，不重写定义内容、快照、申请人或审批记录。
- 业务类型锁与请求幂等锁不再带车间；调用链移除上下文版本参数。候选成员依据角色与有效处理权限，冻结快照及任务资格继续有效。
- 原 START 幂等负载如包含历史车间信息，应通过兼容读取验证重放，不能为迁移 UPDATE 审批历史；动作版本及事务一致性继续回归。

## V9 补充：旧流程谱系歧义与原子升级

V8 已执行后，通过新增 V9__guard_workflow_definition_lineage.sql 拒绝同一业务类型来自多个旧车间流程谱系，以及启用修订低于全局最新修订的情况。应用设置 `spring.flyway.group: true`，V7 升级时 V8/V9 在同一 PostgreSQL 事务中执行，任一步失败则本次待执行迁移一起回滚。已在此前独立成功的 V8 不会由后一次 V9 失败自动撤销；历史数据、V8 文件和审批记录均不回写。

# S1-01 数据与事务设计

> 现行范围更新（2026-11-18）：负责人取消多车间，依据 [ADR-030](../adr/ADR-030-role-only-access.md)。以下保留 V4 正式身份 的历史结构说明；其中车间授权、当前车间和范围过滤不再是当前运行规则。已执行 V1～V7 不改写，本轮使用新增 V8__role_only_access.sql 与 V9__guard_workflow_definition_lineage.sql。原验收只证明历史版本，现行验证见[角色访问调整](../acceptance/role-only-access.md)。


2026-11-15 实施基线。业务依据：管理员创建本地账号、多车间切换、机加（模具）主要场景；负责人已批准 P0 通过及登录名全局唯一、不区分大小写。

新增 V4：sys_user（身份、显示名、密码派生值、初始化管理员标识）、sys_workshop（可配置车间）、sys_user_workshop（授权关联）、sys_session_context（令牌摘要对应的当前车间/版本）、sys_audit（管理与切换轨迹）。全部使用 BIGINT 主键、数据库外键/唯一约束、TIMESTAMPTZ；不重写 V1～V3，不初始化真实账号或车间。

登录名采用 1～64 位字母/数字及 ._-，首位字母或数字；保留显示形式，数据库生成 lower(username) 唯一键，服务端同规则规范化。姓名单独存储，支持中文。密码使用 JDK PBKDF2WithHmacSHA256 独立随机盐派生，不引入新依赖，不存明文；密码 DTO 不输出值。

正式接口为 /api/system/**，独立 Sa-Token system 登录类型，与 P0 /api/auth 技术身份隔离；统一响应/错误格式不变。首次管理员仅通过显式本机引导创建，从私有文件读取密码；不提供匿名网页初始化或默认密码。

用户建立与授权、车间建立、追加授权及切换审计同一事务。授权只追加，本切片不实现未确认的停用/撤权/角色管理制度。普通账号不自动取得任何管理权限。

会话 Token 仍在 Valkey；数据库只存 SHA256 摘要作为上下文键。每次登录生成独立令牌，初始无当前车间；用户显式选择授权目标。切换锁定该会话行并比较 expectedVersion，更新与审计同成同败；旧页签提交返回 409。工作区读取使用当前服务端上下文快照，不从普通 DTO 接受车间。切换不授予跨车间汇总或库存调拨能力。

本切片最小数据与操作边界在实现前定义；具体人员、岗位、车间编号、审批制度仍不预设。

## 表与字段

| 表 | 字段及用途 | 数据库约束 |
|---|---|---|
| sys_user | id；username 显示登录名；username_key 规范化键；display_name；password_hash；is_administrator；created_by；created_at；version | Identity 主键；ASCII 登录名 CHECK；`lower(username COLLATE "C")` 生成唯一列；姓名非空白；created_by 自引用；version ≥ 0 |
| sys_workshop | id；name；created_by；created_at；version | Identity 主键；名称非空白；创建人 FK；version ≥ 0；本切片不引入未确认的车间编码及名称唯一制度 |
| sys_user_workshop | id；user_id；workshop_id；granted_by；granted_at | 用户/车间/授权人 FK；user_id + workshop_id 联合唯一；重复追加使用冲突忽略 |
| sys_session_context | id；token_hash；user_id；workshop_id（首次登录为空）；version；created_at；updated_at | token_hash CHAR(64) 唯一；用户/车间 FK；version ≥ 0；切换通过 SELECT FOR UPDATE 锁定会话 |
| sys_audit | id；actor_id；action；subject_user_id；from_workshop_id；to_workshop_id；occurred_at | 操作人和可空相关账号/车间 FK；action CHECK；按 id 倒序查询索引 |

所有 id/FK 为 BIGINT，时间为 TIMESTAMPTZ，版本 INTEGER。授权集合通过关联表取得；不存在前端自报 workshop_id 的授权路径。action 仅含 ADMIN_INITIALIZED、USER_CREATED、WORKSHOP_CREATED、WORKSHOP_GRANTED、WORKSHOP_SWITCHED、LOGIN、LOGOUT；不借审计枚举代替未来审批或业务状态机。

首次管理员初始化在事务中获取 PostgreSQL advisory transaction lock，确认账号表为空后建立身份与审计；并发初始化只能成功一次。用户建立失败不会留下部分授权；会话切换失败不会留下已改变车间但无审计的半状态。

V4 只增加新表，不迁移技术样例为正式业务数据。空库初始化、V3→V4 升级及旧技术事实保留由 Testcontainers 实际验证。V4 在本地验证库已执行，后续修正须新增迁移，禁止回写历史。

## V8 后的正式身份用途

sys_user、sys_user_role、sys_role_permission 继续承担身份和角色权限；登录/退出保留审计。sys_workshop、sys_user_workshop 和 sys_session_context 的既有行及外键保留为历史，不再由登录、业务查询或授权逻辑维护和读取。新账号无需车间关联即可工作，旧授权不转换为角色权限。

sys_audit 的历史 from_workshop_id/to_workshop_id 不删除，现行 API 不再输出对应车间字段。新业务表不要求 workshop_id。角色权限目录及关联清除过时 sys:workshop:*，已有其他角色权限保持。

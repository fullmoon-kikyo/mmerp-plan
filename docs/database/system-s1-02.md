# S1-02 系统管理数据字典

> 现行范围更新（2026-11-18）：负责人取消多车间，依据 [ADR-030](../adr/ADR-030-role-only-access.md)。以下保留 V5 系统管理 的历史结构说明；其中车间授权、当前车间和范围过滤不再是当前运行规则。已执行 V1～V7 不改写，本轮使用新增 V8__role_only_access.sql 与 V9__guard_workflow_definition_lineage.sql。原验收只证明历史版本，现行验证见[角色访问调整](../acceptance/role-only-access.md)。


2026-11-15。依据[已确认领域规则](../domain/system-administration.md)及[复用映射](../reference/system-foundation-reuse.md)。新增 V5，不修改已执行 V1～V4。

| 表/变更 | 关键字段 | 约束和用途 |
|---|---|---|
| sys_department | id,parent_id,name,sort_order,version,created_by,created_at,updated_at | BIGINT 自引用树；同父名称 UNIQUE NULLS NOT DISTINCT，顶级重复同样拒绝；排序/版本非负；事务锁和递归查询防后代循环 |
| sys_user.department_id | nullable BIGINT FK | 单所属部门；原账号保持为空，由管理员分配；不改 sys_user_workshop |
| sys_role | id,role_key,name,enabled,version,created_by,created_at,updated_at | 编码、名称分别唯一；编码小写 ASCII；三个系统身份标识不可占用；被引用角色不可删除或停用 |
| sys_role_permission | role_id,permission_code | 联合主键；角色外键；仅允许当前实现的集中权限目录；整体替换同事务 |
| sys_user_role | user_id,role_id,assigned_by,assigned_at | 联合主键和外键；用户角色替换同时增加 sys_user.version |
| sys_setting | id,setting_key,name,value,built_in,version,created_by,created_at,updated_at | key 唯一；普通参数长度1024，名称80，key80；内置 app.name 用作正式布局名称；不存凭证 |
| sys_audit 新增 | target_type,target_id,detail_json | 类型化审计详情 AuditDetail，schemaVersion=1，目标名称、前后版本和前后集合；不记录参数原始值 |

所有时间 TIMESTAMPTZ；主键/外键 BIGINT；版本 INTEGER。参数 value 是普通字符串，不执行表达式/脚本/SQL。JSON 只用于审计，不代替部门、角色或权限关系字段。

部门移动、引用删除、角色维护、账号归属与参数修改均在应用事务内使用短 PostgreSQL advisory transaction lock，再锁定/比较目标版本，避免并发环和引用竞争。仅对低频系统管理写入串行，普通读取、车间切换和未来库存交易不持有此锁。

V5 内置一条非凭证的 app.name，创建人为 null 表示迁移默认值；不初始化真实部门、人员或岗位角色。初始管理员仍沿用 S1-01 的受控初始化，其权限不依赖可编辑角色，避免管理入口被锁出。

角色授权不把部门/角色范围映成车间范围，所有车间读取继续使用 sys_user_workshop + sys_session_context。权限每请求查询数据库，无额外权限缓存。对角色/参数使用分页 SQL 和独立总数查询；部门树/权限目录/角色选择项作为参考集合读取。

## V8 后的权限与部门

正式功能访问按有效角色权限并集，每请求从 PostgreSQL 读取；角色授权不再与任何车间集合相交。部门仍为单一组织归属，其树/唯一性/引用保护和 expectedVersion 规则保持。移除过时 sys:workshop:* 权限关联，保留角色其他能力及角色/部门变更审计，不根据旧车间授权扩大当前权限。

# 正式身份及工作台 API

更新：2026-11-18，现行规则依据 [ADR-030](../adr/ADR-030-role-only-access.md)。契约以实际应用导出的 [OpenAPI](openapi.json) 为准，TypeScript 客户端由 `node scripts/generate-api.ts --export` 生成，禁止手工修改生成文件。

统一 ApiResponse，所有 JSON ID 为十进制字符串，数据库为 BIGINT。除登录外均需正式账号 Bearer 令牌，技术令牌不可使用。

| 方法与路径 | 输入/用途 | 权限 |
|---|---|---|
| POST /api/system/auth/login | username/password；大小写不敏感，独立 accessToken | 匿名 |
| POST /api/system/auth/logout | 退出当前令牌并记录审计 | 已登录 |
| GET /api/system/auth/user | 身份、显示名、有效角色及系统路由标识、主页 | 已登录 |
| GET /api/system/auth/codes | 当前有效角色权限并集 | 已登录 |
| GET /api/system/workspace | 无参数，无车间版本头；Workspace(userId,username) | 已登录 |
| GET /api/system/users | query（登录名/姓名）、page 默认1、pageSize 默认20/最大100 | sys:user:read |
| POST /api/system/users | username、displayName、password，不含 workshopIds | sys:user:create |
| GET /api/system/audit | page、pageSize，按 ID 倒序分页 | sys:audit:read |

UserView 保留 id、username、displayName、roleIds、departmentId、version，移除 workshopIds。AuditView 保留身份、动作、时间、目标和 detail，移除 fromWorkshop/toWorkshop；数据库原审计关联保留。

正式系统移除 GET /context、POST /context/switch、GET/POST /workshops、POST /users/{id}/workshops。权限目录移除 sys:workshop:*，不要求登录后选择车间；旧路由不再受支持。旧客户端须随新后端更新，不能继续调用删除接口或依赖原响应字段。

账号创建及审计同一事务，角色权限由受控管理命令分配。列表使用服务端分页/过滤和固定排序，不能传任意 SQL。权限每请求校验，角色变更下一请求生效；仅隐藏按钮不能替代 API 鉴权。普通账号无管理权限也可直接读取工作台。

错误：400 参数格式/范围无效，401 未登录或凭证无效，403 缺少相应角色权限，404 目标不存在，409 登录名重复或业务版本冲突，503 数据库暂不可用。取消车间选择与上下文版本冲突错误；角色、部门及审批对象的 expectedVersion 继续有效。

P0 技术契约和技术入口独立保留。正式入口 `/#/auth/system-login`，与技术会话隔离。此工作台只提供身份元数据，不代表物料、库存或制造订单已交付。

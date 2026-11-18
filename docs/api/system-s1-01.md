# S1-01 正式身份 API

2026-11-15。契约来源为实际应用导出的 [OpenAPI](openapi.json)，客户端由 `node scripts/generate-api.ts --export` 生成，禁止手工修改生成类型。

统一使用既有 ApiResponse。所有 ID 在 JSON 中均为十进制字符串，数据库为 BIGINT；版本为非负整数。除登录外均需正式账号 Bearer 令牌，技术令牌不可使用。

| 方法与路径 | 输入/用途 | 权限 |
|---|---|---|
| POST /api/system/auth/login | username/password；大小写不敏感，返回独立 accessToken | 匿名 |
| POST /api/system/auth/logout | 退出当前令牌、清理上下文、记录审计 | 已登录 |
| GET /api/system/auth/user | 身份、显示名、前端角色及主页 | 已登录 |
| GET /api/system/auth/codes | 管理权限码集合；普通账号为空 | 已登录 |
| GET /api/system/context | 当前车间、version、授权车间集合 | 已登录 |
| POST /api/system/context/switch | 必填 workshopId、expectedVersion；相同目标不重复切换 | 已登录且目标已授权 |
| GET /api/system/workspace | 必填头 X-Workshop-Context-Version；当前工作区元数据 | 已登录且已选车间 |
| GET /api/system/workshops | 管理员所有车间；普通账号仅授权集合 | 已登录 |
| POST /api/system/workshops | name | 管理员 |
| GET /api/system/users | query（登录名/姓名）、page 默认1、pageSize 默认20/最大100 | 管理员 |
| POST /api/system/users | username、displayName、password、workshopIds（允许空） | 管理员 |
| POST /api/system/users/{id}/workshops | workshopIds，追加授权，重复关联不重复写入 | 管理员 |
| GET /api/system/audit | page、pageSize，按 ID 倒序分页 | 管理员 |

`sys:user:read/create`、`sys:workshop:read/create/grant`、`sys:audit:read` 为本次管理权限码。当前管理员具备整组管理能力，普通用户无管理权限；可编辑角色及分配权限在后续切片实现。

分页返回 items/total/page/pageSize。排序由服务端固定，不接收任意 SQL 排序字段。创建用户及其授权/审计同一事务；未知车间使整个创建回滚。普通创建命令不提供自动重试幂等键；车间创建超时应先查询确认，避免重复名称记录。

错误沿用既有结构与 HTTP 状态：400 参数或未知授权目标，401 未登录/凭证无效，403 管理或车间授权不足，404 授权账号不存在，409 登录名重复/版本过期/未选择车间，503 数据库暂不可用。缺少切换版本返回 400，不能默认按第零版执行。

普通查询参数 workshopId 不能覆盖服务端当前车间。切换失败不会改变原上下文；切换与审计同成同败。旧页签需刷新后使用新版本，禁止捕获 409 后不经刷新静默重放。

本次保留 P0 技术契约和前端技术入口，正式入口为 `/#/auth/system-login`，两套会话隔离。工作区尚无库存、审批和制造订单数据，不能将元数据接口当作这些业务的验收证据。

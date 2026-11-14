# 阶段 0 API 契约

样例端点仅 local/test 启用。JSON 为 `{ code, message, data, requestId }`，成功 code=0；失败为对应 HTTP 状态与通用信息，不暴露 SQL/堆栈/凭证。X-Request-Id 与响应编号一致。

认证头 `Authorization: Bearer <token>`，Sa-Token 签发、Valkey 保存，依赖失败不能放行。

通过当前环境必要认证后，未匹配的资源返回统一 404，不作为通用 500 泄漏内部异常。production Profile 不注册技术登录/记录 Controller；匿名受保护请求仍可能先被全局认证拦截为 401，不能因此认定 Controller 已启用。

| 端点 | 权限/行为 |
|---|---|
| POST /api/auth/login | 技术账号与环境密码，返回 accessToken |
| POST /api/auth/logout | 原会话失效 |
| GET /api/auth/user、/api/auth/codes | 当前身份/权限 |
| GET /api/technical/records | tech:record:read；query/page/pageSize/sortBy/sortDirection |
| POST /api/technical/records | tech:record:create |
| GET /api/technical/records/{id} | tech:record:read |
| PUT /api/technical/records/{id} | tech:record:update；冲突 409 |
| GET /api/technical/records/{id}/audit | tech:audit:read |

运行应用 `/v3/api-docs` 输出 OpenAPI，TypeScript 契约通过工具生成。正式业务按模块维护契约。

列表可选参数 `sortBy=id|title|updatedAt`（默认 `id`）、`sortDirection=asc|desc`（默认 `desc`）。非 id 字段追加同方向 id 排序；排序后再分页，计数仅包含当前车间与过滤条件。字段/方向区分大小写，未知值返回 400；不接受 SQL 列名或表达式。原有未传排序参数的请求行为兼容，pageSize 仍为 1～100。偏移分页期间发生并发数据变更可能改变后续页内容，不提供跨请求快照。

后端集成测试实际请求 `/v3/api-docs`，与保存的 docs/api/openapi.json 深层比较，仅移除环境相关 servers；Java DTO/Controller 变化未更新契约会使测试失败。生成脚本的 --check 进一步比较保存契约与生成 TypeScript，形成两段检查。

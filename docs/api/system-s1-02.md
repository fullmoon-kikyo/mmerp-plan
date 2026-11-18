# S1-02 系统管理 API

2026-11-15。正式账号 Bearer 登录，统一 ApiResponse，ID 在 JSON 和路径契约中均为字符串；精确类型以[生成 OpenAPI](openapi.json)为准。

| 接口 | 用途 | 权限 |
|---|---|---|
| GET /api/system/permissions | 现有权限目录，供勾选 | 正式身份 |
| GET /api/system/roles/page | query/page/pageSize，items/total/page/pageSize | sys:role:read |
| GET /api/system/roles | 角色选择参考集合 | sys:role:read |
| POST、PUT /api/system/roles[/{id}] | roleKey,name,enabled,permissions,expectedVersion | sys:role:create/update |
| DELETE /api/system/roles/{id}?expectedVersion | 未被引用角色删除 | sys:role:delete |
| POST /api/system/users/{id}/roles | roleIds 整体替换，expectedVersion | sys:user:role |
| GET /api/system/departments | 部门树的有序节点集合 | sys:dept:read |
| POST、PUT /api/system/departments[/{id}] | parentId 可空，name,sortOrder,expectedVersion | sys:dept:create/update |
| DELETE /api/system/departments/{id}?expectedVersion | 子部门/用户引用时拒绝 | sys:dept:delete |
| POST /api/system/users/{id}/department | departmentId 可空清除，expectedVersion | sys:user:department |
| GET /api/system/settings/page | query/page/pageSize，服务端筛选分页 | sys:setting:read |
| GET /api/system/settings | 参数参考集合 | sys:setting:read |
| POST、PUT /api/system/settings[/{id}] | settingKey,name,value,expectedVersion | sys:setting:create/update |
| DELETE /api/system/settings/{id}?expectedVersion | 自定义参数删除，内置参数拒绝 | sys:setting:delete |
| GET /api/system/appearance | 实际正式布局使用的 name | 正式身份 |

列表分页默认1/20、每页最大100，查询长度80。请求路径不能带任意 SQL 排序。部门完整树用于树选择；角色/参数表格不在前端全量分页。

新增界面提交 expectedVersion=0（创建没有旧版本）；更新/删除/用户归属须当前版本。旧版本409，参数缺失或越界400，权限不足403，目标不存在404，同级重名/编码重复/引用保护409。角色停用前必须先取消用户分配；内置 app.name 不可改key/删除，值须1～80位非空。

授权变化服务端下一请求生效；旧前端若仍显示按钮也不能越权。刷新管理页会重新读取权限码，重新登录更新路由角色标识。角色分配只影响功能权限，不给用户追加车间。

现有 UserView 加 roleIds、departmentId、version；原字段保留。auth/user.roles 包含有效角色 key 及系统路由标识，auth/codes 返回有效角色权限并集；原技术接口保持隔离。

新增管理审计沿用 GET /api/system/audit，追加 targetType/targetId/detail（类型化版本化JSON文本），旧字段保留，前端展示中文动作和目标。用户角色/部门替换不是增量追加，版本冲突禁止静默重放；车间授权仍沿用 S1-01 的追加语义。

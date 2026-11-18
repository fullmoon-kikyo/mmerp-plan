# S1-01 本地正式账号使用

本地工程用途，更新：2026-11-18。现行角色权限访问依据 [ADR-030](../adr/ADR-030-role-only-access.md)。已有 P0 技术账号继续用于技术测试；正式账号使用独立入口。以下命令已在本机执行，真实密码和令牌不进入 Git 或终端日志。

先按 README 执行 `bash scripts/local.sh init`、`bash scripts/local.sh infra`，完成后端构建。只在空身份库运行一次管理员初始化。密码使用至少 12 位的值，通过编辑器或受控凭证工具写入本机私有文件，文件权限设为 0600，父目录设为 0700；不要把密码作为命令行参数。

```bash
python3 scripts/system-admin.py --username local-admin --password-file .local/s1-01/admin/password
bash scripts/local.sh backend
# 另一个终端
bash scripts/local.sh frontend
```

本轮本地验证管理员登录名为 `local-admin`，密码文件为 `.local/s1-01/admin/password`（已被 Git 忽略）。这不是默认生产账号或可迁移到目标环境的固定凭证。既有账号存在时初始化拒绝，不能用该工具重置密码。

本机已更新的容器入口为 https://localhost:18443/#/auth/system-login ；源码开发入口为 http://127.0.0.1:5888/#/auth/system-login 。登录后直接进入工作台，无需创建、授权或选择车间。管理员创建账号并在系统管理分配角色和部门；部门仅组织归属，角色权限决定显示的菜单、页面区块、操作和 API 访问。审批处理还须实际受派。旧车间授权不会替代当前角色授权。

初始化脚本读取 `.local/runtime.env` 作为本机连接默认值；显式环境变量优先。目标数据库不同须明确设置连接环境，不可将本地密码文件或 runtime.env 打入离线包。初始化以非 Web 模式执行，完成后自动退出；账号、密码派生值和初始化审计在同一事务。

## 已验证检查入口

```bash
bash scripts/stack.sh build
node frontend/tests/smoke/system-workflow.mjs
bash scripts/check.sh e2e
bash scripts/codegraph.sh sync
python3 scripts/verify-p0-graph.py
```

正式 UI 冒烟使用上述本地管理员，从私有文件读取密码，创建随机测试账号及角色并验证直接登录、按角色显示内容、服务端拒绝无权请求、审计和三种桌面布局；不再创建车间或切换上下文。本轮命令结果以[现行验收记录](../acceptance/role-only-access.md)及主负责人实际日志为准，历史执行不视为新行为通过。不会输出密码、令牌或带密码的错误快照。测试会留下带“浏览器”标识的合成数据，请仅用于开发库；不对目标生产库执行。

可使用 MMERP_SYSTEM_URL、MMERP_SYSTEM_ADMIN、MMERP_SYSTEM_PASSWORD_FILE、MMERP_SYSTEM_OUTPUT 显式选择本机预览地址、管理员、私有文件及输出目录。实际部署环境与账号恢复制度仍列后续运行事项；旧 sys_session_context 行只保留历史用途，不参与当前会话校验。

2026-11-18 本机容器正式库为空，本轮使用既有私有密码文件，通过容器内受控非Web初始化入口创建首个 `local-admin`；临时密码文件执行后删除。容器库和开发库保持独立，此操作不复制其他账号、角色或业务数据，也不代表生产账号制度。验证完毕恢复停止临时源码开发服务，保留 HTTPS 容器运行。

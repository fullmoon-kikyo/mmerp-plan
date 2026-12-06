# S1-01 本地正式账号使用

本地工程用途，2026-11-15。已有 P0 技术账号继续用于技术测试；正式账号使用独立入口。以下命令已在本机执行，真实密码和令牌不进入 Git 或终端日志。

先按 README 执行 `bash scripts/local.sh init`、`bash scripts/local.sh infra`，完成后端构建。只在空身份库运行一次管理员初始化。密码使用至少 12 位的值，通过编辑器或受控凭证工具写入本机私有文件，文件权限设为 0600，父目录设为 0700；不要把密码作为命令行参数。

```bash
python3 scripts/system-admin.py --username local-admin --password-file .local/s1-01/admin/password
bash scripts/local.sh backend
# 另一个终端
bash scripts/local.sh frontend
```

本轮本地验证管理员登录名为 `local-admin`，密码文件为 `.local/s1-01/admin/password`（已被 Git 忽略）。这不是默认生产账号或可迁移到目标环境的固定凭证。既有账号存在时初始化拒绝，不能用该工具重置密码。

打开 http://127.0.0.1:5888/#/auth/system-login 。管理员先创建实际使用的车间，再为自己和人员分配车间；普通用户只看到自己获授权的选择。首次登录需显式切换车间，退出后再次登录为独立上下文。

初始化脚本读取 `.local/runtime.env` 作为本机连接默认值；显式环境变量优先。目标数据库不同须明确设置连接环境，不可将本地密码文件或 runtime.env 打入离线包。初始化以非 Web 模式执行，完成后自动退出；账号、密码派生值和初始化审计在同一事务。

## 已验证检查入口

```bash
bash scripts/stack.sh build
node frontend/tests/smoke/system-workflow.mjs
bash scripts/check.sh e2e
bash scripts/codegraph.sh sync
python3 scripts/verify-p0-graph.py
```

正式 UI 冒烟使用上述本地管理员，从私有文件读取密码，创建随机测试账号/车间并验证授权、普通账号登录、两车间切换、刷新保持、审计和三种桌面布局。不会输出密码、令牌或带密码的错误快照。测试会留下带“浏览器”标识的合成数据，请仅用于开发库；不对目标生产库执行。

可使用 MMERP_SYSTEM_URL、MMERP_SYSTEM_ADMIN、MMERP_SYSTEM_PASSWORD_FILE、MMERP_SYSTEM_OUTPUT 显式选择本机预览地址、管理员、私有文件及输出目录。实际部署环境、账号恢复制度和自然过期上下文清理仍列后续运行事项。

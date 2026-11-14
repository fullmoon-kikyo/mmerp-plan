# 第五轮：本地完整容器部署

开始于 2026-11-13，续作日期 2026-11-14。状态：本地切片已交付并通过所列验证，阶段 0 尚未验收。

依据 V3.3 §17/18、P0-02/12/13/14、既有技术记录与认证契约。只验证本机 Linux amd64，正式服务器、企业证书、NAS、RPO/RTO 和 CI 仍待确认。

交付范围：独立 mmerp-stack Compose 项目，PostgreSQL/Valkey/app/gateway 四服务及独立卷；仅网关绑定本机 18080/18443，原 mmerp-local 开发数据与端口保留。自签 TLS 只用于 localhost/127.0.0.1，不安装全局 CA。应用非 root、只读根目录、只写临时目录；秘密通过只读文件挂载，构建上下文只包含已验证 JAR、探针和前端产物。

## 预定义验收

1. 固定基础镜像版本/digest，真实 JRE 启动、非 root、配置树秘密注入，缺失配置清晰失败。
2. HTTPS 证书校验、HTTP 重定向、前端/静态资源正确；API 同源转发，隐藏配置/管理端点不可外访，缺失 JS 不返回 HTML。
3. 真实认证、只读拒写、车间隔离、CRUD/审计/409；响应及网关日志 requestId 可关联，日志/镜像/前端无实际密码或 Token。
4. app/PostgreSQL 重启保留记录；Valkey 不可用时 app readiness 与 API 拒绝，恢复后可用；Nginx liveness 与 app readiness 分开。
5. production Profile 不启用技术登录/记录接口，验证后恢复 local；不以网关改写响应伪造关闭结果。
6. 私有秘密与证书重复 init 不覆盖；up 拒绝过期源码指纹或被替换的镜像；stop/down 保留数据卷。

Agent 后端已交付 Dockerfile、健康探针及 8 个定向 HTTP 行为验证；网关和验收 Agent 中断前保存的候选由主 Agent 审查接手，不把中断当作验证成功。buildx 0.30.1 由固定 Ubuntu 包在项目私有目录提取并校验 SHA，不改全局 Docker 配置。

## 实际结果

| 检查 | 实际命令/结果 | 本地证据 |
|---|---|---|
| 初始化/构建/启动 | `bash scripts/stack.sh init`、`build`、`up` 分别 exit 0；四服务 healthy | round5-stack-build.log、round5-stack-up-fixed.log |
| 后端完整质量函数 | 修复后实际执行原 `check.sh backend`；20 项通过（凭证 1、ArchUnit 3、集成 16），0 失败/错误/跳过；真实运行时 OpenAPI 一致 | round5-stack-rebuild.log |
| 前端完整质量函数 | 首次 build 实际执行原 `check.sh frontend`；类型、表单类型断言、契约、40 项（13+20+7）、构建通过 | round5-stack-build.log |
| 精确产物复用 | 后端修复时只重验后端；后续 repackage 在源码/工具/输出哈希均一致时复用两组件；原 code/all 覆盖不变 | round5-stack-repackage.log、stack/artifact-validation.json |
| HTTPS/接口/隔离/生命周期 | `python3 scripts/verify-stack.py --lifecycle` 最终 exit 0，全部记录的断言通过 | round5-verify-complete.log、round5-stack-lifecycle.json |
| 真实浏览器 | `node frontend/tests/smoke/container-stack.mjs` exit 0；构建产物经 HTTPS 登录、新增、搜索及审计，page errors=0 | round5-container-browser.log/json |
| 完整拆建持久化 | `stack.sh down` 后 `up`；记录和原 Valkey 会话仍有效，没有删除卷 | round5-volume-cycle.json |
| 防误部署 | 陈旧源码指纹、镜像 ID 不符均拒绝；额外 CLI 参数/非法 Profile 拒绝 | round5-build-guards.json、round5-cli-negative-checks.json |
| 初始化保护 | 重复 init 保留 5 个秘密/TLS 文件；缺少一个秘密时拒绝，原文件已恢复 | round5-init-idempotence.json、round5-missing-secret-check.json |
| 代理边界 | 严格证书/主机名验证、同源 API；陌生 Host 400，未启用跨源许可；管理/隐藏/缺失静态资源 404 | round5-stack-lifecycle.json、round5-gateway-boundaries.json |
| 安全自动门禁 | `bash scripts/check.sh security` exit 0；Critical/High 0、Moderate 25、Low 8；OSV 109 项无命中 | round5-check-security.log |
| 交付静态核对 | Python AST、Shell/Node 语法、JSON、文档链接、秘密/忽略规则、基线/迁移/契约/锁文件、已验证产物与运行镜像指纹均通过；四服务仍 healthy | round5-static-delivery.json、round5-changed-files.json |
| 图谱更新 | `bash scripts/codegraph.sh sync` exit 0；本轮未重跑独立 MCP 验收 | round5-codegraph-sync.log |

以上证据均在 Git 忽略的 `.local/` 下，哈希纳入 verification-summary.json。默认浏览器 24 项与千行 3 项沿用第四轮逐项证据，本轮新增容器冒烟单独计数。Worker 进程与备份恢复沿用历史结果，不把容器重启持久化当作灾备验证。

## 实测失败与修正

首次生命周期验证发现 production 未注册资源被通用异常处理返回 500。修复 ApiExceptionHandler，将 NoResourceFoundException/NoHandlerFoundException 映射成稳定 404，并新增真实 HTTP 回归（状态、响应 code、requestId 一致且无内部诊断）；后端 20 项重新通过。

重试中曾把 production 匿名 API 期望设为 404，但全局认证守卫按现有规则返回 401。保留该守卫，修正验收为“匿名 401、已有有效会话访问未注册集合 404、技术登录 404”，最终完整生命周期通过；网关没有改写响应来制造通过。验证结束恢复 local Profile，Nginx 跟随 app 容器地址变化。

## 改动文件与兼容性

新增：

- `deploy/stack/compose.yaml`、`backend.Dockerfile`、`HttpProbe.java`、`gateway.Dockerfile`、`nginx.conf`、`valkey-start.sh`。
- `scripts/stack.sh`、`scripts/stack.py`、`scripts/verify-stack.py`。
- `frontend/tests/smoke/container-stack.mjs`。
- 本记录、`docs/deployment/container-stack.md`、`docs/adr/ADR-026-local-container-stack.md`（Proposed）。

修改：

- `backend/src/main/java/com/factory/mes/platform/web/ApiExceptionHandler.java`、`backend/src/test/java/com/factory/mes/TechnicalIntegrationTest.java`。
- `README.md`、`deploy/README.md`。
- `docs/api/technical-validation.md`、`docs/architecture/compatibility-matrix.md`、`docs/architecture/agent-development-workflow.md`。
- `docs/deployment/environment-baseline.md`、`docs/security/dependency-review.md`。
- `docs/acceptance/phase-0/acceptance-record.md`、`technical-validation-checklist.md`、`verification-summary.json`。

删除：无。没有新增迁移；V1～V3、OpenAPI JSON、生成 TS、前端产品代码及依赖锁保持原样。接口路径、DTO 与成功响应不变；已通过认证但未匹配资源的请求从误报 500 修为 404，匿名 API 仍按认证规则拒绝。

## 未完成项与下一步

- 仍有 25 Moderate、8 Low、企业许可证及新增容器 OS 漏洞/许可证待审；当前 npm/Maven 检查不能覆盖镜像 OS 层。
- Git 尚无首次提交/远端，构建 manifest 的 git_commit=null；CI、正式服务器/网络、企业证书、NAS、RPO/RTO 仍待定。ADR-026 是本地工程候选，尚未批准生产选型。
- 本轮仅验证本机 Linux amd64 与自签 TLS、技术账号和独立数据；不是正式 system 认证或生产部署。阶段 0 仍未由负责人签署，不进入一期业务模块。
- 下一步沿本部署闭环补镜像 OS 扫描/许可证证据和可移植 CI 输入；平台及正式环境明确后再验证企业证书与目标运行环境。

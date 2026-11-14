# 本机完整容器环境

日期：2026-11-14。用于阶段 0 技术验证，不是生产部署模板。仅验证 Ubuntu/WSL2 Linux amd64；企业服务器、证书、NAS、CI、RPO/RTO 仍待确认。

已构建镜像的独立目标机运行入口见 [离线交付与预检](offline-bundle.md)：构建机导出，目标机导入，不要求源码仓库或构建工具。本页保留原 mmerp-stack 操作方式。

## 启动和验证

在仓库根目录执行，前提为已安装当前锁定的 Java/Maven Wrapper、Node/pnpm、Docker/Compose/buildx：

```bash
bash scripts/stack.sh init
bash scripts/stack.sh build
bash scripts/stack.sh up
bash scripts/stack.sh verify
python3 scripts/verify-stack.py --lifecycle
node frontend/tests/smoke/container-stack.mjs
bash scripts/stack.sh status
```

入口为 https://localhost:18443；http://localhost:18080 重定向到 HTTPS。证书是只对 localhost/127.0.0.1 有效的本机自签证书，不安装全局 CA。Python 验收使用生成的 server.crt 校验链和主机名；浏览器冒烟只在自己的本地 context 中允许该自签证书。手动检查可使用 `curl --cacert .local/stack/tls/server.crt https://localhost:18443/readyz`。

技术账号仍为 validator、reader、other-workshop；本套环境的随机密码在 `.local/stack/secrets/MES_TECHNICAL_PASSWORD`，与旧开发环境的 runtime.env 独立，不要复制到日志或 Git。production Profile 没有技术登录或记录 Controller，它仍不是正式 system 认证模块。

## 隔离和密钥

- Compose 项目 mmerp-stack，仅 gateway 发布 127.0.0.1:18080/18443；app/PostgreSQL/Valkey 不发布宿主端口。独立命名卷不复用 mmerp-local，旧的 5888/8080 开发入口保留。
- app UID10001、gateway UID101，根文件系统只读，临时数据写 tmpfs，移除 capabilities 并启用 no-new-privileges。
- 密码由 ConfigTree 从只读文件导入，不放进 Docker 环境、构建参数或镜像层。Valkey 从 stdin 读取配置，密码不作为进程参数。
- 宿主 `.local/stack`、secrets、tls 目录为 0700。文件为只读 0444，让容器中的不同非 root UID 可读；宿主访问由私有父目录保护。不能把这些文件复制到宽松目录。
- init 保留已有秘密及证书。秘密不完整或已有卷却缺失秘密时拒绝重新生成，需恢复原文件；不提供隐式清库、重置卷或自动轮换数据库密码的命令。

## 构建与追溯

build 分别执行原有 backend/frontend 质量函数；成功后记录源码、工具版本及 JAR/dist 哈希。仅当这些均与此前通过记录一致才复用产物；发生后端变更时只重验后端。code/all 原检查项目不变，浏览器与依赖检查按 AGENTS 9.3 的实际影响范围另行执行；纯文档修改不因此触发整套构建。

Docker 构建上下文是 `.local/stack/context/` 下 app、gateway、postgres、valkey 四个白名单目录，只包含已验证 JAR、编译后的探针、静态产物、配置、上游许可证及补丁 Dockerfile；仓库、环境文件及 sibling secrets 不作为构建上下文。build 开始冻结源码输入，质量检查后读取已验证的输入/工具/输出记录，并在暂存和 Docker 构建前后复核。暂存 JAR 和完整前端清单须与已验证产物完全一致；暂存上下文变化同样拒绝。manifest 记录开始时的输入，采用临时文件后原子替换；失败保留旧 manifest，失败构建产生的标签不能据此视为已验证。稳定工作区后重新 build。

build-manifest.json 记录完整构建输入与四服务镜像 ID，up 要求条目恰好覆盖当前 Compose 镜像，遗漏/多余条目、源码已变、镜像标签被替换均拒绝。第十轮建立源码基线后，manifest 记录真实 git_commit 与 git_worktree_dirty；无 HEAD 时明确为 null/dirty。文件哈希继续记录准确构建输入，不能仅凭提交号忽略未提交变化。

build 在覆盖镜像标签前，将上次 manifest 中的四个镜像 ID 保留为 `mmerp-rollback:<服务>-<ID前缀>`，记录 rollback-images.json；旧镜像缺失时停止构建。保留标签防止覆盖原标签后旧镜像失去可用引用，不自动删除这些标签。仅保存旧 ID 不足以形成可用回退。回退仍须核对版本、数据与适用配置，启动器没有隐式清库或自动生产回滚。

PostgreSQL/Valkey 现使用本地派生补丁镜像 `mmerp-postgres:18.6-stage0-p1`、`mmerp-valkey:8.1.11-stage0-p1`，保留原应用版本和基础 digest。两个补丁 Dockerfile 从同一 Debian trixie 安全源下载固定 SHA 的 zlib1g/apt/libapt-pkg7.0 包，在禁网 RUN 中以 dpkg 安装和断言版本；不使用旧 APT 联网或全量 upgrade。候选、签名索引证据与回退范围见 [第七轮记录](../acceptance/phase-0/round7-os-patches-2026-11-14.md)、[ADR-027](../adr/ADR-027-pinned-debian-security-patches.md)（Proposed）。

基础镜像完整版本与 digest 固定在 Dockerfile 中；实际 JRE 为 Temurin 25.0.5+8，Nginx 1.30.6。资源限额仅为本地验证设置，不是生产容量承诺。

本机缺少 buildx 时，本轮从 Ubuntu 固定包 docker-buildx=0.30.1-0ubuntu1~24.04.1 下载、校验 SHA-256 `30723359cf4825afa5ac2087cf5833163f80fb74802bc32e0ed6c9efc13e4b3c` 并提取到 `.local/stack/tools/root`。私有 `.local/stack/docker-config/config.json` 的 cliPluginsExtraDirs 指向该目录；启动器仅对自己的子进程使用该 DOCKER_CONFIG，不修改系统或用户全局配置。新环境应先安装/验证 buildx；脚本不会自动下载未知工具。

## 健康与代理边界

/healthz 只说明 Nginx 存活；/readyz 转发 app 的数据库/Valkey 聚合健康，依赖故障时返回 503。容器健康检查有采样间隔和重试窗口，不保证瞬时更新。

/api/ 保留路径和查询参数同源转发，陌生 Host 被拒绝，没有开放通配 CORS。/actuator、/v3/api-docs、隐藏文件和缺失静态文件对外 404。Nginx 动态解析 app 的 Docker DNS，容器重建后无需手动重启网关。

API 响应 JSON 与 X-Request-Id 一致，网关日志保留相同编号。访问日志只含方法、路径、不含查询串的 URI、状态和耗时，不记录认证头或请求体。

## 生命周期

```bash
bash scripts/stack.sh stop
bash scripts/stack.sh up
# 删除本项目容器和网络，保留命名卷、秘密及证书
bash scripts/stack.sh down
bash scripts/stack.sh up
```

--lifecycle 只操作经 project/service label 确认的本套容器，验证重启、Valkey 故障及 production Profile 后在 finally 恢复 local。production 中匿名 API 仍被认证拦截为 401，使用已有有效会话才能证明未注册的记录集合路由为 404；技术登录本身为 404。不能把重启保留数据等同备份恢复或已满足 RPO/RTO。

镜像/补丁变化或明确需要诊断时，按 [容器检查说明](../security/container-image-audit.md) 显式准备漏洞库，再执行 `bash scripts/check.sh images`；这是独立诊断入口，不是每轮开发默认前置。它不启动容器，不挂载运行秘密，不能替代 JAR/npm 安全检查或企业许可证审批。

完整执行与剩余限制见 [第五轮记录](../acceptance/phase-0/round5-container-stack-2026-11-14.md)。

当前验收脚本输出 `.local/stack/verification.json`、浏览器输出 `.local/stack/browser-verification.json`；每轮交付另复制冻结报告，保留旧轮证据。第七轮验证了原 PostgreSQL/Valkey 基础镜像回退、再应用补丁、会话/记录持久化及备份恢复；完整旧前端/应用版本回退未据本轮宣称通过。

第八轮以两个先失败后通过的隔离回归修复上述一致性问题，新增构建/暂存/manifest 替换失败边界，共 21 项脚本回归通过。五种真实 CLI 缺项/多项拒绝且容器未变，正常构建/启动及基本链路已验证；完整生命周期、浏览器和备份恢复沿用第七轮证据，详见 [第八轮记录](../acceptance/phase-0/round8-build-consistency-2026-11-14.md)。

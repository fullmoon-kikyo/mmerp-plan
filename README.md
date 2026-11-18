# 模具加工车间 ERP/MES

正在执行 V3.3 一期：**P0 已获负责人验收通过，正式账号、部门/角色/系统设置及角色组审批核心已实现**。负责人于 2026-11-18 明确取消多车间功能；登录后按角色权限显示菜单、页面和操作，服务端同步校验访问。现行规则见 [ADR-030](docs/adr/ADR-030-role-only-access.md)，调整验证见[验收清单](docs/acceptance/role-only-access.md)。部署范围为国企内网；继续按实际变更验证业务、权限、事务及离线适配，不重复开展无关安全专项。

## 开发依据

- [AGENTS.md](AGENTS.md) V1.4：核心工程规则唯一来源；后端测试已按批准的 ADR-024 调整为 JUnit 6。
- [总体方案 V3.3](docs/architecture/overall-plan-v3.3.md)、[开发计划](docs/architecture/development-plan.md)、[Agent 协作流程](docs/architecture/agent-development-workflow.md)。
- [UI 设计](docs/frontend/ui-design-spec.md)、[组件开发规范](docs/frontend/ui-development-standards.md)。
- [旧 ERP 指南归档](docs/reference/legacy-erp-reuse-guide.md)：附来源、哈希、历史测试及适用边界。
- [环境基线](docs/deployment/environment-baseline.md)、[兼容性矩阵](docs/architecture/compatibility-matrix.md)。
- [P0 验收候选](docs/acceptance/phase-0/p0-review-candidate.md)、[第十轮指标/样例复核](docs/acceptance/phase-0/round10-p0-closeout-2026-11-14.md)、[基础观测](docs/deployment/observability.md)。
- [离线交付与启动预检](docs/deployment/offline-bundle.md)、[第九轮执行记录](docs/acceptance/phase-0/round9-offline-delivery-2026-11-14.md)。
- [第八轮构建一致性](docs/acceptance/phase-0/round8-build-consistency-2026-11-14.md)、[剩余漏洞核对](docs/security/debian-os-triage-2026-11-14.md)。
- [第七轮 OS 补丁与回退验证](docs/acceptance/phase-0/round7-os-patches-2026-11-14.md)。
- [第六轮镜像检查](docs/acceptance/phase-0/round6-image-audit-2026-11-14.md)、[OS 包安全入口](docs/security/container-image-audit.md)。
- [第五轮完整容器部署](docs/acceptance/phase-0/round5-container-stack-2026-11-14.md)、[容器操作说明](docs/deployment/container-stack.md)。
- [第四轮状态恢复与效率改进](docs/acceptance/phase-0/round4-page-state-2026-11-13.md)、[页面状态约定](docs/frontend/page-state-conventions.md)。
- [第三轮表格验证交付](docs/acceptance/phase-0/round3-table-validation-2026-11-12.md)（2026-11-13 交付复核）、[第二轮完整执行记录](docs/acceptance/phase-0/round2-completion-2026-11-12.md)。
- [阶段 0 清单](docs/acceptance/phase-0/technical-validation-checklist.md)、[实际执行记录](docs/acceptance/phase-0/acceptance-record.md)、[验证摘要](docs/acceptance/phase-0/verification-summary.json)。

## 已建立的技术样例

- Java 25 / Spring Boot 4.0.9、MyBatis-Flex Boot 4 Starter、显式 JDBC、Flyway、PostgreSQL 18.6。
- Sa-Token / Valkey 8.1.11 的 local/test 技术账号、服务端权限与历史技术样例范围；其车间字段不代表现行正式系统授权。
- Vben 5.7.0 web-naive、Naive UI、统一 Tokens 与 Erp 组件，真实分页/服务端排序、新增、修改、详情、审计及版本冲突；列设置、固定列和选择清零。
- 列表查询/分页/排序/滚动恢复，最多 10 项 LRU 内存快照；返回页面重新取数，登录/登出清理；保存中与迟到响应保护。
- OpenAPI 生成 TypeScript 契约、openapi-fetch 类型化客户端和一致性检查。
- 独立技术 Worker、持久化任务、租约/心跳、恢复和有限重试。
- CodeGraph 1.1.1 项目级 CLI/MCP、独立索引与监听验证。
- 独立 PostgreSQL/Valkey/app/Nginx 四服务容器、固定镜像 digest、本机 HTTPS、文件密钥、重启及故障恢复。

上述记录与账号均为技术验证对象，不是正式物料、库存、用户、MRP/APS 或 MES 模型。

## 本地启动

工具版本和安装验证见环境基线；前端实际使用模板固定的 pnpm 10.33.4。

```bash
# 仓库根目录：创建忽略的本地随机凭证和前端配置，不输出密码
bash scripts/local.sh init
bash scripts/local.sh infra

cd backend
./mvnw -B -ntp clean verify
cd ../frontend
pnpm install --frozen-lockfile
cd ..

# 分别在两个终端运行
bash scripts/local.sh backend
bash scripts/local.sh frontend
```

前端 http://127.0.0.1:5888，后端 http://127.0.0.1:8080。技术账号 validator（写入）、reader（只读）、other-workshop（历史技术范围样例），密码位于本机 .local/runtime.env，请勿复制到日志、提示词或 Git。停止依赖使用 `bash scripts/local.sh stop`，保留数据卷。

更多环境说明见 [deploy/README.md](deploy/README.md)，Worker 启动见 [worker/README.md](worker/README.md)。默认仅绑定本机，正式环境/企业证书/NAS 方案尚待确认。

完整容器模式独立于上述开发环境，操作与边界见 [容器说明](docs/deployment/container-stack.md)：

```bash
bash scripts/stack.sh init
bash scripts/stack.sh build
bash scripts/stack.sh up
bash scripts/stack.sh verify --lifecycle
node frontend/tests/smoke/container-stack.mjs
```

入口 https://localhost:18443，使用本机自签证书。该环境的技术密码在 `.local/stack/secrets/MES_TECHNICAL_PASSWORD`，与 runtime.env 独立；`down` 保留数据卷。2026-11-14 实测后端 20 项、前端 40 项及类型/契约/构建通过，完整容器生命周期和真实浏览器登录/新增/查询/审计通过；仅对指纹完全一致的已验证产物复用检查结果。原浏览器 24+3 项沿用下述第四轮证据，本轮未重跑整个默认套件。

内网运行使用独立的 [离线交付入口](docs/deployment/offline-bundle.md)。在构建机导出已验证镜像，目标机预装 Python/Docker/Compose/OpenSSL 后，在包目录运行：

```bash
# 构建机，仓库根目录；输出目录须不存在
python3 scripts/offline.py export --output .local/offline-deliveries/new-delivery
# 将完整原始目录复制至目标机，在交付目录执行
python3 run.py verify
python3 run.py init
python3 run.py load
python3 run.py preflight
python3 run.py up
```

默认入口 https://localhost:19443；目标运行不需要源码、Java、Node 或外部仓库。现场秘密和证书位于包内 runtime，初始化后不再转发该目录；down 保留卷。正式服务器配置与验收仍独立跟进。

第九轮：16 项交付工具回归、前端 43 项及类型/契约/构建通过。真实包在仓库外导入/启动、HTTPS、记录与会话持久化、浏览器登录/新增/查询/审计通过，浏览器外部来源请求和页面错误均为 0；修复模板图标公网依赖，改为本地资源。后端 20 项按未变指纹复用，未重跑安全扫描或默认 24+3 浏览器套件。可交付原始包在 `.local/offline-deliveries/stage0-20261114-offline/`，具体哈希和限制见第九轮记录。

## 已验证的检查入口

```bash
bash scripts/check.sh code
# 依赖本地后端运行；自动启动或复用前端开发服务
bash scripts/check.sh e2e
# 无需后端/凭证：单独运行千行表格专项
bash scripts/check.sh table
node scripts/generate-api.ts --check
python3 scripts/verify-codegraph.py
python3 scripts/verify-worker.py
python3 scripts/verify-backup.py
python3 scripts/audit-backend.py
```

2026-11-13 第四轮：后端 19 项、前端 40 项、浏览器默认套件注册的 24 项及千行专项 3 项均有通过证据。浏览器首次整合 20 项通过，3 项测试导航修正后定向复验通过，再新增并单独验证 1 项迟到保存响应边界；没有把首次失败的整套命令记成单次全绿。类型、契约、构建检查通过。1,200 行虚拟滚动为本地组件观测，非生产 SLA；生产登录冒烟、Worker 进程和备份恢复仍按历史证据引用。

`bash scripts/check.sh e2e` 包含默认浏览器套件和 `pnpm test:table`；`all` 也包含千行专项。仅运行合成 API 的表格交互可在 frontend 下执行 `pnpm test:table-contract`，它启动独立服务器，不使用本地密码。夹具和观测边界见 [表格测试说明](frontend/tests/performance/README.md)。

`bash scripts/check.sh security` 聚合依赖与许可证检查；按既有 High 阈值的自动检查通过；npm/Maven 扫描范围的 Critical/High 为 0，仍有 25 条 Moderate、8 条 Low 及企业许可证审查未关闭。安全记录见 [dependency-review.md](docs/security/dependency-review.md)，不能将功能测试通过视为整体验收通过。

镜像/补丁变更需要定向核对时，可使用 `python3 scripts/audit-images.py update-db` 和 `bash scripts/check.sh images`，固定扫描器需预先安装至项目私有目录；见 [镜像安全说明](docs/security/container-image-audit.md)。该额外诊断不作为每轮开发默认前置；images 仅扫描本机四镜像的 OS 包，保留全部等级与许可缺失项，失败不沿用旧成功摘要；不替代上述 npm/Maven 门禁或企业许可证批准。

## 开发期定向检查

```bash
# 仓库根目录：按修改范围选择，复用 code 内相同函数
bash scripts/check.sh frontend
bash scripts/check.sh backend
# frontend 下：状态/异常操作的独立浏览器入口，不需真实凭证
pnpm test:state
```

每轮先冻结文件接口、按独立范围分工并定向验证，整合/提交按 AGENTS 9.3 记录完整适用检查；仅文档修改核对内容、链接与相关 JSON，注明业务测试未重跑。只有测试夹具变化时，保留未变用例结果并复验受影响项；核对注册用例清单，不能漏测或把失败报告改成通过。`code`/`e2e`/`security`/`all` 的检查项目和脚本阈值保留；依赖/镜像变化、相关修复、正式发布评审或明确要求时执行对应依赖检查，不将工具存在解释为每轮必跑。stack 构建会冻结输入、核对已验证产物及暂存目录，成功后原子写入 manifest；启动拒绝遗漏或多余镜像条目。构建期间修改源码/产物会失败，稳定后重新 build，不手工改 manifest 绕过。Docker Hub 拉取 Ryuk 卡住时使用经过验证的 [同版本官方 GHCR 恢复方法](docs/deployment/environment-baseline.md#2026-11-13测试镜像拉取恢复)，不关闭清理或集成测试。

## CodeGraph

```bash
bash scripts/codegraph.sh version
bash scripts/codegraph.sh status --json
bash scripts/codegraph.sh explore 'TechnicalRecordController TechnicalRecordService'
bash scripts/codegraph.sh sync
```

首次索引使用 `bash scripts/codegraph.sh init`。项目提供 Codex/Gemini MCP 配置，从仓库根目录启动客户端，重启与信任状态须在客户端确认。统一启动器固定版本并关闭遥测、更新检查、自动下载；索引不提交 Git。详见 [CodeGraph 接入说明](docs/deployment/codegraph-setup.md)。

阶段 0 当前按 [开发计划 C0-01～04](docs/architecture/development-plan.md) 集中收尾：证据对账、离线交付/预检、必要工程复核、源码基线与集中验收。正式环境/内网 CI 和业务后续事项分别跟进，不让阶段 0 无期限扩展。

正式开发按“工程验证 → 一期可信库存 → 二期 MRP/APS → 三期 MES”推进，每阶段完成实际验证和负责人验收后进入下一阶段。

## 前端新增回归入口

以下命令在 frontend 下执行，已经纳入 `bash scripts/check.sh code`（预览除外）：

```bash
pnpm typecheck:form
pnpm test:form
pnpm test:dom
```

生产前端登录冒烟仅验证本地构建，不代表正式部署验收。先在一个终端运行预览，再在另一个终端执行检查：

```bash
cd frontend
pnpm -F @vben/web-naive exec vite preview --host 127.0.0.1 --port 5892 --strictPort
# 另一个终端，在 frontend 中：
pnpm test:preview
```

## P0 集中收尾验证

```bash
# 内部指标和连接池释放/等待、会话实际过期由后端集成测试覆盖
bash scripts/check.sh backend
# 当前生产静态包三分辨率测量/截图，只读取技术记录
MMERP_REVIEW_OUTPUT_DIR=.local/phase0-review node frontend/tests/smoke/phase0-review.mjs
# CLI 路由/直接调用与当前源码及 OpenAPI 对照
python3 scripts/verify-p0-graph.py
```

第十轮后端 23 项通过；前端 43 项、类型和构建按同指纹复用。生产包浏览器与三分辨率复核通过，外部来源与页面错误为 0；指标仅供本机/容器内部运维，业务 OpenAPI 不变。以上为 P0 冻结证据；负责人随后明确回复“P0通过，登录名按建议”，本地验收已登记通过。

P0 源码基线：`fec1729fbdd70e00cce46e2cd838c0fccd99af14`（首次提交 `4980d7c`），沿用 origin/main 的既有历史和 MIT LICENSE；作者使用已确认 GitHub 账号的既有隐私邮箱，仅配置本仓库。已按负责人指令推送 GitHub main（同步至 `3e514a8`）；最终元数据提交仅记录验收材料与产物追溯；其后负责人会话确认已补入验收记录。

## 一期 S1-01：正式账号与角色权限

负责人已确认：管理员创建本地账号；登录名全局唯一、不区分大小写；主要面向机加（模具）车间。现行访问按角色权限决定，已取消车间创建、授权和切换。P0 本地验收已通过，业务开发已开始。

本机已更新的容器正式入口：**https://localhost:18443/#/auth/system-login**；源码开发入口：http://127.0.0.1:5888/#/auth/system-login 。本机初始化管理员为 `local-admin`，密码从私有文件 `.local/s1-01/admin/password` 读取，不在文档或终端中输出。技术样例入口与账号继续独立保留。

```bash
# 仅在空身份库、准备好 0600 私有密码文件后执行一次
python3 scripts/system-admin.py --username local-admin --password-file .local/s1-01/admin/password
bash scripts/local.sh backend
# 另一终端
bash scripts/local.sh frontend
# 实际 API + UI 业务冒烟（仅本地开发库，会建立合成账号及角色授权）
node frontend/tests/smoke/system-workflow.mjs
```

使用及连接配置见 [本地账号说明](docs/deployment/system-local.md)；业务规则见 [system 领域](docs/domain/system.md)，数据库见 [S1-01 数据字典](docs/database/system-s1-01.md)，接口见 [API](docs/api/system-s1-01.md)，实际验收见 [S1-01](docs/acceptance/system-s1-01.md)。

原 S1-01 的车间功能验收作为历史保留；现行系统直接登录工作台，用户和审计入口按角色权限显示，角色维护见 S1-02。账号停用/密码恢复、物料、库存和制造订单仍按后续切片交付。正式服务器、内网 CI、NAS、RPO/RTO 仍按试运行和发布节点跟进，不再作为业务开工等待项。

## S1-02：成熟系统基础模块适配

按负责人要求，借鉴若依与本机 agent-project 的成熟部门、角色权限、参数管理设计，适配当前 Java/Naive 技术栈，不再重复设计基础功能。部门表示组织归属，不产生隐含访问权限；现行系统不再提供车间授权。

正式登录后进入“系统管理”（`/#/system/administration`）：维护部门层级、角色与操作权限、账号角色/部门归属、系统参数。内置 `app.name` 修改后实际影响正式布局名称；角色权限变更对已有会话下一请求生效，刷新权限或重新登录同步菜单。初始管理员仍为受控本机初始化，不经普通角色创建取得。

```bash
# 本地开发库：真实部门/角色/参数UI验收，读取私有密码文件，建立合成测试数据
node frontend/tests/smoke/system-administration.mjs
```

来源和适配边界见[复用映射](docs/reference/system-foundation-reuse.md)，业务规则见[系统管理](docs/domain/system-administration.md)，数据库/API见[S1-02数据](docs/database/system-s1-02.md)、[接口](docs/api/system-s1-02.md)，本机结果见[验收](docs/acceptance/system-s1-02.md)。下一步进入轻量审批和物料黄金样板，不以完整后台平台功能为前置。

## S1-03：角色组审批中心

负责人已确认：节点引用现有角色作为审批组，业务提交时选择组内一人或多人；可自审、可转办、不可撤回，转办限启动时冻结的同组成员。定义支持顺序ANY/ALL节点和新修订，运行实例保持原定义和选人快照。

入口 http://127.0.0.1:5888/#/workflow/center 。先在系统管理维护审批组及成员，授予 `wf:instance:read`、`wf:task:process`（需要转办时另授 `wf:task:transfer`）；登录后可直接使用获角色授权的审批功能。流程配置需 `wf:definition:manage`。初始管理员可配置，但不能代办未分配给自己的任务。

实际业务模块使用公开选人查询和提交命令，注册同事务业务回调。当前尚无真实BOM发布模块，审批中心不提供输入任意单据ID发起的演示入口。定义和空任务页面可以实际验证，审批事务由真实PG业务测试夹具验证。

```bash
# 本机开发库，读取私有密码文件；仅建立合成角色/流程定义，不造生产业务单据
node frontend/tests/smoke/workflow-center.mjs
# 明确采用合成审批API响应，验证界面重试/驳回/转办/冲突；不是后端事务验收
node frontend/tests/smoke/workflow-actions.mjs
```

规则、数据、API与实际证据见 [workflow领域](docs/domain/workflow.md)、[数据设计](docs/database/workflow-s1-03.md)、[公开契约](docs/api/workflow-s1-03.md)、[验收](docs/acceptance/workflow-s1-03.md)。下一步进入物料黄金样板，随后BOM业务接入真实审批。


## 2026-11-18：取消多车间，按角色权限访问

工作台、系统管理及审批中心已去除正式车间创建、授权、选择和切换；菜单、页面区块和操作按有效角色权限显示，服务端每请求校验。点击“刷新权限与数据”会同步角色、菜单和路由，移除已失去授权的入口；审批仍只允许实际受派人处理。

本机 HTTPS 容器已更新，正式库与开发库均迁移至 V9。容器首次正式账号初始化为 `local-admin`，采用上述本机私有密码文件；两套数据库仍独立，其他账号及配置不会自动同步。旧离线包19443保留历史版本，需重新导出后才能包含本次功能。

本轮后端56项、前端51项、类型/契约/构建、默认浏览器24项及表格专项3项通过；真实HTTPS账号/角色、系统管理和审批中心冒烟通过。审批动作界面另用明确合成API验证，业务回调事务由真实PG集成测试覆盖。完整范围及证据见[角色访问验收](docs/acceptance/role-only-access.md)。

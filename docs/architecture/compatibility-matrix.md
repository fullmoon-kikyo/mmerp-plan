# 技术兼容性矩阵

最近执行：2026-11-14（第八轮构建一致性与基本链路）；后端 20/前端 40、完整容器生命周期/浏览器沿用第七轮，默认浏览器 24+3 项沿用第四轮证据。以下为实际本地证据；**整体版本冻结仍待许可证、正式环境与阶段验收确认**。

| 组件 | 实际版本 | 实际证据与边界 |
|---|---|---|
| JDK | host Ubuntu OpenJDK 25.0.5.0.3+1-1-24.04.1；容器 Temurin 25.0.5+8 | Wrapper 构建、20 项测试、真实 JRE 容器启动及生命周期通过；正式部署发行版待定 |
| Maven / Wrapper | 3.9.16 / 3.3.4 | only-script Wrapper 可重复执行 clean verify |
| Spring Boot / Framework | 4.0.9 / 7.0.10 | 实际解析，Web/事务/集成测试通过 |
| Jackson | 3.1.7；兼容依赖 2.21.7 | 实际 JAR 中均存在；Web/会话使用 Boot 4 对应集成，经真实请求验证 |
| MyBatis-Flex | 1.11.8 Boot 4 Starter | Mapper 与 JDBC 共享 FlexDataSource；标准 Spring 事务工厂与单一 JDBC 事务管理器，混合读写回滚通过 |
| Spring JDBC | Boot 4.0.9 对应 Starter / Spring 7.0.10 | 显式依赖，与 Mapper 同一事务资源 |
| Sa-Token | 1.46.0 Boot 4 Starter + redis-template | 登录、登出、权限、范围、Valkey 故障拒绝与恢复通过 |
| PostgreSQL / Driver | 18.6 / 42.7.14 | 空库/升级/回滚/备份恢复通过；本地 UTF8、Asia/Shanghai、en_US.utf8 |
| Valkey | 8.1.11 | Compose 鉴权与健康检查、Testcontainers 会话测试通过 |
| Flyway | 11.14.1 | V1～V3 空库、V1→V3 升级、checksum、错误 SQL 阻止应用启动、失败事务回滚与修正后恢复通过 |
| JUnit | 6.0.3 | 负责人批准 ADR-024，20 项测试通过；原 5.14.0 实测不兼容 SpringExtension |
| Testcontainers | 2.0.5 | 独立 PostgreSQL/Valkey、暂停/恢复、清理验证；CI 容器环境待定 |
| ArchUnit | 1.4.1 | Controller 边界、循环依赖和非法夹具验证通过，后续随模块补充规则 |
| Springdoc | 3.0.3 | 实际运行输出 OpenAPI，ID 路径按字符串契约生成 |
| Node / pnpm | 24.21.0 / 10.33.4 | 前端实际构建版本；根目录 Corepack 曾显示的 pnpm 12.18.0 不作为工作区版本 |
| Vben | 5.7.0 web-naive | tag commit 63a38dce49ba109f61607994e21ba921d8e970e9；保留许可证，实际类型/构建/E2E 通过 |
| Vue / Naive UI | 3.5.42 / 2.44.1 | 表单、弹窗、抽屉、列表、权限与三分辨率验证通过 |
| VxeTable / Vxe PC UI | 4.18.13 / 4.14.16 | 服务端排序、列设置/持久化、选择清零、实际固定列滚动通过；1,200 行夹具 DOM 11～12 行并可滚至末行；非生产性能冻结 |
| TypeScript / Vite | 6.0.3 / 8.1.6 | 应用类型检查与构建通过；三类工具链 peer 已按实际版本解决 |
| Vitest / Playwright | 4.1.7 / 1.60.0 | 40 项基础/缓存/表单/DOM；默认 24 项有通过证据（20 首轮+3 修复复验+1 新增），千行 3 项；浏览器 build 1223 |
| OpenAPI TS / fetch | 7.10.1 / 0.15.0 | 独立工具 workspace 使用 TS 5.9.3；业务 TS 6.0.3；契约生成及漂移检查通过 |
| Zod / Vee Validate | 4.6.6 / 4.15.1 | 公开 TypedSchema 适配，20 项回归及实际 tsc 类型断言，含真实 SFC 的容器规则与深代理；旧 Zod 3 消费路径移除 |
| Happy DOM | 21.0.4 | 7 项 DOM/资源安全默认值回归，生产资源加载器未改 |
| tsdown / css | 0.22.14 / 0.22.14 | 配套 stub/构建；Node 最低要求已反映到 engines |
| devtools / inspect | 8.2.1 / 11.4.1 | Vite 8 peer 匹配，独立实际启用探针通过；主应用默认关闭 |
| ECharts | 6.1.0 依赖组合 | 模板依赖已解析，图表业务与性能未验收 |
| Docker / Compose | 29.1.3 / 2.40.3 | 四服务本地容器、tag+digest、持久化、故障恢复及健康检查通过；正式环境未验收 |
| 离线运行工具 | Python 3.12.3 / OpenSSL 3.0.13；上述 Docker/Compose | 16 项定向回归，仓库外仅三种可执行文件的 PATH 导入/启动及持久化通过；无 Git/JDK/Node 运行依赖 |
| Iconify 离线渲染 | @iconify/vue 5.0.1 offline；六图标选自现有 @iconify/json 2.2.476 | 未新增/升级依赖；原 SVG/Lucide 保留，43 项前端测试及构建、实际浏览器零外部请求通过 |
| Nginx / buildx | 1.30.6-alpine3.24 / 0.30.1 | Nginx 镜像固定 digest；非 root/只读、本机 TLS、代理隔离通过；buildx 使用私有插件配置 |
| Trivy / 镜像脚本 | 0.76.2 Linux amd64 | 官方包/二进制 SHA 固定；12 项审计+9 项构建/镜像保留回归通过；Critical 1/High 166，镜像门禁 exit 1 |
| Debian 安全补丁 | zlib1g 1:1.3.dfsg+really1.3.1-1+deb13u1；APT/libapt-pkg7.0 3.0.4 | trixie 签名索引/包 SHA 固定；PG18.6/Valkey8.1.11 不变，6 条目标 High 消失 |
| CodeGraph | 1.1.1 | 本项目索引、CLI、独立 MCP 与文件增改移动删除监听通过；IDE 加载与动态关系边界待补 |
| Timefold / vis-timeline | 未启用 | 二期专项验证，不标为兼容通过 |

镜像实际 digest 和依赖锁文件已入库。未确认 CI、正式服务器、NAS、RPO/RTO，不据本机结果宣称生产可用或整体版本冻结。

第五轮镜像、实际命令与边界见 [容器记录](../acceptance/phase-0/round5-container-stack-2026-11-14.md)；第六轮新增独立 images 门禁，OS 包扫描已完成且未通过；许可证清单仍待企业审查，不纳入 Maven/npm 的清零结论。详见 [第六轮记录](../acceptance/phase-0/round6-image-audit-2026-11-14.md)。

第七轮实际构建重新执行后端 20/前端 40 及类型/契约/构建；后续仅补充镜像保留逻辑时按原哈希复用未变产物。原基础镜像的 Testcontainers 测试与派生镜像的真实部署验证分别记录。详情见 [第七轮记录](../acceptance/phase-0/round7-os-patches-2026-11-14.md)。

第八轮构建使用完全相同的已验证后端/前端产物，未重跑业务测试；正常构建、五种 CLI 拒绝、启动和基本链路通过。来源/产物/上下文变化不发布 manifest；剩余 181 次发现映射为 11 源包、37 CVE，trixie 状态仍受影响。见 [第八轮记录](../acceptance/phase-0/round8-build-consistency-2026-11-14.md)。

现行 AGENTS 已确认国企内网部署、外网不可访问；已执行的 OS 诊断如实保留，不将额外扫描零发现作为每轮开发前置，也不反复进行外网安全标准论证。后续工程重点见 [开发计划](development-plan.md)。

本次计划对齐仅校正文档与证据口径，未重跑测试。标准前端工程与技术页面、CodeGraph 基础能力按既有记录归为本地已验证；最终视觉、样例路由与指标复核列当前收尾，正式环境/业务专项/工具优化分别跟进，详见 [当前清单](../acceptance/phase-0/technical-validation-checklist.md)。

上述“计划对齐”是此前纯文档操作。第九轮实际完成 C0-02：前端按图标改动重验类型/契约/13+20+10=43 项测试和构建，后端 20 项按未变指纹复用；离线完整链路与浏览器冒烟通过，未重跑依赖或镜像扫描。镜像内容采用平台/Config/RootFS 指纹核对，允许 save/load 改变 OCI 索引 ID。详见 [第九轮记录](../acceptance/phase-0/round9-offline-delivery-2026-11-14.md)。

第十轮：后端 23 项及真实池指标、会话过期通过，前端 43 项按同指纹复用；三分辨率技术视觉审阅、9 条图谱路由与直接调用对照通过。未升级依赖，当前交付进入源码基线和集中签署，详见 [P0 验收候选](../acceptance/phase-0/p0-review-candidate.md)。

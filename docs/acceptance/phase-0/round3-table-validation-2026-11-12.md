# 第三轮：服务端排序与统一表格验证

开始日期：2026-11-12；交付复核：2026-11-13（Asia/Shanghai）。状态：本轮本地验证通过，阶段 0 尚未正式验收。命令执行证据保留原日期，不将交付日期当作全套复跑日期。

## 范围与依据

依据 AGENTS.md §6.3/6.4/7、总体方案 §13.6、P0-03/P0-08/P0-15、UI 设计 §4.3/8 和组件规范 §6.4。沿用技术验证记录、validator/reader 角色和服务端车间范围，不定义正式业务模型或批量写操作。

输入为标题过滤、分页及排序；输出为当前车间的有序分页记录。技术列表新增可选 sortBy（id/title/updatedAt）与 sortDirection（asc/desc），默认 id desc。非 id 排序以同方向 id 打破并列，标题按 PostgreSQL 当前排序规则排序；不承诺中文拼音顺序。结果发生并发插入/修改时，普通偏移分页不提供跨请求快照。

影响文件：技术记录 Controller/Service/Mapper、集成测试、保存的 OpenAPI 及自动生成 TypeScript；ErpDataTable、技术页面和 API 包装；新增浏览器用例/专用性能夹具；对应领域/API/验收说明。没有表结构变化，不修改已有 Flyway 脚本。

## 实施前验收场景

1. 六种字段/方向组合在真实 PostgreSQL 中按预期排序；重复标题/时间通过 id 确定顺序；分页无静态数据重复或遗漏。
2. 不传新参数仍为 id desc；未知字段、SQL 片段、未知方向返回 400；未登录拒绝，只读可查且车间隔离、pageSize 上限 100 保持有效。
3. 点击表头发起服务器查询，组件保留服务器返回顺序；排序回第一页，分页和搜索保持排序，重置回默认；过期响应不能覆盖新排序。
4. 刷新、换页、排序后清除实际选中项及计数；固定列和列设置按统一表格工作。
5. 专用浏览器夹具加载至少 1,001 行，复用真实 ErpDataTable；记录可视 DOM 行数、滚动到底及交互耗时。夹具不改变正式 API 分页上限，耗时仅为本机观察值，不作为生产 SLA。

## Agent 分工

主 Agent 串行维护后端/契约并运行整合门禁。前端与验收 Agent 使用 .local/agent-workspaces/ 下两个独立源码快照，分别拥有 UI 实现与新增测试文件；不复制凭证，不并行修改契约或迁移。整合后由主工作区复验。

主工作区按冻结清单的 SHA-256 整合：前端四文件与九个新增测试/夹具文件；只复制明确交付的源码，不复制 Agent 的依赖、环境、临时契约或索引。当前仓库仍未有首次 Git 提交，因此清单不冒充已提交的 diff。

## 实现与 API 兼容性

- Controller 校验字段和方向，Service 再检查白名单；MyBatis `<choose>` 仅选择固定 SQL 字段和方向，不使用 `${}` 插值。非 id 字段追加同方向 id，过滤和车间范围保持原条件，排序后执行 LIMIT/OFFSET。
- 前端排序类型从自动生成的 OpenAPI 派生；更新时间展示列映射到 updatedAt。ErpDataTable 只发排序事件，remote 模式保留服务器返回顺序。搜索/分页保留排序，重置或取消排序回 id desc，排序切回第一页，原请求序号保护继续生效。
- 数据替换清空真实勾选和计数；选择列固定左侧、操作列固定右侧；标题/说明溢出显示 Tooltip。页面提供独立 tableId 保存列偏好，不给所有表格共用硬编码键。
- 列设置使用现有 Vben 工具行内的 Naive UI 明文按钮，调用 Vxe 公开 openCustom；没有新增批量写操作或业务权限。使用当前版本 virtualYConfig、cellConfig.height=48，保持既定 Tokens。
- API 仅增加两个有默认值的可选参数，旧请求仍按 id desc 返回；无表结构变动、无新增迁移，V1～V3 校验值与本轮开始时一致。保存的 OpenAPI 从真实应用导出，schema.ts 由生成器写入。

## 实测问题与修复

1. 默认编号倒序再次取消时，父状态未变，不会触发原 props watcher，导致箭头空白。事件后通过 nextTick 同步受控状态，卸载 guard 防止操作已销毁表格。
2. 浏览器继续复现：排序→翻页→搜索→重置后，API 参数正确而箭头丢失。Vben 每次更新 options 时 cloneDeep 列配置，Vxe 随后重建 ColumnInfo；单次 nextTick 不保证新列已就绪。改在公开 columnsChange 事件恢复排序，先比较 getSortColumns 做幂等，不靠固定延时或重复轮询；保留最初失败与修复后成功日志。
3. toolbarConfig.custom=true 并未让列设置可见，Vben 在没有工具栏插槽/标题时禁用工具行。增加有明确用途的“列设置”按钮及真实插槽，关闭重复的默认齿轮，浏览器验证隐藏列、刷新后保留并恢复。
4. 测试夹具首次的模块路由、根 API 拦截范围、滚动容器及无横向溢出时固定列副本的定位假设曾失败。修正测试代码并单列保留诊断，不将其归因于产品缺陷。隔离两个 Vite 缓存，避免与常规开发服务争用。

## 修改文件

新增：

- 本记录。
- frontend/tests/e2e/table-contract.spec.ts。
- frontend/tests/performance/ 下 README.md、index.html、main.ts、server.mjs、playwright.config.ts、table-contract.config.ts、table-fixture.vue、virtual-table.spec.ts。

修改：

- backend/src/main/java/com/factory/mes/technical/ 下 controller/TechnicalRecordController.java、application/TechnicalRecordService.java、infrastructure/TechnicalRecordMapper.java。
- backend/src/test/java/com/factory/mes/TechnicalIntegrationTest.java。
- frontend/apps/web-naive/src/ 下 components/erp/ErpDataTable.vue、components/erp/types.ts、views/technical/index.vue、api/technical.ts、api/generated/schema.ts（生成）。
- frontend/tests/e2e/technical.spec.ts、frontend/package.json、frontend/UPSTREAM.md、scripts/check.sh。
- README.md、docs/domain/technical-validation.md、docs/api/technical-validation.md、docs/api/openapi.json（导出）、阶段 0 清单/执行记录/验证摘要、兼容性矩阵、Agent 流程说明及依赖检查记录。

删除：无。依赖版本和 pnpm-lock.yaml 未变。

## 实际执行结果

2026-11-12 主工作区实际执行，2026-11-13 核对证据：

| 命令 | 结果与证据 |
|---|---|
| frontend 下 pnpm install --frozen-lockfile | exit 0；依赖锁未变；.local/round3-frozen-install.log |
| bash scripts/check.sh code | exit 0；后端 19（1 凭证+3 架构+15 集成），前端 29（2 基础+20 表单+7 DOM），应用/表单类型断言、运行时 OpenAPI、生成检查及构建通过；.local/round3-check-code-delivery.log |
| bash scripts/check.sh e2e | exit 0；默认浏览器 15、千行专项 3；.local/round3-e2e-table-delivery.log |
| bash scripts/check.sh security | exit 0，保持原 High 阈值；前端 Critical/High 0、Moderate 25、Low 8；运行 JAR 的 109 项 OSV 无命中；许可证列表保留待审条目；.local/round3-check-security.log |
| CodeGraph CLI | 修改前结构/影响查询与最终 sync 成功；.local/round3-codegraph-impact.log、round3-codegraph-sync-delivery.log；本轮未复跑 MCP 协议或声明 IDE 已加载 |

后端新增三项测试：六种排序及并列分页/范围，非法参数与 SQL 片段，1,205 条真实记录完整分页。真实浏览器新增一项三条记录的双向排序；另外四项使用明确合成 API 测试前端事件/指示器、选择、列设置和固定列。默认套件其余用例保留真实认证、CRUD、三分辨率布局、乱序及登录入口回归。

性能夹具使用真实组件、1,200 条内存样例，每页 API 上限仍为 100：

| 视口 | 主表 DOM 初始/末尾 | 挂载到首行可见 ms | 滚至末行 ms | 页面异常 |
|---|---|---|---|---|
| 1920×1080 | 11/12 | 324.7 | 36.2 | 0 |
| 1440×900 | 11/12 | 435.1 | 35.2 | 0 |
| 1366×768 | 11/12 | 230.7 | 50.0 | 0 |

原始观测在 .local/round3-table-observations.json。滚动高度 57,600px、可视高度 429px，三个视口均到达第 1,200 行。只统计主表，固定列副本不重复累计。挂载计时从依赖加载和初始化完成后开始；这些是单次本机开发构建观测，不是完整页面网络耗时、持续滚动 FPS、并发吞吐或生产 SLA。测试仅以小于 200 个主表 DOM 行防止整批渲染回归。

日志中保留了 Vben StorageManager 空前缀警告：源码来自 PreferenceManager 构造时创建的临时默认 cache；夹具在挂载组件前 await initPreferences({namespace})，初始化会先替换带前缀实例再读写偏好。没有屏蔽警告或据此宣称缓存专项完成；缓存恢复仍需后续单独验收。Node 颜色环境与原有 Mockito 动态 agent 诊断也未隐藏。

失败证据保留在独立工作区 table-contract-fourth.log、table-contract-fifth.log，成功候选在 table-contract-sixth.log；主整合成功日志独立保存。静态交付检查通过：13 个 Agent 源码哈希一致、3 个已执行迁移未变、锁文件未变、103 个 JSON 可解析、25 个交付文档链接存在、Git 候选中的禁止路径为 0；Python/Bash/测试服务器语法检查成功。哈希清单见 verification-summary.json，不提交原始日志或凭证。

2026-11-13 另行恢复停止的本地依赖、后端及前端进程，保留原数据卷与凭证；8080 健康检查 HTTP 200/UP，5888 HTTP 200。证据 .local/round3-runtime-health-20261113.json。这次只做重启及健康检查，没有重跑此前全套测试。

## 风险、未完成项与下一步

- 本轮关闭技术列表服务端排序和千行组件专项；没有宣布 P0-08 的全部业务场景、持续滚动性能或阶段 0 通过。批量命令未定义，不新增任意批量写操作。
- 后续继续同一页面的查询/分页/排序/滚动状态恢复、有上限缓存、完整错误/冲突与提交状态回归。
- 安全中低危处置、企业许可证、Git 首次提交/远端/CI、整套应用 Compose/Nginx、正式环境/NAS/RPO/RTO、CodeGraph 冷启动及 IDE/动态关系边界、负责人签署继续保留。
- 本轮不复跑先前 Worker 进程、备份恢复、生产登录冒烟专项；历史证据仍按实际执行日期引用。不进入正式一期业务。


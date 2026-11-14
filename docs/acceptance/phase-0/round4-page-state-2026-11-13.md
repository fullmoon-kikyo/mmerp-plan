# 第四轮：列表状态恢复与异常操作闭环

日期：2026-11-13。状态：本轮各检查项均有通过证据；阶段 0 尚未正式验收。

依据：总体方案 §13.5/13.6、UI 设计 §3.3/5.2/5.3、组件规范 §8.2/11，以及第三轮遗留的列表状态恢复和异常回归。

本轮仅处理技术验证页面。输入仍为当前用户的标题过滤、分页和排序；返回页面时重新请求后端，不缓存业务行、审计、选中项或未提交表单。保存的展示状态包括查询草稿、已执行查询、分页、排序和表格滚动位置。缓存仅在当前浏览器文档内存中，最多 10 项，命中提升 LRU；按用户与页面隔离，登录成功、登出和认证 Store 重置时清空。缓存 generation 拒绝旧组件在清空后的迟到写入；浏览器整页刷新从默认状态开始。

影响范围：新增纯缓存及测试、技术列表状态模块；修改技术页、ErpDataTable、认证接入、检查脚本及说明。无数据库、Flyway、公开 API、生成客户端或依赖版本变动。不启用整页 KeepAlive，隐藏页面卸载并使旧查询失效。

## 实施前验收

1. 离开再返回时恢复查询草稿、已执行查询、页码、每页条数及排序，重新请求并显示最新返回的行；列表总数变少导致页码过界时回到最后有效页。
2. 真实表格纵向/横向滚动位置可恢复；查询、排序和翻页回到滚动起点；刷新保留当前位置并按新几何范围裁剪。
3. LRU 超过 10 项逐出最久未用条目，读写副本隔离；clear 后旧 generation 无法重新写入。登出/换用户后无上次状态，不写 localStorage/sessionStorage。
4. 首次骨架、局部加载、无数据、无结果、错误重试、403 和过期请求保护符合现有页面规则。
5. 保存中重复点击/回车只提交一次，失败可重试；409 后禁止继续保存，明确关闭并刷新；离开页面后迟到响应不重启旧页面的加载。

## 效率与分工

保留只读源码基线及哈希。缓存 Agent 只维护通用缓存两文件，浏览器 Agent 只维护新增用例/夹具；主 Agent 拥有页面、表格、认证和整合。开发期各自跑定向用例；候选冻结后一次主工作区完整整合门禁，只有新改动或失败才复跑相关检查。不削减 AGENTS 要求的合并门禁，不把已有报告当作本轮执行。

## 实现结果

- 新增纯 TypeScript LRU 工厂和 11 项单元测试，读写克隆副本，generation 拒绝清空后的旧写入。技术页实例限制 10 项，只保存展示参数，不引入持久化或业务数据缓存。
- 技术页离开前保存普通值，返回重新查询；页码越界回退最后有效页。ErpDataTable 在 Vxe initRendered/dataRendered 完成数据/布局后恢复滚动，mounted/request guard 使卸载后的恢复失效。
- 新登录、登出开始、认证 Store 重置时清理快照；保存中禁用提交、关闭及 Escape。离开后迟到保存不继续刷新旧页或显示旧页成功提示。
- 新增 frontend/backend 分项入口，与 code 复用相同函数；新增 pnpm test:state 独立浏览器入口。原 code/all/e2e/security 覆盖及 High 阈值保持原规则。

## 实际验证与失败处理

| 命令/检查 | 实际结果 |
|---|---|
| bash scripts/check.sh code | 首次失败：Docker Hub 的 Ryuk 0.14.0 拉取长期无进度；未跳过集成测试，也未关闭 Ryuk。失败日志 .local/round4-check-code.log |
| 固定 Ryuk GHCR 镜像 + bash scripts/check.sh backend | exit 0；后端 19（凭证 1、架构 3、集成 15），0 失败/错误/跳过；.local/round4-check-backend.log。恢复方法见环境基线 |
| bash scripts/check.sh frontend | exit 0；运行时契约由后端覆盖，保存契约生成一致性、应用/表单类型、13+20+7=40 项测试和生产构建通过；.local/round4-check-frontend.log |
| 首次 bash scripts/check.sh e2e | 20 项通过、3 项测试导航失败；失败发生在进入离开页面之前，不是缓存结果错误；.local/round4-check-e2e.log |
| 只复验修正导航的 3 项 | exit 0；.local/round4-browser-navigation-final.log |
| 只运行新增迟到保存边界 1 项 | exit 0；验证 Escape、跨页完成保存、无额外 GET/成功 toast/弹窗；.local/round4-browser-late-save-final.log |
| bash scripts/check.sh table | exit 0；1,200 行组件夹具三分辨率均通过；.local/round4-check-table.log |
| bash scripts/check.sh security | exit 0，自动 High 阈值通过；前端 Critical/High 0、Moderate 25、Low 8；打包依赖 109 项 OSV 无命中，许可证继续待审；.local/round4-check-security.log |

热开发服务中，测试动态导入 Router 模块可能得到第二个实例，技术页没有真正离开；独立冷服务原用例通过不构成热服务证明。夹具改用实际应用启用的同文档 hash 导航，断言 URL/页面真正离开再返回，没有为了测试增加产品路由或改缓存行为。

修正仅涉及测试 helper 和 README，运行时接入文件保持审查哈希一致，因此不重复已通过且未受影响的 20 项。再新增一项迟到保存边界并单独运行。最后使用 Playwright --list 的当前 24 项注册清单，对照 20+3+1 的逐项成功标题核验完整覆盖；千行 3 项另验。本轮没有把首次 e2e 失败命令标为“单次全绿”，也没有根据 CodeGraph 结果跳过强制业务检查。组合证据在 .local/round4-browser-coverage.json。

测试场景使用合成 API 的 9 项覆盖页面生命周期与异常；其余 15 项保留真实后端 CRUD/认证/排序、桌面布局及受控表格/乱序回归。合成响应不代替后端权限或事务证明。此前 Worker 独立进程恢复、备份恢复、生产登录冒烟没有复跑，继续引用历史日期。

## 修改文件

新增：

- frontend/apps/web-naive/src/utils/page-state-cache.ts、page-state-cache.spec.ts。
- frontend/apps/web-naive/src/views/technical/list-state.ts。
- frontend/tests/e2e/page-state.spec.ts、tests/state/ 下 server.mjs、playwright.config.ts、README.md。
- docs/frontend/page-state-conventions.md、本验收记录。

修改：

- frontend/apps/web-naive/src/components/erp/ErpDataTable.vue、types.ts、views/technical/index.vue、store/auth.ts。
- frontend/package.json（只增加命令）、frontend/UPSTREAM.md、scripts/check.sh。
- README、阶段 0 清单/执行记录/验证摘要、兼容性矩阵、领域说明、Agent 流程、环境基线及依赖检查记录。

无删除。后端源码、V1～V3、OpenAPI/生成客户端、依赖版本和锁文件均不变。

## 交付核对

静态检查通过：保存的基线 1,118 文件哈希未变；当前 1,127 个可提交候选中本轮新增/修改 25 个，未删除；6 个 Agent 交付源码哈希一致，后端源码、迁移、API/生成客户端和依赖锁均未改变；103 个 JSON 可解析，38 个交付文档链接存在，Git 禁止路径为 0，本地凭证仍被忽略。Python/Bash/测试服务器语法通过。前端 5888 和后端 8080 健康端点均为 HTTP 200。

证据在 .local/round4-static-delivery.json、round4-changed-files.json，摘要与哈希在 verification-summary.json；不提交原始日志、索引或凭证。Git 仍无首次提交，文件清单不代表已创建提交或远端流水线。

## 边界与下一步

当前只支持完整页面登录/登出。保留的 loginExpired 无卸载重登录分支尚未接入/验收；以后启用时须更新页面 owner/key/generation 并清旧展示、重新查询，再补专门测试。正式多页面/车间切换也要显式定义作用域，不把本技术页验证泛化为全部业务页通过。

本轮不启用 KeepAlive、不改变 Vben 页签排列策略，最多 10 项的 LRU 是展示快照缓存。存储预初始化诊断警告保持原样，说明见第三轮记录。

安全中低危与许可证、Git/CI、整套应用 Compose/Nginx、正式环境/NAS/RPO/RTO、CodeGraph 冷启动/IDE边界和负责人签署仍未关闭。下一项优先推进同一技术切片的本地应用容器化与代理验证；不进入正式一期业务。


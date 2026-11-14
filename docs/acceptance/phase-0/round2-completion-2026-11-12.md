# 阶段 0 第二轮完整记录

开始：2026-11-09；额度中断后于 2026-11-12 接续完成本轮整合。仍处于阶段 0，未签署整体阶段验收，未进入一期业务开发。

## 完成行为

- Happy DOM 固定 21.0.4，独立资源/真实 Vue 搜索栏/安全默认值回归纳入常规门禁。
- Zod 固定 4.6.6，保留稳定 Vee 4，通过公开 TypedSchema 适配；移除 @vee-validate/zod、zod-defaults，锁文件无 Zod 3。保留旧发布包实测初始化语义，包括 number=0、显式 defaultValue 优先及转换前输入/转换后提交值。
- 在所有 schema 适配入口使用 Vue toRaw，解决 reactive/readonly/computed 配置导致登录页无法渲染的 _zod 只读属性错误。
- required 分支仅拆 Optional/Nullable/Default/Prefault；数组、元组、Readonly/NonOptional 保留本身约束。新增真实 form-field.vue、真实 Vee 的数组/错误标量回归。
- tsdown/css 0.22.14、devtools 8.2.1/inspect 11.4.1 配套验证；OpenAPI 生成器移入 TS 5.9.3 工具 workspace，业务保持 TS 6.0.3，生成内容一致。
- 移除应用入口残留的百度统计加载器，favicon 使用项目自有标识；新增浏览器和生产构建登录检查。

## Agent 与失败证据

Happy DOM、工具链、Zod 三个子 Agent 各在 .local/agent-workspaces 下独立源码快照实施候选；主 Agent 审查差异与保存哈希，逐项合并依赖清单后统一生成锁。后续只读复核使用另一个独立快照，没有并写核心文件或读取本地凭证。

2026-11-09 首次联合浏览器检查失败：plain props 单项测试不足以发现深代理 schema。独立补测先复现 5 项失败，再修复为 15 项通过；工件在额度中断前保存，2026-11-12 核对哈希后整合。

2026-11-12 独立复核发现数组 unwrap 问题；真实字段组件新增 3 项先失败、原 15 项通过，再收窄拆包并补容器语义检查，最终表单 20 项通过。未通过跳过测试、放宽断言、替换真实 Vee 或覆盖生产资源加载器来取得成功。

## 实际整合验证

| 命令/范围 | 最终结果 |
|---|---|
| bash scripts/check.sh code | exit 0；后端 16 项，0 失败/错误/跳过；前端基础 2、表单 20、资源/Naive DOM 7，共 29 项通过；应用及真实表单 tsc 类型检查、双段契约检查、构建通过 |
| bash scripts/check.sh e2e | exit 0；Chromium 10 项通过，真实认证/CRUD/权限/审计、三分辨率、三项乱序保护、登录空字段阻断、统计加载回归 |
| pnpm install --frozen-lockfile | exit 0；当前清单/锁可复验 |
| pnpm test:preview | exit 0；对当前最终生产前端构建验证登录渲染、空值错误、0 pageerror、0 已移除的统计请求；只使用本地5892端口，不代表正式部署验收 |
| bash scripts/check.sh security | exit 0；既有 High 阈值自动检查通过；后端 109 个运行依赖 OSV 无命中，许可证完成清单生成 |
| pnpm audit --json | exit 1；全部等级扫描有 Critical 0、High 0、Moderate 25、Low 8；中低危未被隐藏 |
| CodeGraph CLI | sync 成功，新 unwrapRequiredFieldRules 方法和调用方可查询；本轮未重跑独立 MCP，冷启动首次超时问题继续保留 |

原始日志与工件保存在忽略的 .local；当前摘要和证据 SHA256 见 [verification-summary.json](verification-summary.json)。旧日志保留各自的真实结果：Nov 9 的 22 Moderate/7 Low 与 Nov 12 的 25/8 属于不同日期的公告快照，不能混写为同一次扫描。

## 文件清单

| 新增 | 用途 |
|---|---|
| frontend/packages/@core/ui-kit/form-ui/src/zod-schema.ts | Vee TypedSchema、元数据、默认值及明确包装适配 |
| frontend/packages/@core/ui-kit/form-ui/__tests__/zod-schema.test.ts | 解析、路径、默认值、代理与类型回归 |
| frontend/packages/@core/ui-kit/form-ui/__tests__/zod-form.test.ts | 真实 Vee 与响应式初始化回归 |
| frontend/packages/@core/ui-kit/form-ui/__tests__/zod-field-component.test.ts | 真实 SFC 的数组与 nonoptional 回归 |
| frontend/vitest.form.config.ts、frontend/tsconfig.form-tests.json | 表单测试与实际类型断言入口 |
| frontend/vitest.dom.config.ts、frontend/tests/dom/erp-search-bar.spec.ts、frontend/tests/dom/sandbox-defaults.spec.ts | DOM、组件与资源默认安全行为 |
| frontend/tools/openapi-client/package.json、README.md | 固定生成器 TS5 工作区 |
| frontend/tests/smoke/production-entry.mjs | 最终构建本地登录冒烟 |
| docs/adr/ADR-025-frontend-validation-toolchain.md | 候选决策与边界，Proposed |
| docs/security/license-evidence-2026-11-09.md、frontend-findings-round2.json | 许可实物与剩余公告记录 |
| 本记录 | 第二轮完整交付 |

| 修改 | 用途 |
|---|---|
| frontend/packages/@core/ui-kit/form-ui/package.json | 移除两个旧消费者依赖 |
| frontend/packages/@core/ui-kit/form-ui/src/use-form-context.ts | 保留旧默认值的初始化 |
| frontend/packages/@core/ui-kit/form-ui/src/form-render/helper.ts、form-field.vue、form.vue | 适配调用、类型及规则选择 |
| frontend/apps/web-naive/src/views/_core/profile/password-setting.vue | required_error 的兼容写法，保留原消息条件 |
| frontend/packages/@core/base/shared/src/utils/__tests__/resources.test.ts | 惰性脚本 fixture 与显式资源事件，不改变生产加载器 |
| frontend/apps/web-naive/index.html、frontend/tests/e2e/technical.spec.ts | 移除统计，新增实际浏览器回归 |
| frontend/package.json、pnpm-workspace.yaml、pnpm-lock.yaml | 真实入口、Node工具要求、固定版本与锁 |
| scripts/check.sh、scripts/generate-api.ts | 加入表单/DOM门禁、从独立工具执行生成 |
| README.md、frontend/UPSTREAM.md | 实际命令与框架修改来源 |
| docs/architecture/compatibility-matrix.md、agent-development-workflow.md | 实际组合、Agent整合与已知边界 |
| docs/security/dependency-review.md | 当前扫描、用途与未完成项 |
| docs/acceptance/phase-0/acceptance-record.md、technical-validation-checklist.md、verification-summary.json | 当前状态与证据 |

本轮无删除源码文件。依赖移除不等同于删除 Flyway 或业务历史。Git 尚无首次提交/远端，因此清单不是某个已提交 Git diff；本机凭证、工件、Agent快照和索引均不提交。

## 数据库/API 与未完成项

本轮没有新迁移、数据库字段或公开 HTTP 契约变化；V1～V3、保存的 OpenAPI 与生成客户端内容保持既有契约。所有数据与账号仍仅为技术样例。

阶段 0 继续保留：25 Moderate/8 Low 的处置评估、企业许可证与开发工具再分发审查、CI与正式环境/NAS/RPO/RTO待定、表格性能/排序/多页签/完整页面状态、整套容器与代理部署、CodeGraph冷启动/实际IDE加载等专项，以及负责人签署。Worker进程崩溃恢复与备份恢复保留Nov 8历史证据，本轮未重复执行。

下一步按阶段 0 清单继续关闭这些事项；不能将本轮功能与自动检查通过当作整个 ERP/MES 或阶段 0 已验收。

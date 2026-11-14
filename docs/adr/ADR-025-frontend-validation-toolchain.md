# ADR-025：前端校验与工具链兼容候选

- 状态：Proposed（阶段 0 候选实现；整体验收与版本冻结未签署）。
- 日期：2026-11-09。
- 范围：前端内部校验适配、开发/测试工具。V3.3 的 Vue、Vben web-naive、Naive UI、TypeScript 业务应用与后端架构保持既定选择，不新增业务字段、状态或口径。

## 背景

上一轮仍有 Zod 3 的一条 High、Happy DOM 20 的两条 High，以及生成器/TypeScript、构建器/vue-tsc、devtools/Vite 三类 peer 冲突。仅放宽 peer 或全局覆盖 Zod 大版本不能证明兼容，也不能据此关闭阶段 0。

## 候选决策

1. Zod 固定 4.6.6，保留稳定 Vee Validate 4。通过其公开 TypedSchema 接口提供有限适配，移除依赖 Zod 3 的 @vee-validate/zod 与 zod-defaults。Vben 表单的公开使用方式、规则与用户交互保持既有语义。
2. 依据旧发布包的实际执行结果保留初始化行为：例如 number=0、string=''、显式 defaultValue 优先、初始化取转换前输入而提交取解析后输出。旧注释所称 number=null 不作为行为基线。覆盖异步错误、嵌套/数组路径、union、条件必填和真实 Vee 表单运行；提交类型另用实际 tsc 验证。
3. Happy DOM 21.0.4 候选先通过 DOM 专项；保持 CSS/iframe 的安全默认值。脚本加载测试使用非可执行 fixture 和显式资源事件，不通过开启外网或改变生产加载器来迎合模拟器。
4. tsdown/@tsdown/css 采用 0.22.14 配套补丁；devtools 8.2.1 配 inspect 11.4.1。验证实际安装、stub、构建和 devtools 入口，不静默忽略 peer。
5. OpenAPI 生成器仍为 7.10.1，移至独立 @mmerp/openapi-client workspace，使用受支持 TypeScript 5.9.3；业务应用保留 TypeScript 6.0.3。生成脚本从工具包执行，当前 schema.ts 应保持一致，不手工修改生成内容。

## 备选与理由

- 全局将 Zod 3 覆盖为 4：拒绝，会留下不兼容 resolver/defaults 依赖。
- 同时升级 Vee Validate 5：当前官方 dist-tag 的稳定版仍为 4.15.1，5 只有 beta 候选；不为解决一个依赖引入额外预发布迁移。
- 移除 Vben 表单能力或替换正式 UI 框架：不采用，超出需求且改变已选技术栈。
- 允许任意 peer 版本：不采用；隔离工具的 TypeScript 版本与采用上游配套补丁更容易验证。

## 影响与边界

适配代码只覆盖现有 Vben 表单使用和已列测试语义，不宣称支持所有未来 Zod 插件或未知 schema。后续新增表单规则应补对应测试。独立候选的成功不能代替主工作区整合验证；全部依赖清单逐项合并，锁文件统一由 pnpm 生成。

没有数据库迁移或公开 API 内容变化。移除应用入口残留的第三方统计脚本是模板清理，另以实际浏览器用例验证。许可证实物、剩余中低危告警、正式环境/CI 和阶段负责人签署继续独立记录。

## 验证与后续

各 Agent 的独立候选结果保留在忽略的 .local；主工作区整合结果写入阶段 0 第二轮记录和 verification-summary.json。只有实际执行成功的项才能标为通过；本 ADR 的 Proposed 不构成版本冻结或项目负责人签署。

## 2026-11-12 联合运行回归补充

Vue 的 reactive/readonly/computed 配置可能深度代理 Zod 4 schema，其不可配置的 _zod 属性不满足深代理返回值约束；在校验和元数据适配入口使用 Vue 公开 toRaw 还原 schema，保留用户规则和值的校验语义。原 plain props 测试不足，需覆盖真实响应式配置及浏览器登录。

Zod 4 的数组 unwrap 返回元素规则，不能对任意 required schema 调用。字段规则仅拆明确的可选、可空和默认值包装，数组及其他容器的约束必须保留，并以真实 form-field.vue 与真实 Vee 运行时验证合法数组、空数组和错误标量。

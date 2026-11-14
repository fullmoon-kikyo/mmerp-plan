# 前端来源与范围

- 来源：https://github.com/vbenjs/vue-vben-admin；tag v5.7.0；commit `63a38dce49ba109f61607994e21ba921d8e970e9`。
- 保留上游 LICENSE 和 web-naive 依赖的 internal/packages/scripts 工作区，仅保留 web-naive 应用。
- 工具链：模板固定 pnpm 10.33.4，Node 本机 24.21.0；本项目根目录的 pnpm 12.18.0 不是前端实际使用版本。
- 正式业务 UI 仅为 Naive UI。catalog 中其他 UI 的版本条目不构成启用。
- 移除演示菜单、默认密码、演示通知和外部 Mock API。新页面仅用于阶段 0。
- 首次生成锁文件后安装使用 frozen-lockfile。实际验证状态见阶段 0 记录。
- 本项目额外改动公共框架：登录按钮 aria-label 与当前语言一致；在既有 Lucide 导出中增加 Pencil；适配 Vue 3.5.42 的 defineModel，显式布尔类型并以工厂生成对象/数组默认值。移除模板自动安装的本项目 hook，并禁用 lefthook 构建脚本。
- 安全候选通过 catalog/overrides 固定；具体版本、回归结果和尚未关闭的告警与 peer 声明见 [依赖检查记录](../docs/security/dependency-review.md)。

- 第二轮候选：Zod 4.6.6 + 稳定 Vee 4 的公开 TypedSchema 适配，移除两条 Zod 3 消费依赖；默认值按旧发布包实测行为保留，新增回归与实际 tsc 类型断言。
- Happy DOM 21.0.4 的资源测试只更改 fixture，显式派发完成事件，生产加载器不改；DOM 测试纳入常规门禁。
- OpenAPI 工具独立 TS 5 工作区，业务 TS 6 保留；tsdown/css 与可选 devtools 使用已验证配套版本。
- 移除 index.html 上游百度统计脚本，favicon 使用本项目 mes-mark.svg；上游许可证及来源记录保留。

- 2026-11-12 联合运行补修：Zod 适配入口用 Vue toRaw 解深代理；required 字段仅拆 Optional/Nullable/Default/Prefault，保留数组、元组、Readonly/NonOptional 语义。新增真实 form-field.vue 与真实 Vee 回归，保留先失败后修复证据。

- 第三轮沿用已锁定 Vxe 版本；项目 ErpDataTable 使用公开 remote sort、virtualYConfig、cellConfig.height、setSort/clearSort 与 clearCheckboxRow 接口。页面负责 API 请求、排序白名单映射和稳定 tableId，公共组件不直接查询业务数据。性能夹具只在专用本地测试服务器提供，不加入正式应用路由或构建入口。

- 第四轮仅新增项目内存展示快照与认证清理接入，不修改 Vben/Vxe 源码、不启用整页 KeepAlive。表格通过公开 initRendered/dataRendered 就绪事件恢复滚动，页面继续重新查询后端；详见 [状态约定](../docs/frontend/page-state-conventions.md)。

# 表格专项验证

在 `frontend` 目录运行，先按仓库 README 安装锁定依赖并初始化本地前端环境。

```bash
pnpm exec playwright test --config tests/performance/playwright.config.ts
pnpm exec playwright test --config tests/performance/table-contract.config.ts
```

第一个命令启动独立测试服务器（127.0.0.1:5897），通过真实应用 Vite 配置、组件适配器和 `ErpDataTable` 加载 1,200 行内存样例，检查三个桌面分辨率下的 DOM 窗口数量和滚动末行。样例入口只由测试服务器 middleware 提供，正式应用路由及构建入口不导入该夹具；不写数据库，不改变 API 每页 100 条上限。

每个用例在 `frontend/test-results/table-performance/` 下保存 `virtual-table-observation.json`，记录初始/末尾主表 DOM 行数、挂载后首行可见耗时、滚动末行耗时及滚动区域尺寸。只统计主表，不重复累计左右固定列的 DOM 副本。耗时是本机开发构建的单次浏览器观测，挂载计时从加载依赖和初始化完成后开始；不代表生产网络延迟、FPS、并发吞吐或企业 SLA。小于 200 个主表 DOM 行的断言用于捕获一次性渲染 1,200 行的回归，给虚拟滚动预渲染留出余量。

第二个命令在 127.0.0.1:5898 启动独立真实应用，运行 `tests/e2e/table-contract.spec.ts` 的受控浏览器响应测试。登录、用户和列表 API 均返回明确的合成样例，不读取本地密码、不发起真实业务写入；不能据此声称后端权限/车间隔离或 SQL 排序已通过。该测试文件也由默认 E2E 套件运行。真实后端排序需由后端集成测试及相应真实 E2E 单独验证。

两个测试服务器分别使用 `node_modules/.vite-table-performance` 与 `.vite-table-contract` 缓存，避免影响常规开发服务器的优化依赖。测试服务器随 Playwright 正常结束关闭；进程异常退出时先检查自己的测试端口和进程，不终止其他项目服务。

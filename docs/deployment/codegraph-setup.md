# P0-01A：CodeGraph 本地开发与 AI 辅助

候选：`@colbymchenry/codegraph` **1.1.1**。已完成本项目索引、CLI 查询、独立 MCP 握手/查询和文件增改移动删除监听验证；IDE 客户端加载与动态关系专项见阶段 0 实际验收记录。

## 项目接入

本机已有 CLI。新环境可按明确版本安装 `npm install -g @colbymchenry/codegraph@1.1.1`，该安装命令尚未在本项目重新执行。不要使用 latest 或自动升级。

项目提供 `.codex/config.toml` 和 `.gemini/settings.json`，从仓库根目录启动客户端。相对脚本路径基于客户端启动工作目录；从其他目录启动时应使用脚本绝对路径。不修改用户全局配置，不运行 `codegraph install --yes`。

Codex 的项目 MCP 配置仅在客户端信任项目后加载，配置变化后需重启客户端。当前会话工具是否加载须单独确认，不能把文件存在视为接入成功。

```bash
bash scripts/codegraph.sh version
# 前后端技术骨架具备后初始化本项目，不索引父目录：
bash scripts/codegraph.sh init
bash scripts/codegraph.sh status --json
bash scripts/codegraph.sh explore '具体类名、函数名或文件名'
bash scripts/codegraph.sh impact '具体符号'
bash scripts/codegraph.sh sync
# MCP 由客户端启动；手动启动仅用于诊断：
bash scripts/codegraph.sh mcp
# 独立协议与监听验证（临时 probe 文件最终清理，不改全局配置）：
python3 scripts/verify-codegraph.py
```

启动脚本核对版本，始终设置 `DO_NOT_TRACK=1`、`CODEGRAPH_TELEMETRY=0`、`CODEGRAPH_NO_UPDATE_CHECK=1`、`CODEGRAPH_NO_DOWNLOAD=1`。缺少 CLI 或版本不符时明确失败，不隐式联网安装。

## 索引与数据边界

- 新项目索引根为本仓库。旧项目单独查询、明确来源，不将旧实现视为新系统规则。
- `.codegraph/`、依赖、构建、缓存、日志、密钥环境文件、数据库导出、业务附件加入忽略规则。
- 本地索引不提交、不复制到其他操作系统。Windows/WSL 分别建立索引。
- 文档仍按 README/AGENTS/docs 阅读；代码图谱不代替领域资料和业务确认。
- 保存修改后核对同步状态；分支切换、离线修改、查询过期时执行 sync，必要时重建 index。
- MCP 不可用、符号缺失或动态关系无法解析时，使用 rg、源码、OpenAPI 和数据库资料核对；不能用图谱缩减强制测试门禁。

## 分阶段验收

1. 准备：版本、启动器、项目配置、忽略规则、规则优先级和网络配置。
2. 骨架：实际 Java 方法/调用/Spring 路由、TS 导入、Vue 引用，与源码逐项对照。
3. P0-15：增改移动删除、自动同步/重连补齐、已知调用方影响分析、不可用回退。
4. 单列识别边界：动态注入、反射、MyBatis 动态 SQL、跨 HTTP、生成客户端；未识别如实记录。

记录全量索引耗时、资源及交互效果，不引用外部性能宣传作为项目承诺。初期无 CodeGraph CI 作业或生产依赖。

首次初始化实测 885 文件、6913 节点、16273 边，约 5.2 秒；具体规模随代码变化。验证脚本使用随机符号名，避免脚本自身的匹配文本干扰删除检查。当前会话的独立协议测试成功不代表 IDE 已重载配置。

## 参考

- [CodeGraph 官方说明](https://github.com/colbymchenry/codegraph)
- [遥测与关闭方式](https://github.com/colbymchenry/codegraph/blob/main/TELEMETRY.md)
- [OpenAI 官方 MCP 配置](https://developers.openai.com/codex/mcp/)

官方 main 文档可能高于本机版本，具体可用参数以 1.1.1 的实际命令为准。

## 2026-11-09 重启复验

保留昨日索引后重新启动，日志显示自动补齐 43 个变更文件，新增加的 Worker 测试方法可通过 CLI 查询。首次独立 MCP 验证在握手/工具发现成功后，源码查询超过验证器 30 秒期限；状态与 CLI 正常，重新启动独立协议验证后 Java/Vue 查询和四类文件监听均通过。冷启动首次查询超时原因尚未确认，不将重试成功当作该问题已修复。客户端实际加载仍需 IDE 信任与重启后确认；不可用时按既有规则回退 rg/源码。

## 阶段收尾与后续工具项

按当前开发计划复用已记录的基础 CLI/独立 MCP、监听/服务重启补齐和回退证据；样例直接调用/Spring 路由对照在集中收尾时复核。IDE 个体信任/重连、冷启动原因与动态关系识别改善按实际使用跟进，不要求所有客户端或动态路径都解析完善后才能开发业务。图谱结果仍须核对源码与契约，验证频率统一遵守 AGENTS 9.3，不增加另一套门禁规则。

第十轮使用 `python3 scripts/verify-p0-graph.py` 完成 9 条 Spring 路由与源码/OpenAPI、Controller.create→Service.create 对照及缺路由拒绝；仅代表 CLI 和直接注解/调用样例，不扩展为动态 DI、SQL、反射或跨 HTTP 已解析。原 MCP/监听证据复用，不重跑整个 MCP 生命周期。

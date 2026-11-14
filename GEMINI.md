# GEMINI.md

本仓库的核心工程规则统一维护在根目录 `AGENTS.md`。

开始任务前必须先完整阅读 `AGENTS.md`，并按任务范围阅读总体方案 V3.3、领域文档、数据库迁移、API 契约、验收用例和 UI 规范。

本文件不重复维护技术架构和业务规则，避免与 `AGENTS.md` 不一致。若 Gemini 的工具使用方式需要额外说明，只能在本文件增加工具操作补充，不得覆盖 `AGENTS.md` 的项目规则。

## CodeGraph 操作入口

从仓库根目录启动 Gemini，项目 MCP 配置位于 `.gemini/settings.json`，统一调用 `bash scripts/codegraph.sh mcp`。CLI 可使用 `bash scripts/codegraph.sh explore '具体符号或文件'`。版本、索引和能力边界见 `docs/deployment/codegraph-setup.md`；使用规范以 `AGENTS.md` 10.2 为准。

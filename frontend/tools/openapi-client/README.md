# OpenAPI 客户端生成工具

本工作区固定 openapi-typescript 7.10.1 及其支持的 TypeScript 5.9.3。业务应用继续使用根工作区的 TypeScript 6，不改变业务类型检查基线。

在仓库根目录使用统一入口：

```bash
node scripts/generate-api.ts
node scripts/generate-api.ts --check
```

生成脚本通过 pnpm 的 workspace filter 调用本包工具。输入仍为 docs/api/openapi.json，输出仍为前端 generated/schema.ts。禁止手工修改生成文件；后端运行时契约与保存契约的检查保持原有测试负责。

这里的 TypeScript 5 只供生成器运行，不用于编译业务应用，也不在浏览器中运行。

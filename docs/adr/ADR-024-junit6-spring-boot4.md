# ADR-024：Spring Boot 4 测试基线调整为 JUnit 6

- 状态：Accepted。
- 日期：2026-11-08。
- 批准依据：项目负责人在本次会话明确答复“批准调整为 JUnit 6，并更新规则和 ADR”。

## 背景与证据

原 AGENTS/V3.3 要求 JUnit 5。实际使用 Java 25、Spring Boot 4.0.9、JUnit 5.14.0 执行 `backend/./mvnw -B -ntp clean verify`，编译和两项 ArchUnit 测试成功，但 SpringExtension 初始化集成测试时发生 NoSuchMethodError：ExtensionContext.Store.computeIfAbsent(Object, Function, Class)。集成测试未运行，首次构建失败。

Boot 4.0.9 BOM 实际管理 junit-jupiter 6.0.3、Testcontainers 2.0.5。不能将候选版本清单当作已验证兼容。

## 决策

统一后端测试基线为 JUnit 6，由 Spring Boot 4.0.9 BOM 管理完整补丁版本。移除 JUnit 5 覆盖，继续使用真实 SpringBootTest、Testcontainers 和 ArchUnit，重跑完整验证。不跳过失败测试。

## 候选方案与理由

1. 保留 JUnit 5，手动启动 Spring 应用测试：可避开 SpringExtension，但需独立维护测试上下文生命周期。
2. 采用 JUnit 6：选用，与 Boot 官方依赖管理一致，保留标准集成测试生命周期。
3. 降级 Boot：不采用，改变范围更大且与已选 Boot 4 基线不符。

## 影响与风险

同步更新 AGENTS、总体方案、阶段清单和版本矩阵。旧指南保持原文归档，其历史测试结果不变。JUnit 扩展及 ArchUnit/Testcontainers 兼容性仍由实际重跑确认。本决策不改变数据库/API 或业务规则。

## 实际验证

采用 JUnit 6.0.3 后执行 `cd backend && ./mvnw -B -ntp clean verify` 成功：16 项测试，0 失败、0 错误、0 跳过，含 3 项 ArchUnit、12 项真实数据库/应用集成测试及 1 项凭证脱敏测试。兼容性证据见阶段 0 执行记录；整体安全门禁与正式验收另行判定。

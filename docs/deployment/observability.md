# 阶段 0 基础运维观测

技术样例使用已有 Spring Boot Actuator/Micrometer。PostgreSQL 为业务事实来源，Valkey 为会话/缓存；健康与指标不能代替业务对账。正式告警阈值随目标容量和业务启用确定。

## 健康与日志

本机容器入口 `/healthz` 表示网关存活，`/readyz` 聚合应用与依赖就绪；应用 `/actuator/health/liveness`、`/actuator/health/readiness` 对应存活/就绪。请求响应 X-Request-Id 与结构化日志 requestId 关联；错误迁移/依赖故障已有实际失败与恢复证据。

## 数据库连接池

物理数据源仍为一个 HikariDataSource，由 FlexDataSource 统一提供给 Mapper/JDBC。Actuator 的 metrics 已加入内部暴露清单；业务 OpenAPI 不变，不增加独立业务监控 Controller。Nginx 继续不转发 /actuator，app 容器不发布端口；本地开发进程仅回环监听。

在本地开发应用已运行时可查询：

```bash
curl --fail http://127.0.0.1:8080/actuator/metrics/hikaricp.connections.active
curl --fail http://127.0.0.1:8080/actuator/metrics/hikaricp.connections.idle
curl --fail http://127.0.0.1:8080/actuator/metrics/hikaricp.connections.pending
curl --fail http://127.0.0.1:8080/actuator/metrics/hikaricp.connections.max
```

指标按 `pool` 标签区分，池名由 Hikari 实际生成，不固定写 HikariPool-1；可按响应 availableTags 查询。active 为借出连接，idle 为可借出连接，pending 为等待者，max 为配置容量；usage/acquire 为归还后的使用和获取耗时。当前 maximum-pool-size=8、connection-timeout=5000ms 是技术样例配置，不是生产调优结论。

Hikari 统计有采样延迟，不能要求借出后同一时刻立刻读到新值。集成测试在 3 秒内等待对应指标变化，验证正常归还、事务异常释放、占满八条连接、等待者出现、归还一条后等待请求完成及最终 active/pending 归零。

容器运行时可通过现有 JRE 探针验证内部 metrics 路由可达：

```bash
docker compose -p mmerp-stack -f deploy/stack/compose.yaml exec -T app java -cp /app HttpProbe http://127.0.0.1:8080/actuator/metrics/hikaricp.connections.active
```

该命令仅返回状态；指标实际数值由集成测试真实 HTTP 响应和池操作验证。不要在技术样例上为了演示告警而耗尽共享本地/正式数据库，饱和夹具仅运行于 Testcontainers。

## 复验入口与边界

```bash
bash scripts/check.sh backend
```

后端 23 项包括两项池指标回归与会话实际过期验证。标准页三分辨率检查使用 `MMERP_REVIEW_OUTPUT_DIR=.local/phase0-review node frontend/tests/smoke/phase0-review.mjs`；CodeGraph 路由/源码/OpenAPI 对照用 `python3 scripts/verify-p0-graph.py`。这些是本地工程观测和样例验证，不代替正式告警平台、容量测试、企业 NAS 或 RPO/RTO 验收。

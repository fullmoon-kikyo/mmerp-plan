# 阶段 0 独立 Worker

与主应用同一构建产物、独立 JVM，使用 PostgreSQL 技术任务表。仅执行 technical echo，不实现 MRP/APS。

在仓库根目录另开终端，加载忽略的本地配置后运行：

```bash
set -a
source .local/runtime.env
set +a
java -Dmes.worker=true -jar backend/target/mes-0.0.1-SNAPSHOT.jar --debug=false
```

mes.worker 启用 worker profile 并禁用 Web 服务。任务领取使用短事务和 SKIP LOCKED；计算在事务外，心跳维护 5 秒租约；超时后带退避重试，最多 3 次。每次领取生成独立 lease token，旧 Worker 不能提交新租约的结果。实际业务任务应在相应模块建立经确认的输入、算法和结果契约。

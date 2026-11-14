# 本地技术验证环境

完整容器环境与 HTTPS 入口见 [本机容器说明](../docs/deployment/container-stack.md)。旧的下列开发模式继续保留，两套环境使用独立数据卷和随机凭证。

无需源码仓库的本机离线验证交付见 [离线镜像包与启动预检](../docs/deployment/offline-bundle.md)。构建机导出固定镜像包，目标机仅需预装 Python/Docker/Compose/OpenSSL；正式目标环境仍需对应验收。

仅本机 local/test 使用，正式服务器、NAS 和 RPO/RTO 待定，不作为生产部署模板。

```bash
bash scripts/local.sh init
bash scripts/local.sh infra
cd backend
./mvnw clean verify
cd ..
bash scripts/local.sh backend
# 另一个终端：
bash scripts/local.sh frontend
```

init 生成 `.local/runtime.env`，文件权限 0600、Git 忽略，重复执行不覆盖凭证。技术账号 validator、reader、other-workshop 共用本地注入密码，可在本机文件中获取，不复制到日志或提交。

依赖端口仅绑定 127.0.0.1:15432/16379；后端默认 127.0.0.1:8080，前端 127.0.0.1:5888。停止服务使用 local.sh stop，保留卷；不提供隐式清库命令。

数据库采用 PostgreSQL 18 对应卷路径，镜像固定 tag 和实际拉取 digest。Testcontainers 使用独立容器，不依赖本地持久化数据库。

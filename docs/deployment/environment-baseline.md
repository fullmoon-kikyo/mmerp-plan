# P0-01 开发与部署环境基线

检查日期：2026-11-08（Asia/Shanghai）。本表记录实际本机检查，不代表生产选型已冻结。

| 项目 | 实际结果 |
|---|---|
| 开发系统 | Ubuntu 24.04.4 LTS，WSL2 |
| 内核/架构 | 6.18.54.1-microsoft-standard-WSL2，Linux x86_64 / amd64 |
| Java | Ubuntu OpenJDK 25.0.4.1+1-1-24.04.4-Ubuntu |
| Maven | 3.9.16；项目 Wrapper 尚需验证 |
| Node.js / npm | 24.21.0 / 12.2.2 |
| pnpm | 根目录 12.18.0；Vben 工作区按 packageManager 实际采用 10.33.4，安装/类型/测试/构建通过 |
| Git | 2.43.0；本项目建立独立 main 仓库，尚未提交或配置远端 |
| Docker Engine | 29.1.3，daemon 可访问，linux x86_64 |
| Docker Compose | 2.40.3+ds1-0ubuntu1~24.04.1 |
| CodeGraph | @colbymchenry/codegraph 1.1.1，npm 安装来源，本地 Linux x64 bundle |
| Maven Central | 候选 Boot 4.0.9、Flex Boot 4 1.11.8、Sa-Token Boot 4 1.46.0 POM 实际 HTTP 200 |
| npm registry | pnpm 12.18.0 元数据 HTTP 200 |
| GitHub | Vben v5.7.0 tag 可读取；API 请求一次超时，Git transport 可访问 |

## 负责人确认的待定项

项目负责人在本次会话统一答复“待定”：

- Git 托管与 CI 执行平台；不擅自配置远端或向外发布。
- 测试/生产 Linux 发行版、CPU 架构和资源。
- 部署网络现已按 AGENTS 确认：国企内网，外网不可访问；本机镜像离线包已验证；正式目标机基础工具、内网制品获取及环境适配待落实。
- NAS/受控文件存储及权限方案。
- RPO、RTO、备份保留周期和维护窗口。

上述项按目标环境试运行/正式发布及相应业务启用节点落实；当前工程依照本地明确范围推进，集中验收记录跟进职责。不能以 WSL2 本机结果代替生产验证。

## 配置隔离约定

local/test/production 配置分离。真实凭证从环境变量或受控密钥系统注入；提交示例仅包含占位符。阶段 0 不连接真实生产数据库或业务文件存储。

## 已执行检查

```bash
uname -srm
cat /etc/os-release
java -version
mvn --version
node --version
npm --version
pnpm --version
git --version
docker --version
docker compose version
docker info --format '{{.ServerVersion}} {{.OSType}} {{.Architecture}}'
```

端点可访问性不等于依赖已编译或运行兼容。实际构建、数据库镜像和客户端接入结果单独记录。

## 本地数据与连接补充

PostgreSQL 实际查询：server_encoding=UTF8、TimeZone=Asia/Shanghai、datcollate/datctype=en_US.utf8。Compose 数据库和 Valkey 镜像已拉取并记录 digest；依赖服务健康，后端本地 JAR 与前端开发服务可运行。更详细验证见阶段 0 执行记录。

## 2026-11-13：测试镜像拉取恢复

完整检查首次因 Docker Hub 的 Ryuk 拉取长期无进度而失败，未修改测试或禁用清理。Ryuk 官方已提供 [GHCR 发布](https://github.com/testcontainers/moby-ryuk/pull/200)；本机实际执行以下命令，使用同一 0.14.0 与固定 digest 恢复后端 19 项测试：

```bash
docker pull ghcr.io/testcontainers/ryuk:0.14.0
TESTCONTAINERS_RYUK_CONTAINER_IMAGE=ghcr.io/testcontainers/ryuk:0.14.0@sha256:7c1a8a9a47c780ed0f983770a662f80deb115d95cce3e2daa3d12115b8cd28f0 bash scripts/check.sh backend
```

这是本次进程的镜像选择，不写全局 Testcontainers 配置，不关闭 Ryuk，也不替换 PostgreSQL/Valkey 测试。核对本机 Docker Hub/GHCR 的 RepoDigests 与镜像 ID 一致，默认 testcontainers/ryuk:0.14.0 标签现已可用；没有覆盖其他既有镜像。证据：.local/round4-ryuk-ghcr.log、round4-ryuk-cache.json、round4-check-backend.log。依赖版本及生产镜像不变。

## 2026-11-14：容器切片复核

本机实际 Java 已为 Ubuntu OpenJDK 25.0.5.0.3+1-1-24.04.1，javac 25.0.5.0.3；这是当前环境读数，未改动 Java 25 技术系列。真实容器 JRE 为 Temurin 25.0.5+8-LTS，Nginx 1.30.6-alpine3.24，两者固定 tag 与 digest。Docker 29.1.3、Compose 2.40.3。buildx 0.30.1 从校验过 SHA 的 Ubuntu 固定包提取至项目私有目录，仅对子进程设置 Docker 配置，不修改系统安装或全局配置。具体来源、哈希和命令见 [容器说明](container-stack.md)。四服务仅网关回环端口 18080/18443 对本机开放；不替代正式环境基线。

## 2026-11-14：部署网络范围更新

来源：[AGENTS.md](../../AGENTS.md) 项目目标后的现行重要说明。目标系统部署在国企内网，外部网络不可访问；不按互联网暴露系统标准反复论证安全性。后续工程优先落实离线交付、版本与产物一致性、环境适配及功能验收。已完成的扫描作为历史记录保留，后续按实际变更范围处理；权限、审计、凭证隔离和既有必要检查仍遵守 AGENTS。

此确认解决网络场景；正式服务器发行版/架构、内网制品获取方式、CI、NAS、RPO/RTO 仍未确定。当前本机可联网的开发检查结果不代表目标内网能够自行下载依赖；第九轮已完成不含源机秘密的离线镜像/配置包与启动预检本机验证，正式目标环境仍待落实。

本次计划对齐不改变已测平台或工具版本。当前收尾顺序及后续事项分类见 [开发计划 C0-01～04](../architecture/development-plan.md)，不因正式 CI/NAS 尚待确认而重复已通过的本地验证。

## 2026-11-14：本机离线交付验证

已预装 Python 3.12.3、OpenSSL 3.0.13、Docker 29.1.3、Compose 2.40.3。最终包复制至仓库外临时工作目录，仅提供 python3/docker/openssl 的 PATH；目标无需 Java、Node、Git 或 buildx，使用独立项目、卷、现场秘密与证书。导入后 HTTPS 19443、登录/新增/查询/审计及 down/up 记录/会话持久化通过；开发机 Playwright 驱动浏览器，实际页面外部来源请求 0。

应用/数据网络为 internal，Nginx 另接端口发布网络；Docker 29 的内部网络本身不发布宿主端口，不能只看容器健康。宿主没有全局断网，已有底层镜像层；先移除交付引用再从包导入验证，不冒充全新主机安装。包和目标运行说明见 [离线交付](offline-bundle.md)。正式目标机 OS/架构及基础工具的离线供应仍未确认，本机结果不替代正式试运行。

## 2026-11-14：源码基线与评审准备

已按负责人给定地址配置本仓库 origin 为 git@github.com:fullmoon-kikyo/mmerp-plan.git，远端 main 可达且原有 MIT LICENSE 历史已保留；沿用既有同账号 GitHub 隐私邮箱，仅设置仓库局部身份。本地源码基线 `fec1729fbdd70e00cce46e2cd838c0fccd99af14`（首次 `4980d7c`），未推送；构建/候选包记录提交与工作区状态。正式内网 CI、目标服务器、NAS、RPO/RTO 仍按既定节点确认，阶段验收尚未签署。

## 2026-11-14：GitHub 同步后状态

按负责人“提交 github”指令，main 的三个开发提交已推送，远端与本地 3e514a8 核对一致。此前各轮“未推送”描述保留当时事实；当前托管平台已确认，内网 CI/正式服务器等仍按既定节点跟进。此处为推送时状态；负责人随后回复“P0通过，登录名按建议”，现已登记本地验收通过并进入 S1-01，未新增 P0 工程专项。

# 阶段 0 离线交付与启动预检

适用范围：本机验证的 Linux amd64 四服务技术样例。业务 API 和数据库不变，前端图标本地化后导出已验证镜像；不是正式 system 模块或生产部署验收。实施记录见 [第九轮验收](../acceptance/phase-0/round9-offline-delivery-2026-11-14.md)。

## 构建机导出

先按 [容器说明](container-stack.md) 完成构建。导出不执行构建或下载；来源、构建上下文、镜像与已验证产物指纹必须一致，否则先修复来源并重新构建。

```bash
# 仓库根目录，使用尚不存在的输出目录
python3 scripts/offline.py export \
  --output .local/offline-deliveries/stage0-20261114-offline \
  --project mmerp-offline-round9-delivery
```

默认 HTTP 19080、HTTPS 19443，可在导出时指定 `--http-port`、`--https-port`；不能复用开发项目名。交付目录只包含 run.py、compose.json、nginx.conf、valkey-start.sh、frontend.LICENSE、icons-NOTICE.md、README.md、images.tar 和 bundle.json。镜像归档含 PostgreSQL、Valkey、app、gateway 四个固定引用；不导出数据库卷、源机秘密、证书、附件、Git 或 node_modules。

bundle.json 保存平台、四镜像的来源 ID/运行指纹、来源 manifest/JAR/输入哈希及每个交付文件的 SHA256。导出输出另给 bundle.json 的 SHA256，接收方先与交付记录核对。第十轮已建立本地源码基线；新包记录实际 Git 提交及工作区状态，旧包的 git_commit=null 保持原始事实。Docker 保存/导入可能改变 OCI index ID，所以目标端校验实际平台、运行配置和 RootFS 层指纹，不把索引 ID 改变误判为内容改变。

目录原样复制至目标机可写工作目录，保留文件名，不要求复制到源码仓库。重新导出使用新目录；不覆盖既有交付包。

## 内网目标机运行

目标机须预先安装 Python 3、Docker Engine、Docker Compose v2、OpenSSL，并可访问本机 Docker socket。实际本机验证：Python 3.12.3、Docker 29.1.3、Compose 2.40.3、OpenSSL 3.0.13；Docker 服务端为 Linux amd64。其他版本/平台未据此宣布兼容，预检会拒绝 arm64 或缺少必要 Compose 参数的工具。

```bash
# 进入复制后的交付目录，无需 Git、Java、Node、pnpm、Maven 或 buildx
python3 run.py verify
python3 run.py init
python3 run.py load
python3 run.py preflight
python3 run.py up
python3 run.py status
```

verify 检查文件 SHA 与完整清单；init 在现场生成三份随机秘密和 localhost 自签证书；load 仅导入本地 images.tar；preflight 检查平台、工具、秘密/证书、本地镜像指纹、端口和 Compose 配置。up 使用 `--pull never --no-build --wait`，容器健康后进一步使用现场 CA 校验宿主 HTTPS /readyz 可达性。整个流程不访问镜像仓库或包仓库，也不安装任何工具。

入口为 https://localhost:19443，HTTP 19080 重定向至该 HTTPS 端口。技术账号 validator、reader、other-workshop 共用目标机 `runtime/secrets/MES_TECHNICAL_PASSWORD`；密码仅在目标机获取，不复制到日志。默认 local Profile，仅用于阶段 0 样例。原 mmerp-stack 的端口、卷及账号秘密独立。

应用、数据库和缓存连接内部网络；只有 Nginx 另接端口发布网络。Docker 29 下仅内部网络的网关不发布宿主端口，因此不能只根据容器 healthy 判断交付成功。此布局验证运行无外部服务依赖；网关发布网络本身不是外网阻断策略，目标网络仍由已确认的国企内网环境提供。浏览器验证会拒绝外部来源资源，覆盖实际登录、保存、查询及审计流程。

## 保留状态与故障处理

```bash
python3 run.py stop
python3 run.py down
# 再启动，保留原数据和会话
python3 run.py up
```

stop/down 不删除命名卷。runtime 是目标机私有状态，包含秘密、证书和本地日志，应随该目标环境妥善保存；目录权限 0700，容器需要读取的文件 0444。重复 init 不覆盖已生成文件；部分秘密缺失、已有项目卷但秘密全缺时拒绝重新生成，须恢复原文件。没有清卷、自动密码重置或数据库覆盖命令。

缺少镜像时执行 load；文件校验失败则重新核对/复制原始交付包；端口占用在导出新包前选择可用端口；缺工具先按内网环境准备工具。运行命令失败的诊断保存在 `runtime/client/operations.log`，控制台不输出凭证。容器已启动但 HTTPS 不可达时检查网关状态和端口发布，不通过修改校验清单跳过问题。

初始化后的交付目录含现场秘密，不再作为下一台机器的交付源；下一次交付从构建机重新 export，传输不含 runtime 的原始包。目标机新生成的记录、卷和凭证不自动迁移至下一包；阶段 0 当前只验证同包 down/up 持久化。

## 验证边界

本轮在仓库外的临时目录运行，仅提供 Python/Docker/OpenSSL 的 PATH，先移除交付引用再从归档导入。测试主机已有底层镜像层，不冒充全新 Docker 主机安装；正式服务器发行版/架构、资源、域名/监听地址、企业证书、Docker 工具离线安装、CI、NAS、备份目标与 RPO/RTO 仍按对应目标环境落实。若开发环境也必须离线，Maven/npm 构建依赖的内网供应方案另行实施。

## 前端资源约定

Iconify 使用现有版本的 offline 入口，六个既有命名图标随应用打包，原 SVG 注册和 Lucide 组件保持可用；缺失图标不访问公网。图标选择器只列已注册资源。新增页面需要的字符串图标必须先加入本地清单或使用现有本地组件，并验证图标可见与外部资源请求为零，不能依赖客户端缓存掩盖缺失。来源见 [图标说明](../../frontend/packages/@core/base/icons/NOTICE.md)，包内携带同一 icons-NOTICE.md。

浏览器由开发机上的 Node/Playwright 驱动，只用于验收，不属于目标运行依赖；具体环境变量和命令见第九轮记录。宿主未全局断网，本轮通过禁止构建/拉取、内部应用网络及浏览器外部来源阻断验证当前样例所需资源，不扩大为整机网络策略验收。

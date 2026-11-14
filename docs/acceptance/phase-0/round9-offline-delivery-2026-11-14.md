# 第九轮：C0-02 离线交付与启动预检

日期：2026-11-14。遵循 AGENTS V1.2，按影响范围实施；仅验证阶段 0 技术样例，不作正式环境验收。

## 范围与预定义验收

开发人员从已验证构建导出四个镜像、独立运行脚本、配置、说明与许可证；内网操作人员在目标机生成新秘密/自签证书，校验、导入、预检并启动。不需要源仓库、Git、Java、Node 或外部仓库。目标机需已有 Python 3、Docker/Compose v2、OpenSSL。

新增 scripts/offline.py（包内为 run.py）、对应回归、操作说明和本记录；同步 README、开发计划与验收状态。浏览器验收发现模板图标依赖公网，将已有 Iconify 版本切换 offline 入口，打包六个原有图标及来源说明，图标选择器改为本地清单。同步新增 DOM 回归及冒烟诊断/环境参数。业务 API、Flyway、后端、依赖版本及原 stack 入口不变；前端重新执行适用检查，后端按指纹复用，不重跑安全扫描。

验收：

1. 源构建指纹与产物通过记录一致；导出仅使用白名单，不带源环境秘密、证书、数据库或业务数据。
2. 镜像归档包含四个固定交付引用和完整 config/layer；传输文件有 SHA，缺失/损坏/清单不完整明确拒绝。
3. 目标端独立于仓库运行，镜像导入后核对实际运行配置与文件系统指纹，不构建、不拉取。
4. 缺工具/镜像、平台不符、端口占用、秘密不完整可诊断；重复 init 不覆盖，已有卷缺秘密不重置。
5. 独立 Compose 项目、回环 19080/19443、内部网络验证 HTTPS/登录/新增/查询/审计；浏览器必需资源无外部来源。
6. down/up 保留记录与会话，原 mmerp-stack 不变；明确本机/目标验证范围，正式服务器 OS/架构等仍待落实。

## 实际结果

| 项目 | 结果与范围 | 本地证据（.local/round9/） |
|---|---|---|
| 独立运行工具 | 16 项通过：包完整性、镜像内容指纹、平台、端口、重复初始化、原秘密保护、禁构建/拉取及宿主 HTTPS 复核 | unit.log |
| 本地图标 | 3 项新增 DOM 回归：已有图标可见、缺失图标不请求网络、SVG 工厂/本地清单/别名有效 | icons-unit.log |
| 前端质量 | OpenAPI 一致性、应用/表单类型、13+20+10=43 项测试及生产构建通过 | stack-build.log |
| 后端 | 输入、工具和 JAR 与已验证记录一致，沿用 20 项，不重跑后端或数据库专项 | stack-build.log、artifact-validation.json（.local/stack） |
| 真实交付流程 | 新临时目录、现场新秘密、缺交付引用拒绝、归档导入、严格 CA/主机名校验、重定向、登录/新增/查询/审计、down/up 记录及原会话保留通过；离线验证期间主环境容器 ID 不变 | offline-verification.json |
| 浏览器 | 实际生产静态包登录/新增/搜索/审计通过；外部来源请求 0，页面错误 0；所有外部 HTTP 请求被夹具拒绝 | browser.json |

最终原始交付目录：`.local/offline-deliveries/stage0-20261114-offline/`，共 9 文件，未初始化 runtime。images.tar 为 382,507,520 字节；bundle.json SHA256：`5a40c66ece54a2112edecf879bc4f5bf130a817dfa15131e97b1e4d2cc0616e2`。项目 mmerp-offline-round9-delivery，回环 HTTP 19080 / HTTPS 19443。此前中间包保留作失败诊断，不作为交付包。

最终包重新复制至仓库外新目录，PATH 中只有 python3/docker/openssl，目标无 Git/JDK/Node/源码脚本；新项目卷/秘密独立于 mmerp-stack。测试宿主已有镜像层，但先删除四个交付引用、验证缺项拒绝后再实际 load；没有宣称在空 Docker 主机上安装工具。原 mmerp-stack 在前端重建后正常 up；“容器不变”限定为此后的离线验收操作未影响它，不指本轮从未更新主环境前端。

执行命令：

```bash
python3 -m unittest discover -s scripts/tests -p test_offline.py -v
# 新增图标先做定向 DOM 验证；正式构建重验完整前端适用范围
cd frontend
pnpm exec vitest run --config vitest.dom.config.ts tests/dom/offline-icons.spec.ts
cd ..
bash scripts/stack.sh build
bash scripts/stack.sh up
python3 scripts/offline.py export --output .local/offline-deliveries/stage0-20261114-offline --project mmerp-offline-round9-delivery
# 仓库外目标目录，PATH 仅提供 python3/docker/openssl
python3 run.py verify
python3 run.py init
python3 run.py load
python3 run.py preflight
python3 run.py up
python3 run.py down
python3 run.py up
```

浏览器从开发机运行，MMERP_SMOKE_STATE_DIR 指向复制包的绝对 runtime 路径：

```bash
MMERP_SMOKE_BASE_URL=https://localhost:19443/ MMERP_SMOKE_STATE_DIR=/目标工作目录/delivery/runtime node frontend/tests/smoke/container-stack.mjs
```

目标端不需要 Node/Playwright，浏览器驱动仅用于开发验收。默认原容器冒烟仍使用 18443/.local/stack。

## 失败记录及修正

首次内部网络网关显示 healthy，但 Docker 29 未发布宿主端口，HTTPS 检查失败。改为仅 Nginx 增加发布网络；启动额外校验宿主 HTTPS，避免把容器健康误当交付可达。之后 down/up 预检因 TIME_WAIT 误报占用，增加复用选项及真实套接字回归，仍拒绝活跃监听端口。单测夹具改用独立空闲端口，避免与实际 19443 环境冲突。

浏览器初次存在详情按钮定位歧义，改为按新建记录所在行定位；随后明确捕获三个 Iconify 公网源，作为离线验收失败处理。采用本地渲染并重新构建前端。首次类型检查发现 IconifyIcon 重导出别名不匹配，修正后完整前端检查通过。失败证据分别保留 offline-verification-initial.json、offline-verification-before-restart-fix.json、browser-before-row-scope.json、browser-before-icons.json、stack-build-typecheck-initial.log；不将这些初次命令记成全绿。

## 影响与后续

无迁移、新业务字段、API、状态或生成客户端变化；前端图标运行资源变化，六个图形和名称保持，许可证来源随包携带，未升级/新增依赖。完整文件清单见 changed-files.json；无删除。未执行依赖/镜像扫描、默认 24+3 浏览器套件、Worker 或备份专项，未变范围保留历史证据。

正式服务器 OS/架构、资源、域名/监听、企业证书、工具离线安装、CI、NAS/RPO/RTO 仍待对应目标验收；测试宿主有缓存层且未全局断网，不宣称新主机安装或生产验收。下一步为 C0-03 连接池基本指标与样例证据复核，阶段 0 仍待集中签署。

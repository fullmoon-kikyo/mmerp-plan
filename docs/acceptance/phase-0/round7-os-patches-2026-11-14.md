# 第七轮：Debian 同系列最小安全补丁

日期：2026-11-14。继续阶段 0 部署验证，不进入一期、不批准生产发布。

## 目标、依据与影响

依据 AGENTS、V3.3 §16.4/18、第六轮 OS 扫描及 Debian trixie 安全公告。本轮只处理已有 FixedVersion 的 6 个包/CVE 发现：两个镜像的 zlib1g、Valkey 镜像的 apt/libapt-pkg7.0。保持 PostgreSQL 18.6、Valkey 8.1.11、Debian trixie 系列及已固定基础镜像 digest。

涉及 deploy/stack 的两个补丁 Dockerfile、Compose、scripts/stack.py 的白名单构建与镜像指纹、audit-images.py 对派生镜像的核对及对应回归、verify-stack.py 对四镜像的秘密检查，以及部署/安全/验收说明。无业务源码、数据库结构、API 或生成客户端变化。

## 预定义验收

1. 用固定基础镜像内 Debian archive keyring 验证 trixie-security InRelease 签名，由其 SHA256 校验 Packages.xz，取得明确版本、URL、包 SHA。
2. 构建器以 HTTPS+固定 SHA 下载补丁；dpkg 安装时网络关闭，不使用旧 APT 联网、不执行全量 upgrade、不混用发行版。
3. 两个候选先独立构建，核对包版本与应用版本；同一漏洞库复扫确认 6 条目标发现消失，其他发现完整保留。
4. 整合后构建 manifest 覆盖所有派生镜像，up/audit 拒绝镜像被替换；原秘密白名单隔离检查扩展到四镜像。
5. 在保存恢复证据后验证本地替换；HTTPS/权限/审计/409、production Profile、数据库/会话持久化、依赖故障恢复及浏览器闭环通过。
6. 其余 Critical/High/Unknown 仍保持发布阻断，不把目标补丁验证通过记为整体安全通过。保留旧镜像与数据卷，不执行清卷。

## 实际结果

| 验证 | 实际执行与结果 | 本地证据（.local/round7/） |
|---|---|---|
| 安全包来源 | gpgv 验证 InRelease 成功；SHA256 校验 Packages.xz；Release 在有效期内；取得三个 amd64 包的明确版本/URL/SHA | release-signature.log、patch-packages.json、InRelease、Packages.xz |
| 候选构建与版本 | 两个白名单 Docker 上下文构建成功；dpkg --audit 无错误；PG18.6/Valkey8.1.11 不变，包版本与断言一致 | build-postgres.log、build-valkey.log、candidate-verification.json |
| 候选复扫 | 同一数据库 SHA，6 条目标 High 全部消失，无新增发现 | candidate-verification.json、*-candidate.json |
| 完整构建 | stack.sh build exit 0，重新执行原质量函数：后端 20、前端 40、类型/表单类型/契约/构建通过 | stack-build.log |
| 镜像保留修复后的构建 | stack.sh build exit 0，保留旧四镜像；仅复用源码/工具/输出哈希完全相同的已验证产物 | stack-repackage.log、.local/stack/rollback-images.json |
| 脚本回归 | `python3 -m unittest discover -s scripts/tests -p 'test_*.py' -v`：15 项通过（镜像审计 12、镜像保留 3） | unit.log |
| 真实标签覆盖 | Docker 覆盖测试标签后，原镜像仍通过保留标签可访问 | retention-proof.json |
| 启动拒绝路径 | 分别篡改 PG/Valkey 期望 ID，up 都拒绝；最终恢复 manifest，未改变运行容器 | image-guards.json |
| 本地替换/回退/再应用 | 原基础 PG/Valkey 回退及重新应用补丁成功，既有记录与原会话可用；回退时 app/gateway 使用当前已保留镜像 | promotion-verification.json、promotion-final.log |
| 备份与恢复 | PostgreSQL dump 在补丁容器内恢复到新临时库，四类技术表数量相同，临时库已删除；Valkey RDB 在补丁镜像检查通过 | promotion-verification.json；私有 dump/RDB 不提交 |
| 完整生命周期 | `python3 scripts/verify-stack.py --lifecycle` exit 0，含 HTTPS/认证/权限/范围/409/审计、故障503与恢复、production Profile、四镜像秘密/日志检查 | lifecycle.log、lifecycle.json |
| 真实浏览器 | `node frontend/tests/smoke/container-stack.mjs` exit 0；HTTPS 登录/新增/查询/审计，page errors=0 | browser.log、browser.json |
| 交付核对 | Python/Shell/Node 语法、JSON、文档链接、包来源 SHA/版本、产物/镜像/保留标签、秘密忽略和 0600 备份权限均通过；四服务仍 healthy/local，CodeGraph sync exit 0 | static-delivery.json、changed-files.json、codegraph-sync.log |
| 最终 OS 复扫 | `bash scripts/check.sh images` 扫描四镜像完成、exit 1；整体门禁仍未通过 | image-scan-final.log、image-audit-summary.json |

同一漏洞库（SHA 与第六轮一致）的前后对比，均按镜像内包/CVE 发现次数计算：

| 等级 | 修补前 | 修补后 |
|---|---:|---:|
| Critical | 1 | 1 |
| High | 172 | 166 |
| Medium | 281 | 279 |
| Low | 209 | 209 |
| Unknown | 14 | 14 |

402 个包清单仍完整，6 条目标 High 和 2 条相关 Medium 消失，无新增发现。原基础镜像的 Testcontainers 测试与派生镜像的实际部署/恢复验证分别记录，不将前者冒称为派生镜像集成测试。

## 首次回退失败与修复

首次替换后，回退配置引用了构建前应用镜像 ID，但原可变标签已被覆盖，Docker 已不能按该旧 ID 找到镜像；Compose 回退中途失败。立即恢复到补丁配置并确认健康，保留 initial-promotion-verification.json、initial-rollback-up.log 和 recovery-up.log，不将失败记作通过。

补充构建前镜像保留：上次 manifest 的每个镜像先校验可用性并打 mmerp-rollback 保留标签；缺失时在新构建前拒绝。三项回归与真实 Docker 标签覆盖验证通过。重新演练严格限定为 PostgreSQL/Valkey 原基础镜像回退，再应用补丁，app/gateway 使用当前保留标签，记录/原会话/备份恢复通过；**未据此宣称完整旧应用和前端版本回退通过**。旧镜像、数据卷、秘密及初次备份均保留。

验收脚本最新输出改为 .local/stack/verification.json 和 browser-verification.json，冻结副本存入本轮目录，避免复验覆盖第五轮证据。

## 改动与未关闭项

新增：deploy/stack/postgres.Dockerfile、valkey.Dockerfile、scripts/tests/test_stack_images.py、docs/adr/ADR-027-pinned-debian-security-patches.md（Proposed）、本记录。

修改：deploy/stack/compose.yaml、scripts/stack.py、scripts/audit-images.py、scripts/verify-stack.py、scripts/tests/test_audit_images.py、frontend/tests/smoke/container-stack.mjs；README.md、docs/deployment/container-stack.md、docs/security/container-image-audit.md、docs/security/dependency-review.md、docs/architecture/compatibility-matrix.md、docs/acceptance/phase-0/acceptance-record.md、technical-validation-checklist.md、verification-summary.json。无删除。

无新增迁移或业务 API、依赖锁、生成客户端变化。镜像 OS 仍有 1 Critical、166 High、14 Unknown，许可证全部待审；npm/Maven 中低危、Git/CI、正式环境、NAS、RPO/RTO 和阶段负责人签署仍未关闭。本地备份演练不代表灾备目标已满足。下一步继续按供应商公告、实际依赖与触发条件评估未修复发现，保持发布阻断；不自动跨发行版或擅自豁免。

## 官方依据

- [zlib DSA-6613-1](https://lists.debian.org/debian-security-announce/2026/msg00532.html)：trixie 修复版本 1:1.3.dfsg+really1.3.1-1+deb13u1。
- [CVE-2026-76844](https://security-tracker.debian.org/tracker/CVE-2026-76844)、[CVE-2026-85091](https://security-tracker.debian.org/tracker/CVE-2026-85091)。
- [APT CVE-2026-109518](https://security-tracker.debian.org/tracker/CVE-2026-109518)：trixie-security 3.0.4；触发条件涉及 HTTP 重定向/重试，因此构建不用旧 APT 获取包。

签名、索引、包版本与 SHA 的本地证据在 .local/round7/。这些资料用于本轮候选验证，不将 Hash 等同完整企业供应链审批。

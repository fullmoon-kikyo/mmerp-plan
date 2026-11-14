# 第八轮：构建一致性与剩余漏洞核对

日期：2026-11-14。依据 AGENTS、V3.3 §16.4/18、部署说明和第七轮记录；继续阶段 0，不进入业务模块。

## 目标与影响

防止“源码/产物已变化但 manifest 仍宣称已验证”与“缺少镜像条目仍允许启动”。影响 scripts/stack.py、脚本回归及部署/验收文档；不改变业务规则、数据库、API、前后端产品代码或镜像依赖。

同时完成剩余 181 次 Critical/High/Unknown 发现的供应商核对：实际 SrcName 关联 11 个源包、37 个唯一 CVE；trixie 仍为受影响状态，保留原始结果。详情见 [Debian 核对表](../../security/debian-os-triage-2026-11-14.md)，不据包名、daemon 缺失或 no DSA 自动豁免。

## 预定义验收

1. 隔离回归先复现两个缺口：遗漏 manifest 镜像仍成功执行 up；Docker 构建中源文件变化仍发布新 manifest。
2. 构建开始冻结源码输入；质量检查后核对已验证的输入、工具与输出，暂存 JAR/完整前端清单必须匹配。
3. Docker 构建前后核对源码、验证产物与暂存上下文；变化时拒绝，旧 manifest 不覆盖，旧镜像保留仍有效。
4. manifest 临时文件写入后原子替换；写入/替换失败保持上次验证记录。
5. 启动要求镜像条目与当前 Compose 服务完全对应，遗漏、多余或镜像指纹不符均拒绝。
6. 真实 CLI 拒绝五种遗漏/多余条目；正常构建、启动与基本链路验证成功，不重跑未受影响的业务测试。

## 实际结果

| 验证 | 实际结果 | 本地证据（.local/round8/） |
|---|---|---|
| 先复现缺口 | 初次 17 项回归中准确失败 2 项：遗漏镜像仍启动、构建中改源仍发布 manifest | unit-before.log |
| 修复后回归 | `python3 -m unittest discover -s scripts/tests -p 'test_*.py' -v`：21 项通过；审计 12、构建/保留 9，含多个子场景 | unit.log |
| 输入/产物/上下文变化 | 构建期间源文件、JAR、dist、暂存目录变化均拒绝，旧 manifest 字节不变 | unit.log |
| 暂存与原子替换 | 非已验证 JAR、前端多余文件在 Docker 构建前拒绝；manifest 替换失败保留旧文件 | unit.log |
| 五种真实 CLI 拒绝 | 四服务逐一缺项及额外条目均 exit 1，恢复原 manifest，容器 ID 未变 | cli-negative.json |
| 正常构建 | `bash scripts/stack.sh build` exit 0；源码/工具/输出指纹相同，复用第七轮完整验证的后端/前端产物 | stack-build.log |
| 正常启动与基本链路 | stack.sh up、verify-stack.py（不加 lifecycle）均 exit 0；HTTPS/静态资源/权限/范围/CRUD/409/审计/四镜像秘密/日志通过 | up.log、stack-verify.log、stack-verification.json |
| OS 复扫 | `bash scripts/check.sh images` 四镜像扫描完成、exit 1；与第七轮同库且完整发现集合一致：Critical 1、High 166、Medium 279、Low 209、Unknown 14 | image-scan.log、image-audit-summary.json |
| 供应商核对 | 181 次三等级发现按 SrcName 映射到 11 源包/37 CVE，官方 trixie 列均受影响；无豁免 | vendor-review.json、vendor/*.html |
| 运行时局部事实 | PG 链接 libxml2/Kerberos；合法 XML 功能有效；KDC/admin daemon 包缺失；不据此宣称无风险 | runtime-facts.json、postgres-linkage.txt |

没有变更业务或 UI 功能，后端 20/前端 40、完整生命周期/浏览器、备份/回退沿用第七轮证据，默认浏览器 24+3 项沿用第四轮；本轮不把复用记为重新执行，也不对未变功能重复全套测试。原 npm/Maven 扫描未重跑，镜像 gate 的 exit 1 保留为未通过。

## 修复行为

构建从开始捕获源码指纹；质量验证后，从真实验证记录取输入/工具/产物哈希并多次核对。暂存 JAR 和完整前端文件映射必须相符，Docker 构建前冻结上下文清单、构建后复核；成功 manifest 使用开始时的源码指纹，而非结束时重新读取的源码。写入临时文件后原子替换，失败不发布新的验证声明；旧镜像保留机制继续有效。

启动先核对源码，再要求 images 字典恰好覆盖当前四服务镜像，随后核对每个实际 ID，并在执行 Compose up 前复查源码。损坏或陈旧记录须稳定工作区后重建，不通过手工修改 manifest 绕过。


## 改动文件

新增本记录及 docs/security/debian-os-triage-2026-11-14.md。修改 scripts/stack.py、scripts/tests/test_stack_images.py、README.md、docs/deployment/container-stack.md、docs/architecture/compatibility-matrix.md、docs/security/container-image-audit.md、docs/security/dependency-review.md、docs/acceptance/phase-0/acceptance-record.md、technical-validation-checklist.md、verification-summary.json；最终清单保存在 .local/round8/changed-files.json。无删除。

## 数据库/API、风险与下一步

无迁移、API、状态、生成客户端、依赖锁或镜像补丁版本变化。整体镜像门禁仍为 1 Critical/166 High/14 Unknown；37 CVE 的功能可达性仅核对局部事实，企业审查/许可证、正式环境/CI、NAS、RPO/RTO 和阶段签署仍未关闭。按现行 AGENTS 的内网范围推进离线交付和必要功能验证，历史检查结果保留，不重复安全论证；本轮没有作生产发布或许可证批准。

## 工作期间收到的范围更新

AGENTS.md 在本轮由用户工作区更新，明确系统部署在国企内网、外网不可访问，并要求不反复按外网安全标准论证。该用户改动原样保留，不计为 Agent 修改。本轮在读取该更新前已完成的扫描和供应商核对留存为记录，之后未再执行安全复测；同步网络基线、开发计划及验证范围，额外 OS 诊断不继续作为每轮工程前置。下一步为离线镜像/配置交付包与启动预检，具体生产 OS/架构/CI/NAS/RPO/RTO 仍待落实。

Agent 修改文件另包括 docs/deployment/environment-baseline.md、docs/architecture/development-plan.md；AGENTS.md 单列为用户工作区变更。

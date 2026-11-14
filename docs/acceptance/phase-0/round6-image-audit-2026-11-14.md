# 第六轮：容器 OS 安全检查

日期：2026-11-14。继续第五轮部署闭环；阶段 0 尚未验收，不进入业务模块。

## 范围与预定义验收

依据 AGENTS、V3.3 §16.4/18、兼容性矩阵及第五轮容器记录。开发者/后续 CI 在已有四镜像上执行固定版本工具，得到可追溯的 OS 包漏洞和许可清单；扫描失败与扫描发现超阈值分别报告。正式服务器/CI/NAS/RPO/RTO 仍待定，本轮无需补造这些信息。

影响仅限脚本、脚本回归与文档，不改变数据库、API、前后端产品代码或部署镜像。由主 Agent 串行完成该脚本切片，没有多个 Agent 共享写入。

验收：

1. 固定工具版本/包与二进制 SHA，本机四镜像 ID 和构建 manifest 对应。
2. 漏洞库显式更新并记录内容 SHA；过期/缺失失败，不自动绕过。
3. 四镜像实际完成扫描；保留所有等级和未修复发现，High/Critical 拒绝。
4. 许可清单与缺失元数据可追踪，企业审查状态保持 pending。
5. 工具篡改、错误镜像、空清单和宿主配置污染等回归通过；失败清除旧成功摘要。

## 实际结果

`python3 -m unittest discover -s scripts/tests -p test_audit_images.py -v`：11 项通过，包含首镜像 High 时仍完成四镜像的完整编排回归。

`python3 scripts/audit-images.py update-db`：exit 0。首次官方库下载约 134 MiB，后续命中本机库；扫描时库 UpdatedAt=2026-11-13T19:05:12.362756469Z，数据库 SHA-256 `cf51a5a8c8421b80becfd304d0beac86f6e7e97412f6500512781e55aa3def3c`。

`bash scripts/check.sh images`：四镜像实际扫描完成，**exit 1，门禁未通过**。完整清单共 402 个镜像内 OS 包；按包/CVE 发现次数计数，不把跨包或跨镜像重复合并成唯一 CVE 数。

| 镜像 | OS | 包数 | Critical | High | Medium | Low | Unknown | 缺许可元数据包 |
|---|---|---:|---:|---:|---:|---:|---:|---:|
| postgres | debian 13.7 | 145 | 1 | 122 | 158 | 141 | 9 | 5 |
| valkey | debian 13.7 | 79 | 0 | 50 | 85 | 64 | 5 | 3 |
| app | ubuntu 24.04 | 108 | 0 | 0 | 37 | 4 | 0 | 9 |
| gateway | alpine 3.24.4 | 70 | 0 | 0 | 1 | 0 | 0 | 0 |

合计 Critical 1、High 172、Medium 281、Low 209、Unknown 14。app/gateway 单镜像自动阈值通过，postgres/valkey 未通过；四镜像整体未通过，企业许可证状态全部 pending。完整原始 JSON、许可清单和扫描日志在 `.local/image-audit/run-*/`，每份文件 SHA 已进入 `.local/round6/image-audit-summary.json`，由 verification-summary.json 记录其哈希。

原 npm/Maven 检查的 Critical/High 0 是其原范围的历史结果，不包含本轮 OS 发现。没有忽略条目、只统计有修复项、降低阈值或改造运行镜像来制造通过。

`bash scripts/codegraph.sh sync` exit 0；Python/Shell 语法、JSON、文档链接、秘密忽略及原始报告哈希核对通过，四服务仍 healthy/local。没有重跑未受影响的产品测试，也没有把镜像 gate 的 exit 1 写成通过。扫描器提供 FixedVersion 的 6 条发现已整理到 `.local/round6/fix-candidates.json`，仅为下一步修复候选，尚未验证。

## 失败与诊断

首次真实检查错误地把 `tag@sha256` 与 Docker 不含 tag 的 RepoDigests 字符串直接比较，返回 exit 2。修正为保留仓库/固定 digest、去掉标签后再比对，并将真实格式加入回归后四镜像扫描完成。旧失败摘要保留在 `.local/round6/initial-digest-failure.json`；缺失数据库确实 exit 2 的证据保留在 missing-database.json。

PostgreSQL 唯一 Critical 是扫描器分级的 CVE-2026-6653/libxml2，镜像版本 `2.12.7+dfsg+really2.9.14-2.1+deb13u3`，当前报告没有 FixedVersion。[Debian 官方跟踪](https://security-tracker.debian.org/tracker/CVE-2026-6653)亦将该 trixie 版本标为 vulnerable，但备注 no-dsa/Minor issue；这是供应商处置与扫描器严重级别的差异，不据此宣称当前 ERP 已可被利用，也不自行将其加入豁免。下一轮需按实际引用、触发条件和受支持发行版修复验证处理。

本轮不升级任何部署依赖，也不切换 Debian 发布系列；原四个运行容器和数据保持原状。

## 文件清单

新增 scripts/audit-images.py、scripts/tests/test_audit_images.py、docs/security/container-image-audit.md 及本记录。修改 scripts/check.sh、README.md、docs/deployment/container-stack.md、docs/architecture/compatibility-matrix.md、docs/security/dependency-review.md、docs/acceptance/phase-0/acceptance-record.md、technical-validation-checklist.md、verification-summary.json；最终清单在本机 round6 证据中保存。无删除。

## 数据库/API 与剩余边界

无迁移、接口、状态或生成客户端变化。已有后端 20/前端 40 及浏览器/容器生命周期证据仍按第五轮/第四轮日期引用，本轮不重复未受影响的业务测试。

镜像工具 gate 通过与企业安全/许可证批准分开；当前 Maven/npm 中低危、正式环境与阶段负责人签署仍未关闭。部署镜像版本变更需另作兼容性与生命周期验证，不直接在运行容器中升级 OS 包。

下一步优先处理 postgres/valkey 的 OS 发现：核对有 FixedVersion 的条目和供应商公告，准备同受支持系列的最小镜像修复候选，再执行兼容性、完整生命周期及复扫。未修复/待确认条目保持发布阻断，正式 CI 平台仍待定。

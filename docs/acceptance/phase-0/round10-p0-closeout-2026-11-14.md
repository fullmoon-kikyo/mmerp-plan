# 第十轮：P0 指标与样例集中收尾

依据 AGENTS V1.2、开发计划 C0-03；以现有技术样例完成工程缺口，不进入一期业务开发。

## 预定义验收与影响

1. 实际 Hikari 物理池的 active/idle/pending/max 指标可查询；借出、归还、事务异常回滚和池满等待/恢复与指标一致。
2. Actuator metrics 供本机/容器内部运维查询；现有 Nginx 不转发 /actuator，不增加业务 OpenAPI。
3. 已构建标准查询页在 1920×1080、1440×900、1366×768 复核 Tokens、表格、分页、图标和完整页面截图；不改视觉体系。
4. CodeGraph 的 Spring 路由、Controller→Service 调用与源码/OpenAPI 对照；保留动态关系边界。
5. 对阶段清单按明确证据补齐，区分本地完成、正式环境事项及阶段签署；不伪造负责人批准。

影响：backend 的 Actuator 暴露配置和集成测试；新增运维/样例验证及收尾说明；同步 README、开发计划、兼容性矩阵、技术清单和摘要。迁移、业务 DTO/状态、生成客户端、依赖版本保持。

## 实际结果

| 检查 | 实际结果 | 本地证据（.local/round10/） |
|---|---|---|
| 后端完整适用检查 | stack build 调用 clean verify，23 项（1 凭证诊断、3 ArchUnit、19 集成），零失败/错误/跳过 | stack-build.log、surefire/ |
| 连接池 | active/idle/pending/max/min 真实 HTTP 指标、借还/回滚释放、占满八连接后 pending=1、归还后等待者成功且 active/pending 归零 | 两项新集成测试 |
| 会话过期 | 新增独立会话 TTL=1 秒的过期拒绝测试，默认 3600 秒不变 | expiredTechnicalSessionIsRejected |
| 前端 | 源码/工具/产物同第九轮，43 项/类型/构建实际复用；生产包登录/新增/查询/审计通过，页面错误/外部来源 0 | stack-build.log、browser.json |
| 视觉复核 | 三分辨率逐张查看截图：标题 20px、表头 40px、行高 48px、统一 Tokens，分页位于视口，无整页横向溢出；技术样例数据，无品牌/业务规则变更 | ui/review.json、ui/*.png |
| 图谱 | 9 条路由与源码/OpenAPI 相同，Controller.create→Service.create 被识别；缺路由夹具被拒绝 | graph/verification.json |
| 运维可达 | 新 app 内部 metrics 探针 200；代理 /actuator 延续原不转发配置 | metrics-probe.log |
| 原始资料 | 本地清单中的认证/数据范围/故障恢复等按实际证据补齐，新增测试与技术认证说明 | testing-conventions、authentication-and-permission |

首次后端验证两项指标断言失败：Hikari 指标采样延迟，瞬时读数尚为 0。改为有上限的条件等待，先通过 22 项；清单复核进一步补齐独立会话过期用例，最终 23 项全通过。首次图谱核验错误地把 Java node 起始行视为方法签名，实际是注解行，修正为对照注解起始的方法块后通过。初次失败证据保留，未将初次命令改写为成功。

实际命令：

```bash
bash scripts/stack.sh build
bash scripts/stack.sh up
docker compose -p mmerp-stack -f deploy/stack/compose.yaml exec -T app java -cp /app HttpProbe http://127.0.0.1:8080/actuator/metrics/hikaricp.connections.active
MMERP_REVIEW_OUTPUT_DIR=.local/round10/ui node frontend/tests/smoke/phase0-review.mjs
node frontend/tests/smoke/container-stack.mjs
bash scripts/codegraph.sh sync
python3 scripts/verify-p0-graph.py
```

## 源码与交付基线

负责人提供 origin `git@github.com:fullmoon-kikyo/mmerp-plan.git` 与 fullmoon-kikyo 账号。远端可达，main 原有一个 LICENSE；沿用其同账号 GitHub 隐私邮箱，仅设置仓库局部署名，保留原 main 历史及 MIT LICENSE，不覆盖本地文件、不推送。当前源码基线提交与随后文档证据提交的实际 ID 由 verification-summary.json 记录；不把已存在的远端 LICENSE 提交当作本项目源码已交付。

源码基线提交后使用已验证同指纹产物再构建/导出，以提交 ID 和 SHA 追溯；候选路径 `.local/offline-deliveries/stage0-20261114-p0-review-r2/`，端口 20080/20443。该新包复用第九轮已验证的交付机制和本轮主环境运行证据，仅新执行导出/清单验证，未另启一套环境重复生命周期。

## 影响与未执行范围

无 Flyway、业务 API、DTO、权限码或生成客户端变更；新增 Actuator 内部 metrics。未改依赖版本/基础镜像包，不复扫历史安全与许可证；默认 24+3 浏览器套件、Worker 进程及备份专项保留既有证据。新增只读复核脚本的实际正/负例验证完成，不额外复制框架测试。

C0-01～03 本地工程证据齐备；C0-04 完成源码基线及评审材料后仍须负责人集中签署。正式 CI/目标服务器/NAS/RPO/RTO/组织许可证依既定节点跟进，不伪造人员指派或阶段通过。评审材料见 [P0 验收候选](p0-review-candidate.md)。

本地源码基线已完成：`4980d7c67e769607b597fbbdd5ced18626fab0e4`，父提交为既有远端 LICENSE 提交；后续仅更新文档证据，不改实现。基线后构建仅复用源码/工具/输出完全相同的已验证后端/前端产物，以该提交号导出候选包；没有重新执行 23/43 项测试。

提交后追溯校验发现旧 stack manifest 将 git_commit 固定为 null，已改为采集真实 HEAD 与 git_worktree_dirty，并向离线包传递。临时真实 Git 仓库覆盖未提交/干净提交/修改状态，既有构建边界及离线工具回归通过；该修正另作源码提交，不改写首个基线历史。最终候选以此修正提交为构建来源，具体 ID 在 verification-summary.json 中给出。

最终源码提交 `fec1729fbdd70e00cce46e2cd838c0fccd99af14`；构建时工作区干净，清单已记录实际提交。候选 bundle.json SHA256：`28ab322984ef4dabb8173733edfddd3ab716fe535eaa94eb5e36b4b9d5d8930f`，images.tar 382,507,520 字节。构建后主环境四服务健康、池指标可读、HTTPS 就绪和代理不转发 metrics 已复核。脚本回归 10+16=26 项通过；首次基线前仅做一次实际本机秘密值排除核对，未进行漏洞/许可证复扫。

最终文件清单为 .local/round10/changed-files.json（相对第九轮）；文档链接/JSON/脚本语法与源产物指纹检查通过。原始 round10 证据索引由 verification-summary.json 保存，不包含本机秘密或索引数据。

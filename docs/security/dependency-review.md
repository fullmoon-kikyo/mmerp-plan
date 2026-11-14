# 阶段 0 依赖与许可证检查

最近复核：2026-11-14，第八轮供应商核对与构建一致性；第二轮修复详情仍保留。npm/Maven 自动检查按既有 High 阈值通过；额外 OS 诊断输出保留，**阶段 0 未正式验收，整体版本未冻结**。

## 当前扫描与兼容性结果

`pnpm audit --json`：Critical 0、High 0、Moderate 25、Low 8。该命令检查全部等级，仍 exit 1；不是无漏洞结论。`bash scripts/check.sh security` 按已配置的 High 阈值运行，exit 0，包含后端运行依赖与许可证清单生成。许可证清单命令成功不代表企业审查批准。

历史快照：初扫 3 Critical，随后 High 71→10→4→3；第二轮经实际候选与整合验证后 Critical/High 为 0。没有忽略公告或放宽 audit 等级。剩余条目保存在 [frontend-findings-round2.json](frontend-findings-round2.json)，仍需逐条核对用途、利用条件、修复和处理结论。

## 本轮采用的修复

| 项目 | 实际候选与证据 |
|---|---|
| Zod | 4.6.6；保留稳定 Vee Validate 4，通过公开 TypedSchema 适配；移除 @vee-validate/zod、zod-defaults，锁文件无 Zod 3 路径。表单回归及实际 tsc 类型断言、应用检查通过；Vue 深代理与容器规则的联合回归见本轮执行记录 |
| Happy DOM | 21.0.4；7 项资源/真实 Vue 搜索栏/默认 CSS 与 iframe 禁网测试通过；原生产资源加载器不改，测试显式提供 load/error 事件 |
| tsdown / css | 0.22.14 配套；vue-tsc 3.3 支持符合；stub、类型及构建验证 |
| devtools / inspect | 8.2.1 / 11.4.1，上游配套 rpc 2；独立工作区已验证实际启用后的入口注入与模块转换，主应用默认仍关闭可选 devtools |
| OpenAPI 生成工具 | 7.10.1 移入独立 workspace，TS 5.9.3；业务 TS 6.0.3 保留；生成内容完全一致 |
| 模板统计 | 移除入口残留的百度统计加载器；编译后 HTML 不含该加载器，真实浏览器验证另记本轮记录 |

本轮安装输出无 unmet peer，冻结安装成功；不以屏蔽 peer 代替验证。保留上游弃用元数据和构建配置弃用提示，它们与此前三类 peer 冲突分别记录。Node 工具要求反映到 package engines：22.18+ 或 24.11+ 对应维护系列，本机验证为 24.21.0。

Zod 迁移不承诺旧 Zod 3 已删除方法继续可用；当前保留消费者已完成类型与构建检查。新 schema、非可逆转换后的 output 默认值应明确输入 defaultValue，并补用例。候选决策及边界见 [ADR-025](../adr/ADR-025-frontend-validation-toolchain.md)。

## 许可证实物与清单

整合后 `pnpm licenses list --json` 仍有 22 类标签。zod-defaults 已从锁与清单消失；Unknown 只剩 spawndamnit 3.0.1。其 manifest 为 SEE LICENSE IN LICENSE，发布包实际包含许可正文，具体文件哈希见 [许可证实物核对](license-evidence-2026-11-09.md)。不篡改扫描标签，也不把正文存在等同于企业批准。

GPL 的 commitlint-plugin-function-rules、CC BY-SA 的 cspell 字典、MPL 的 lightningcss 等保留开发/构建用途与再分发审查。后端本次实际 JAR 的 109 个公开 Maven 运行依赖坐标查询 OSV，无命中；后端开发/测试工具和许可证仍需补充，不能由运行依赖结果推导完整供应链通过。

## 证据与未关闭项

- 当前扫描：`.local/frontend-audit-20261112.json`、`.local/frontend-licenses-20261112.json`、`.local/check-security-20261112.log`。
- 旧扫描与子 Agent 独立报告保留为历史，不用于替代当前结果。
- 剩余 Moderate/Low、企业许可证审查、正式环境/CI、NAS/RPO/RTO、部署与部分专项验收继续保留；负责人未签署阶段关闭。

## 第三轮表格专项交付复核（2026-11-13）

本轮未改变依赖版本与锁文件。2026-11-12 实际执行 `bash scripts/check.sh security` exit 0，保持原 High 阈值；前端仍为 Critical/High 0、Moderate 25、Low 8；打包运行依赖 OSV 109 项无命中，许可证清单仍保留 Unknown 及需企业审查条目。证据 `.local/round3-check-security.log`。本次通过只代表自动阈值，不覆盖中低危处置、企业许可证批准或生产验收。

## 第四轮复核（2026-11-13）

本轮仍未变更依赖版本/锁文件。check.sh security 实际 exit 0，Critical/High 0、Moderate 25、Low 8，109 项运行依赖 OSV 无命中；许可证 Unknown 等待审条目未消除。证据 .local/round4-check-security.log、round4-backend-audit.json。不把代码检查中的镜像下载失败记作通过，恢复测试环境也未降低安全或测试阈值。

## 第五轮复核（2026-11-14）

`bash scripts/check.sh security` exit 0，仍为 Critical/High 0、Moderate 25、Low 8，实际 JAR 的 109 项 Maven 运行依赖 OSV 无命中，许可证企业审查未关闭。证据 `.local/round5-check-security.log`。本轮未改变依赖版本/锁文件；该检查不覆盖 JRE/Nginx/PostgreSQL/Valkey 镜像的 OS 包漏洞或完整镜像许可证，正式部署前需另行完成。

本地容器验证实际检查：随机密码未进入镜像 history、Docker env、白名单构建上下文、静态产物及应用/网关日志；请求 Token 未出现在测试期间日志，requestId 可关联。秘密及 TLS 保存在忽略的私有目录，文件只读挂载；app/gateway 非 root、只读根目录、移除 capabilities。只验证 localhost 自签 TLS，不代表企业证书、安全运维或生产授权已验收。

## 第六轮镜像 OS 检查（2026-11-14）

固定 Trivy 0.76.2 并核对官方包及二进制 SHA；显式更新漏洞库，再离线扫描四个本机镜像 ID，实际完成 402 个镜像内 OS 包清单。`bash scripts/check.sh images` exit 1：Critical 1、High 172、Medium 281、Low 209、Unknown 14，按包/CVE 发现次数统计。postgres/valkey 阻断，app/gateway 未命中 High/Critical；四镜像整体未通过，许可证企业审批全部 pending。

本轮补齐 OS 扫描缺口，发现未关闭；npm/Maven 的 High 0 结论不能推导镜像 High 0。完整范围、指纹、原始报告和供应商分级差异见 [第六轮记录](../acceptance/phase-0/round6-image-audit-2026-11-14.md)，命令与失败语义见 [镜像安全说明](container-image-audit.md)。不改运行容器或既有镜像版本，不自行豁免未修复条目。

## 第七轮同系列补丁（2026-11-14）

根据 Debian 签名的 trixie-security 索引，为原固定 PG18.6/Valkey8.1.11 基础镜像安装固定版本与 SHA 的 zlib1g/APT 安全包。构建器 HTTPS 下载，dpkg 安装禁网，不执行旧 APT 联网或全量 upgrade。候选同库复扫：6 条 High 消失，无新增发现；整体 High 172→166、Medium 281→279，Critical 1、Unknown 14、Low 209 保留。四镜像仍未通过，许可证全部 pending，未引入豁免。

原应用/数据库版本、基础 digest 与业务代码不变。15 项脚本回归及真实 Docker 标签覆盖验证通过，部署与回退具体结果、首次失败及修复见 [第七轮记录](../acceptance/phase-0/round7-os-patches-2026-11-14.md)。保留原 npm/Maven 范围的历史结论，不能将其清零推广到镜像范围。

## 第八轮供应商核对与构建一致性（2026-11-14）

将剩余 181 次 Critical/High/Unknown 发现关联实际 SrcName，核对 11 个 Debian 源包、37 个 CVE 的 trixie 列：21 vulnerable、15 vulnerable (no DSA)、1 vulnerable (no DSA, postponed)。无自动豁免，镜像计数维持 Critical 1/High 166/Unknown 14；当前未找到可直接套用的同系列已修复包。当前 PG 链接 libxml2/Kerberos，XML 功能有效，缺少 KDC/admin daemon 只作为局部事实；逐 CVE 功能可达性审查未完成。详见 [核对表](debian-os-triage-2026-11-14.md)。

同时修复构建源码/产物中途变化仍可能发布 manifest 和镜像条目缺失仍能启动的问题。21 项脚本回归通过，五种真实 CLI 拒绝未改变容器；正常构建/启动与基本链路通过。OS 镜像扫描实际 exit 1，保留阻断；未重复第七轮未变的业务测试或 npm/Maven 扫描。

## 现行内网范围说明

本轮工作期间 AGENTS 新增了国企内网部署、外网不可访问及不反复安全论证的说明。以上已执行结果保留为历史证据，脚本分级和输出未修改，不等同于全部发现已修复或风险/许可证已批准。后续不把额外 OS 诊断零发现作为每轮工程推进前置，不继续按互联网暴露标准展开重复验证；转向离线交付和必要功能工程。

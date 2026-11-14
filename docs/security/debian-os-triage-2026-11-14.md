# Debian 剩余镜像漏洞核对

日期：2026-11-14。范围为第七轮固定镜像扫描中的 Critical/High/Unknown；采用实际包清单的 SrcName 关联 Debian 源包，而非将二进制包名当作源包。

## 本次结论

181 次包/CVE 发现（Critical 1、High 166、Unknown 14）对应 11 个源包、37 个唯一 CVE。逐一核对 Debian 官方源包表的 trixie 列：21 个 vulnerable、15 个 vulnerable (no DSA)、1 个 vulnerable (no DSA, postponed)。当前扫描没有提供 FixedVersion，本次未找到可直接套用的 trixie 已修复版本；保留原分级、状态与未处理项，不自动作风险接受或上线批准。按现行 AGENTS 的国企内网范围继续推进工程，不重复安全论证，也不为减少计数跨发行版替换。

| Debian 源包/官方状态 | 包/CVE 发现次数 | 唯一 CVE | trixie 状态（按 CVE） |
|---|---:|---:|---|
| [acl](https://security-tracker.debian.org/tracker/source-package/acl) | 2 | 1 | vulnerable (no DSA) × 1 |
| [dpkg](https://security-tracker.debian.org/tracker/source-package/dpkg) | 2 | 1 | vulnerable (no DSA) × 1 |
| [glibc](https://security-tracker.debian.org/tracker/source-package/glibc) | 12 | 2 | vulnerable (no DSA) × 2 |
| [gnupg2](https://security-tracker.debian.org/tracker/source-package/gnupg2) | 7 | 1 | vulnerable (no DSA) × 1 |
| [krb5](https://security-tracker.debian.org/tracker/source-package/krb5) | 56 | 14 | vulnerable × 14 |
| [libxml2](https://security-tracker.debian.org/tracker/source-package/libxml2) | 8 | 8 | vulnerable × 7, vulnerable (no DSA) × 1 |
| [ncurses](https://security-tracker.debian.org/tracker/source-package/ncurses) | 7 | 1 | vulnerable (no DSA) × 1 |
| [perl](https://security-tracker.debian.org/tracker/source-package/perl) | 5 | 1 | vulnerable (no DSA, postponed) × 1 |
| [sqlite3](https://security-tracker.debian.org/tracker/source-package/sqlite3) | 6 | 3 | vulnerable (no DSA) × 3 |
| [systemd](https://security-tracker.debian.org/tracker/source-package/systemd) | 4 | 1 | vulnerable (no DSA) × 1 |
| [util-linux](https://security-tracker.debian.org/tracker/source-package/util-linux) | 72 | 4 | vulnerable (no DSA) × 4 |

统计只针对上述三个等级，不含全部 Medium/Low。共享源包和跨镜像重复会产生多次发现，聚合用于分配核对工作，原始发现仍完整保留，门禁计数不按去重结果改写。

## 实际影响证据与待办

本机 PostgreSQL 的 ldd 确认链接 libxml2 与 Kerberos 库；合法 XML 的 xml_is_well_formed_document 调用成功。当前镜像中的 krb5-kdc、krb5-admin-server 未安装，pg_hba_file_rules 中观察到 trust/scram-sha-256 方法，未见 GSS 方法。这些是当前技术环境的局部事实，尚未完成 37 个 CVE 的端到端可达性分析，不作 not-affected 或豁免决定。

后续按 CVE 的受影响函数、编译选项、实际二进制、输入来源和权限核对。libxml2 为现有 PostgreSQL 链接依赖，不直接删除它来减少计数；供应商 no DSA/postponed 状态继续保留待审。替代基础发行版、源代码补丁或企业风险接受须另行提供可审查候选与验证，不能由本次表格自动批准。

## CVE 清单与来源

- **acl**：[CVE-2026-54369](https://security-tracker.debian.org/tracker/CVE-2026-54369)。
- **dpkg**：[CVE-2026-91094](https://security-tracker.debian.org/tracker/CVE-2026-91094)。
- **glibc**：[CVE-2026-100290](https://security-tracker.debian.org/tracker/CVE-2026-100290), [CVE-2026-115819](https://security-tracker.debian.org/tracker/CVE-2026-115819)。
- **gnupg2**：[CVE-2026-24882](https://security-tracker.debian.org/tracker/CVE-2026-24882)。
- **krb5**：[CVE-2026-107364](https://security-tracker.debian.org/tracker/CVE-2026-107364), [CVE-2026-112315](https://security-tracker.debian.org/tracker/CVE-2026-112315), [CVE-2026-112316](https://security-tracker.debian.org/tracker/CVE-2026-112316), [CVE-2026-112317](https://security-tracker.debian.org/tracker/CVE-2026-112317), [CVE-2026-112318](https://security-tracker.debian.org/tracker/CVE-2026-112318), [CVE-2026-112319](https://security-tracker.debian.org/tracker/CVE-2026-112319), [CVE-2026-112320](https://security-tracker.debian.org/tracker/CVE-2026-112320), [CVE-2026-112321](https://security-tracker.debian.org/tracker/CVE-2026-112321), [CVE-2026-112322](https://security-tracker.debian.org/tracker/CVE-2026-112322), [CVE-2026-112323](https://security-tracker.debian.org/tracker/CVE-2026-112323), [CVE-2026-118380](https://security-tracker.debian.org/tracker/CVE-2026-118380), [CVE-2026-119079](https://security-tracker.debian.org/tracker/CVE-2026-119079), [CVE-2026-71199](https://security-tracker.debian.org/tracker/CVE-2026-71199), [CVE-2026-71200](https://security-tracker.debian.org/tracker/CVE-2026-71200)。
- **libxml2**：[CVE-2026-6653](https://security-tracker.debian.org/tracker/CVE-2026-6653), [CVE-2026-74860](https://security-tracker.debian.org/tracker/CVE-2026-74860), [CVE-2026-86138](https://security-tracker.debian.org/tracker/CVE-2026-86138), [CVE-2026-86139](https://security-tracker.debian.org/tracker/CVE-2026-86139), [CVE-2026-86140](https://security-tracker.debian.org/tracker/CVE-2026-86140), [CVE-2026-86142](https://security-tracker.debian.org/tracker/CVE-2026-86142), [CVE-2026-86143](https://security-tracker.debian.org/tracker/CVE-2026-86143), [CVE-2026-86144](https://security-tracker.debian.org/tracker/CVE-2026-86144)。
- **ncurses**：[CVE-2025-69720](https://security-tracker.debian.org/tracker/CVE-2025-69720)。
- **perl**：[CVE-2026-9538](https://security-tracker.debian.org/tracker/CVE-2026-9538)。
- **sqlite3**：[CVE-2026-119373](https://security-tracker.debian.org/tracker/CVE-2026-119373), [CVE-2026-119374](https://security-tracker.debian.org/tracker/CVE-2026-119374), [CVE-2026-119379](https://security-tracker.debian.org/tracker/CVE-2026-119379)。
- **systemd**：[CVE-2026-16742](https://security-tracker.debian.org/tracker/CVE-2026-16742)。
- **util-linux**：[CVE-2026-76642](https://security-tracker.debian.org/tracker/CVE-2026-76642), [CVE-2026-78408](https://security-tracker.debian.org/tracker/CVE-2026-78408), [CVE-2026-78409](https://security-tracker.debian.org/tracker/CVE-2026-78409), [CVE-2026-78410](https://security-tracker.debian.org/tracker/CVE-2026-78410)。

官方页面通过 HTTPS 读取并保存 SHA；原始 HTML、37 条映射和运行时事实保存在忽略的 .local/round8/vendor/、vendor-review.json、runtime-facts.json。指纹纳入阶段验证摘要。页面状态是本次读取快照，后续修复要重新核对，不能永久沿用该结论。

本轮同时修复构建/manifest 一致性，见 [第八轮记录](../acceptance/phase-0/round8-build-consistency-2026-11-14.md)。阶段 0 尚未验收，企业许可证仍待审。本表是更新内网范围前已完成核对的留存记录，不构成后续开发反复安全论证的要求。

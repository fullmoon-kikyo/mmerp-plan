# 本地容器 OS 包安全检查

日期：2026-11-14。对应 V3.3 §16.4、§18 与阶段 0 部署切片。只检查 deploy/stack 的四个本机 Linux amd64 镜像，不启动/暂停容器，不读取挂载的数据库、文件或秘密，不推送镜像。

## 工具与来源

固定 [Trivy v0.76.2 官方发布](https://github.com/aquasecurity/trivy/releases/tag/v0.76.2)，采用 Linux-64bit 发布包。本轮实际下载并核对官方 checksums 与 GitHub asset digest：

| 对象 | SHA-256 |
|---|---|
| trivy_0.76.2_Linux-64bit.tar.gz | bc0fc726e017b8927a62b2d3531d7a84ee01769daf5c99ed866dced54089fdbf |
| 解压的 trivy 二进制 | 6a972c69606c7b3ea4c6bdcc6fc9332ea9ad38381624310c1e85cc77345909f3 |

二进制与其上游 LICENSE 放在 `.local/security-tools/trivy-0.76.2/`。不执行远程安装脚本、不安装全局程序、不使用浮动版本；入口每次先校验二进制哈希与实际版本。新机器需由开发者从上述固定发布下载同一包、校验包哈希后提取 trivy/许可证；脚本不自动安装或升级。其他平台需另行验证并提交版本记录。哈希核对不等同于签名/构建来源证明，企业供应链审查仍保留。

## 真实命令

在仓库根目录，四个镜像已经由 stack.sh build 建立后执行：

```bash
python3 -m unittest discover -s scripts/tests -p 'test_*.py' -v
# 显式联网下载/更新官方漏洞库；不扫描业务内容
python3 scripts/audit-images.py update-db
# 离线扫描本地镜像；不自动拉镜像或更新漏洞库
bash scripts/check.sh images
```

适用范围以现行 [AGENTS.md](../../AGENTS.md) 的内网部署说明为准：保留本工具和历史证据，不按互联网暴露标准反复安全论证。

images 模式与 code/security/all 分开：依赖本地已构建镜像和显式安装的扫描器。security 保留原 npm/Maven/许可证检查，all 的检查项目不删减；执行频率与已有证据复用遵守 [AGENTS 9.3](../../AGENTS.md#93-提交前质量门禁)；images 用于镜像/补丁变化或明确要求的定向诊断，不作为每轮工程推进前置。Git/CI 平台待定，本轮没有配置远端、托管流水线或宣称已经跑过 CI。

## 检查规则

扫描器只得到受控最小环境及私有 HOME/TMP/cache，不继承 TRIVY_*、业务秘密、Docker context 或用户扫描配置。Docker 固定使用本机 unix socket。漏洞库只从 ghcr.io/aquasecurity/trivy-db:2 显式更新；每次扫描记录实际库元数据与 SHA。版本须为 2，更新时间不超过 24 小时且 NextUpdate 未过期；不自动回退到过期库。update-db 成功只表示库更新，不能产生扫描通过结论。

从 Compose 解析恰好 postgres/valkey/app/gateway 四个镜像：直接使用的基础镜像必须匹配固定 RepoDigest；所有带 build 的服务必须匹配 stack 构建 manifest 的镜像 ID。第七轮起四服务均为派生镜像，基础 digest 固定在对应 Dockerfile 中；postgres/valkey 同样不能绕过指纹检查。按解析后的不可变 image ID 扫描，结束重新核对标签和库，拒绝扫描期间发生的替换。没有远程镜像回退。

固定扫描 OS 包的漏洞与许可证，保留全部等级和未修复发现；不加载 ignorefile，不使用 ignore-unfixed，不继承远程扫描服务配置。必须有匹配 ImageID、已识别 OS 与非空包清单。完整原始 JSON 包含包清单、发现及许可元数据；摘要给出各等级、受影响版本、修复版本和缺失许可元数据数量。[官方 CLI 参数](https://github.com/aquasecurity/trivy/blob/v0.76.2/docs/guide/references/configuration/cli/trivy_image.md)与[许可证扫描范围](https://github.com/aquasecurity/trivy/blob/v0.76.2/docs/guide/scanner/license.md)是工具行为参考，项目门禁由本脚本显式实现。

- exit 0：四镜像扫描完成，未发现 High/Critical/Unknown 或已结束支持的 OS；仍可能有中低危与未批准许可证。
- exit 1：扫描完成但镜像门禁不通过；所有镜像继续完成并保留发现。
- exit 2：工具/版本/镜像/漏洞库/报告无效或外部扫描失败；不记为干净结果。

每次开始覆盖 latest 摘要为未通过，避免误用上次成功。完整原始结果保存在 `.local/image-audit/run-*/`，最新汇总在 `.local/image-audit/summary.json`；摘要记录每份原始报告哈希。目录权限 0700，均被 Git 忽略。若失败，请先看汇总中的 failure，再在本机查看对应日志，不将完整日志或秘密复制到提示词。

## 验收与限制

回归覆盖高危/严重（含未修复）阻断、中低危保留、Unknown/EOL、错误 ImageID、缺包清单、未知等级、受抑制报告、库过期/未来时间、二进制篡改、旧成功结果清理、宿主环境污染与镜像平台/指纹不符。

此检查覆盖 OS 包清单，不覆盖 JRE 二进制本身、应用 JAR/npm 的全部语言依赖、完整源文件许可证、秘密扫描、运行时配置或企业许可决策；原 Maven/npm 检查仍须执行。许可名缺失或 UNKNOWN 均保留待审，不用空许可列表宣称无需履行许可义务。初次四镜像结果见 [第六轮记录](../acceptance/phase-0/round6-image-audit-2026-11-14.md)，同系列最小补丁及 15 项脚本回归见 [第七轮记录](../acceptance/phase-0/round7-os-patches-2026-11-14.md)。High 172→166，Critical 1/Unknown 14 保留，整体门禁仍失败；不因 6 条可修复发现消失豁免其余条目。

第八轮按真实包清单 SrcName 关联 Debian 供应商：181 次 Critical/High/Unknown 发现对应 11 源包、37 CVE，当前 trixie 均仍受影响；没有找到可直接套用的同系列已修复版本，保持原门禁。详细状态、运行时事实与待审条件见 [剩余漏洞核对](debian-os-triage-2026-11-14.md)。构建和启动完整性另由 stack.sh 核对，镜像扫描本身不替代源码/产物稳定性检查。

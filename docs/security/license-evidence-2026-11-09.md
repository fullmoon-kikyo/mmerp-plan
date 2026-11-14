# 许可证实物核对记录

日期：2026-11-09。范围：已安装 npm 包中的 package.json 声明与随包许可文件，补充自动元数据清单。本文不作企业法务批准，不将缺少 SPDX 标签等同于没有许可，也不将开发用途自动判为无许可义务。

## 元数据与实物

| 包与初始版本 | 扫描标签 | 实际核对 |
|---|---|---|
| spawndamnit 3.0.1 | Unknown | manifest 为 `SEE LICENSE IN LICENSE`；随包存在 LICENSE，包含 MIT 形式的授权、通知保留及责任条款。扫描 Unknown 来自间接声明，不是正文缺失。LICENSE SHA256：`aac99045d4e36ab3b1e2914337620963b56cbac53de280c94f29261a22ab5b0f` |
| zod-defaults 0.1.3 | Unknown | manifest 无 license 字段，当前发布包未找到 LICENSE/NOTICE；表单迁移候选拟移除此依赖，实际是否移除以整合后锁文件与复扫为准 |
| commitlint-plugin-function-rules 5.0.1 | GPL-3.0-or-later | 随包 LICENSE.md 存在；当前仅由 commitlint 配置引用，用途为开发提交检查。保留企业分发方式审查，不自动豁免 |
| @cspell/dict-en-common-misspellings | CC BY-SA 4.0 | 拼写检查工具链；需保留来源和许可审查，不按应用运行库处理 |
| lightningcss、平台二进制 1.32.0 | MPL-2.0 | 构建工具链，随包 LICENSE 存在；是否修改、如何分发与通知留存需结合实际产物确认 |

初始发布包文件名、大小和 SHA256 证据保存在忽略的 `.local/license-evidence-round2.json`，不含机器绝对路径或凭证。版本/包集在本轮依赖整合后需要重新列示；旧证据作为历史快照保留，不直接覆盖自动扫描标签。

## 当前用途边界

spawndamnit 经 changesets 等开发工具引入；commitlint 与 cspell 是开发检查；lightningcss 用于 CSS 构建。这里是源码/依赖图用途判断，不是最终浏览器产物 SBOM 或企业许可证结论。运行产物、开发环境再分发和第三方通知仍应分别核对。

后续依赖/许可证整体结论见 [dependency-review.md](dependency-review.md)，阶段退出状态以实际验收记录为准。

## 第二轮整合后复核

新锁与许可证清单中已无 zod-defaults；Unknown 仅余 spawndamnit。其余上述开发/构建用途待审条目继续保留。最新自动清单位于 `.local/frontend-licenses-round2.json`，扫描标签仍有 22 类；不将包移除当作其历史许可问题已经获批。

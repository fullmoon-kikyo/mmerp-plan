# 系统底座复用映射（S1-02）

日期：2026-11-15。来源：负责人要求系统设置、部门管理、角色权限优先复用若依或成熟 ERP 底座，并可借鉴本机 agent-project。本文记录已检查的上游实现和适配边界；功能实际完成及验证状态以 S1-02 验收记录为准，不把上游功能清单当作新系统已交付。

## 选用方式

采用若依成熟的角色、授权、部门树与参数管理功能设计，按功能逐项适配到当前 system 模块。继续使用已验证的 Boot 4、MyBatis-Flex/JDBC、PostgreSQL、Sa-Token/Valkey 和 Vben web-naive；复用现有 Erp 页面母版和组件。无需安装另一个应用、增加服务端口或引入其整套工作流、租户、代码生成与运维平台。

上游当前已经提供 Boot 4 版本，兼容评估不能以“若依不支持 Boot 4”为理由。真正需要适配的是 ORM/SQL、鉴权上下文、数据范围、统一契约和 UI 组件：

| 对照来源 | 已核对技术差异 | 本项目处理 |
|---|---|---|
| RuoYi-Vue | master 为 Boot 4；Spring Security/JWT、普通 MyBatis/PageHelper；官方 Vue3 前端为 Element Plus | 使用成熟功能及规则，不替换当前认证、ORM、分页或 Naive UI |
| RuoYi-Vue-Plus | 6.X 为 Boot 4、Sa-Token 1.46、MyBatis-Plus；带租户/权限插件及大量 common 依赖 | 优先参考角色授权/参数服务；只移植当前闭环所需逻辑，使用现有 JDBC/Flex 和 PostgreSQL 约束 |
| ruoyi-plus-vben5 | 上游关联的 Vben5 前端目前使用 Antdv-next | 复用页面信息结构，不能作为 Naive 页面的即插即用组件 |
| 本机 agent-project | 单独由旧系统评估记录核对 Django/dvadmin、Element Plus、fast-crud 的实际模块 | 参考已实现交互和验收规则，不把其数据库、权限 Provider 或旧技术栈直接移入新系统 |

## 固定来源

本次检查使用只读固定快照，未加入运行依赖：

- RuoYi-Vue：`4e14bfa603015ed5a372f7ae29531e745e5b5f57`（查询时 HEAD）；[固定 POM](https://github.com/yangzongzhuan/RuoYi-Vue/blob/4e14bfa603015ed5a372f7ae29531e745e5b5f57/pom.xml)。也核对发布标签 v3.9.2 指向 `0e2d75c23c0d7a1fa85f660f06a59a4dd1ba14c0`，本次源码规则以明确列出的 HEAD 为准。
- RuoYi-Vue-Plus：`835246ebeb7b70ee9b5c9b8dd20c935f736be4d2`（查询时 6.X HEAD）；[固定 POM](https://github.com/dromara/RuoYi-Vue-Plus/blob/835246ebeb7b70ee9b5c9b8dd20c935f736be4d2/pom.xml)。不据此自动升级本项目依赖版本。
- [官方 RuoYi-Vue 功能说明](https://github.com/yangzongzhuan/RuoYi-Vue)、[Plus 功能与架构说明](https://github.com/dromara/RuoYi-Vue-Plus)、[关联 Vben5 前端](https://github.com/imdap/ruoyi-plus-vben5)。

可变分支网页缓存与固定源码可能不同；规则核对优先固定提交文件，不把网页显示的旧内容混用为同一快照。

## 角色、权限与人员授权

参考 [Plus SysRoleServiceImpl](https://github.com/dromara/RuoYi-Vue-Plus/blob/835246ebeb7b70ee9b5c9b8dd20c935f736be4d2/ruoyi-modules/ruoyi-system/src/main/java/org/dromara/system/service/impl/SysRoleServiceImpl.java) 的唯一性、内置管理员保护、关联替换和已分配保护。

| 成熟功能/规则 | 当前适配要求 |
|---|---|
| 角色名称与权限标识独立唯一 | 数据库唯一约束兜底并发，不仅依赖提交前查询 |
| 内置管理员角色受保护，不能占用保留标识 | 保留受控初始化管理员；普通可编辑角色不得创建或替换管理员身份 |
| 角色权限与人员角色关联分开管理 | 角色权限编辑、用户多角色分配均经受权命令；关联更新与审计同一事务 |
| 已分配角色不能删除；该快照也拒绝停用已分配角色 | 如本项目采用此规则须写入领域与验收；若支持停用即撤权限，明确为适配差异并验证已有会话 |
| 上游人员授权不允许修改当前登录者自己的角色 | 保留防自授权/自锁保护或使用更严格的管理员委派范围；不能单凭前端按钮隐藏防越权 |
| 上游角色关联变化发布在线用户清理事件 | 当前可采用每请求从 PostgreSQL 读取有效权限，保证下一请求生效；若如此属于适配方式，不能声称沿用上游踢出登录的行为 |

2026-11-18 按负责人指令更新：现行系统取消多车间，按有效角色权限控制菜单、页面、操作和 API。上游的租户、全部部门、本部门及下级等范围不自动移植为本项目数据分区；部门仅为组织归属。权限码使用本项目 `模块:业务:动作` 格式，审批仍校验实际受派人及单据规则。此前车间授权约定由 [ADR-030](../adr/ADR-030-role-only-access.md) 替代。

授权目录只列已实现的 API 动作，不预生成库存发布、MRP、APS、MES 等未交付业务权限，不为了底座完整性造全模块空壳。

## 参数设置

参考 [Plus SysConfigServiceImpl](https://github.com/dromara/RuoYi-Vue-Plus/blob/835246ebeb7b70ee9b5c9b8dd20c935f736be4d2/ruoyi-modules/ruoyi-system/src/main/java/org/dromara/system/service/impl/SysConfigServiceImpl.java)。采用参数键唯一、分页查询、受权修改、内置参数保护及实际读取生效的闭环。

- key 唯一由 PostgreSQL 保证，重复请求返回明确冲突。
- 参数值有明确类型和校验；已有参数页面不能成为任意 JSON/SQL/脚本配置入口。
- 首批只接入实际页面使用的非凭证配置，不把数据库连接、密码、Token 或运行密钥放进参数表/前端。
- 上游改键时清理旧键缓存；当前如不引入缓存，直接读取数据库即可，不为复用而新增缓存框架。
- 有实际消费者和验证结果后再登记为已完成；仅能 CRUD 一行未使用的参数不等于系统设置已生效。

## 部门管理

参考 [Plus SysDeptController](https://github.com/dromara/RuoYi-Vue-Plus/blob/835246ebeb7b70ee9b5c9b8dd20c935f736be4d2/ruoyi-modules/ruoyi-system/src/main/java/org/dromara/system/controller/system/SysDeptController.java) 与 [SysDeptServiceImpl](https://github.com/dromara/RuoYi-Vue-Plus/blob/835246ebeb7b70ee9b5c9b8dd20c935f736be4d2/ruoyi-modules/ruoyi-system/src/main/java/org/dromara/system/service/impl/SysDeptServiceImpl.java)。

采用树形展示、同父名称唯一、有效父级校验，以及子部门/人员引用保护。上游页面会排除自身和后代作为候选父级，Controller 显式拒绝自身；移植时还须在服务端检测任意深度后代，防止绕过 UI 形成循环。并发移动时也须保持树不变量，不能只在无锁查询后更新父级。

当前已确认用户归属一个部门，部门与访问权限分开维护。取消车间功能后，不通过部门树自动授予其他功能或模拟车间隔离。沿用部门树和引用保护，继续推进审批、物料等具体业务。

## 许可证与迁移纪律

核对 [RuoYi MIT](https://github.com/yangzongzhuan/RuoYi-Vue/blob/4e14bfa603015ed5a372f7ae29531e745e5b5f57/LICENSE) 与 [Plus MIT](https://github.com/dromara/RuoYi-Vue-Plus/blob/835246ebeb7b70ee9b5c9b8dd20c935f736be4d2/LICENSE)。复制或实质改编代码时保留对应版权和完整许可，并在第三方来源清单写明文件、提交和改动；不将上游整套依赖许可视为已审查。

仅参考行为而独立适配时如实写“规则/交互借鉴”；只有实际导入并适配的代码才写“代码复用”。现有 V1～V4 迁移不改写，新结构使用后续 Flyway，契约与生成客户端同步，权限/并发/事务回归以本项目实际执行为准。

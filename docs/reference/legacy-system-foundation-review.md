# agent-project 系统底座复用核对

日期：2026-11-15。只读检查；未执行旧项目测试、未修改原项目或主工作区、未读取环境密钥。

## 结论

`/home/crazy/agent-project` HEAD `eccd06692ff257e487911b5522037adb33bdafb5`，工作区干净。未找到适用 AGENTS.md（项目内及父级 /home/crazy、/home、/ 均检查）。这是 DVAdmin 衍生的 Django/DRF + Vue/Element Plus/fast-crud 项目，部门/角色/配置模块均有实际后端和页面，不是占位菜单。可以立即沿用成熟功能清单、页面流程、权限分解方式和验收案例；不能把 Python/Element Plus 源码直接接入 Java25/Boot4/Sa-Token/PostgreSQL/Vben-Naive。

仅发现 `web/LICENSE` 明确 MIT，Copyright DVAdmin,hugedream；未找到项目根或后端同等许可证覆盖文件。前端如直接复制实质源码应保留许可与版权，不应以该文件认定全部后端版权范围。当前可先按用户授权借鉴自己旧项目的行为设计，不引入源代码包和新依赖，不需要把许可证讨论变成开发阻断。

## 可直接采用的成熟模块契约

### 部门

来源：
- `backend/dvadmin/system/models.py:130` Dept：名称、唯一标识 key、parent、自定义排序、负责人、状态；Users.dept 单所属部门，Users.manage_dept 管理部门多选。
- `backend/dvadmin/system/views/dept.py`：列表、创建/编辑、父子查找、按 sort 排序、上移/下移、部门人员统计。
- `web/src/views/system/dept/index.vue`：左树右人员/信息面板；`components/DeptTreeCom`、`DeptFormCom`、`DeptUserCom`；新增/编辑抽屉、删除确认、上级树选择、名称/标识必填。

本轮可直接沿用的最小验收：建立根/子部门，按序展示，编辑名称/上级；用户所属部门单选；上级不存在/自身/后代拒绝；存在子部门或人员引用时不物理删除；编辑带版本冲突检查。后四条是新项目必须补足的正确性要求，不是旧项目已验证行为。部门只表达组织归属，不能默认为车间授权或授予所有子部门生产数据；继续使用已确认的 sys_user_workshop。

### 角色/权限

来源：
- `models.py:13` Role：name、唯一 key、sort、status；`Users.role` 多对多；`RoleMenuPermission`、`RoleMenuButtonPermission` 分开存储菜单/按钮。
- `views/role.py`：CRUD、已授权/未授权用户查询、角色增加/移除用户；name/key 搜索，分页。
- `views/role_menu.py` / `role_menu_button_permission.py`：菜单勾选、按钮勾选、批量授权，按钮可带数据范围。
- `web/src/views/system/role/crud.tsx`：角色列表、编辑、用户授权入口、权限配置入口；`components/RoleDrawer.vue` 菜单树 + 接口/字段权限 + 角色用户。
- `docs/system/permissions.md`、`services/erp_menu_sync.py`：集中维护菜单/按钮目录，幂等同步；`services/menu_cache.py`：缓存按用户/角色集合/语言及版本隔离，授权变动使缓存失效。

本轮建议直接采用：角色唯一编码+名称+启用状态；用户多角色；从现有服务器权限码目录勾选角色权限；保存角色-权限和用户-角色作为整体事务；服务端每次解析实际有效权限，普通用户无法自授管理权；菜单/按钮可见性与 API 同源；角色权限收回后已有会话下一请求失去对应能力；超级初始化管理员保留稳定恢复能力，不能被普通角色配置锁出。

旧权限字符串如 role:Create 不符合新项目 `模块:业务:动作`，不能照搬。旧部门数据范围含本人、本部门、本部门及下级、全部、自定义，这些不自动覆盖新项目显式多车间授权。字段级权限和任意动态菜单编辑可以后续按实际业务开启，不需在进入物料前移植全部细节。

### 系统设置

来源：
- `models.py:559` SystemConfig：parent 分组、title/key、JSON value、sort/status、控件类型、校验、options、关联表配置；`save/delete` 刷新配置缓存。
- `views/system_config.py`：分组/条目 CRUD、批量保存、初始化公开配置与后端专用配置过滤。
- `web/src/views/system/config/index.vue`：分组标签页、增加组/条目抽屉、动态表单；`components/formContent.vue` 等实现。

本轮建议采用成熟的“分组设置 + 显式白名单字段 + 校验 + 保存后读取生效 + 审计”交互。先落地真正被 UI 消费的系统名称/展示设置等少量参数；秘密、数据库/缓存连接继续由部署配置维护。不要为了复制通用配置引擎引入任意表反射、可执行校验表达式、大 JSON 配置 DSL 或没有消费者的空配置表。

## 旧实现不能直接当保证的部分

- Dept.parent 为 CASCADE 且 db_constraint=False；创建/更新序列化器没有发现后代循环防护，递归函数也无 visited 集合。不能直接沿用删除/循环语义。
- Dept 列表对每个节点分别算人员/子节点，存在 N+1；新代码适合 CTE/一次查询聚合，不能机械翻译。
- Role.name 唯一只在 Serializer 校验，DB 仅 key 唯一；授权一部分接口只有 IsAuthenticated，权限细节不宜直接照搬。
- 角色按钮批量保存同时删除/新增但未见事务包裹，data_range/dept 更新也不完整；新项目应以事务+版本校验明确替换语义。
- SystemConfig.save_content 遍历分别保存，未见全量校验后的事务；根 key 唯一依赖查询，不等同 PostgreSQL 空父级唯一约束。旧结构允许任意关联 model，不适合直接带入新模块边界。
- 现有 `backend/dvadmin/system/tests.py` 仅发现 7 个测试，覆盖 ERP 菜单同步/路由别名和缓存版本/语言；未发现部门循环/引用保护、角色授权回滚或系统配置原子保存的业务测试。`web/tests/i18n/{dept,role,config}.spec.ts` 是页面中英文无翻译警告检查，不证明业务正确。本次未运行这些测试。

## 给主实现的优先级

1. 保留现有 S1-01，增加角色/权限目录/用户角色分配，用成熟模式替换“管理员/普通人”二分；后续 Material/审批可以直接声明权限码。
2. 部门树与人员归属作为组织维度独立实现，不耦合车间；如本轮部门/车间业务关系尚待确认，先保留独立，不推测自动授权。
3. 系统设置只交付已接入消费者的基本外观参数；通用动态配置、字段权限、任意菜单设计器延后，不让系统底座成为无尽项。
4. 以旧系统的功能清单和操作流程冻结验收，新增数据库约束、版本和事务测试；不把旧测试次数或多轮打磨作为本项目新版本的通过证据。

# ERP/MES UI 开发与组件标准

> **版本：V1.0**\
> **配套文件：`ui-design-spec.md` V1.1**\
> **适用对象：AI 编码助手、前端开发人员、代码审查人员**\
> **目标：让不同批次、不同 AI、不同开发人员交付的页面保持一致。**

------------------------------------------------------------------------

## 1. 文档职责

`ui-design-spec.md`
规定视觉与交互设计总纲；本文件规定如何把总纲落实到前端代码、公共组件和页面模板。

本文件重点约束：

-   Design Tokens 的代码化方式。
-   公共组件的职责、输入输出和行为。
-   页面母版的组合方式。
-   业务页面的开发边界。
-   AI 开发流程和验收要求。

### 1.1 技术边界

本规范面向 Vue 3 前端项目，建议采用：

-   Vue 3 Composition API。
-   TypeScript。
-   单文件组件（SFC）。
-   项目已经确定的基础 UI 组件库。

**基础 UI 组件库以 ERP/MES 总体技术方案最终选型为准。**
本规范不擅自指定或替换底层组件库。无论底层采用哪一种，业务页面必须通过
`Erp*` 公共组件使用，不允许在业务模块中直接混搭多个 UI 组件库。

如果项目已经确定了其他前端技术细节，应保留本规范的组件职责、视觉规则和交互约束，只调整适配层，不改变用户体验基线。

------------------------------------------------------------------------

## 2. 强制开发原则

以下规则属于硬性约束：

1.  **先选页面母版，再写业务页面。** 不允许从空白页面重新设计常规 CRUD
    页面。
2.  **先查公共组件，再决定是否新建。** 已有组件能够满足需求时必须复用。
3.  **视觉数值只能来自 Tokens。**
    业务页面不得随意写颜色、字号、间距、圆角和阴影。
4.  **业务页面不得直接依赖底层 UI 库的专有细节。** 统一通过 `Erp*`
    包装组件或项目约定的适配层。
5.  **同一业务动作只有一种交互方式。**
    例如删除、发布、审批等行为不能在不同模块采用不同确认机制。
6.  **业务状态必须来自统一状态映射。** 不得在页面中散落硬编码颜色。
7.  **页面状态必须完整。**
    加载、空数据、无结果、错误、无权限、提交中等状态不能遗漏。
8.  **公共组件修改必须考虑全局影响。**
    修改前检索全部调用方，修改后执行回归。
9.  **不得用静态假数据冒充真实业务功能。**
    原型数据必须明确标注，接口未完成时不得宣称功能已完成。
10. **不得擅自改变全局导航、页签、主题或页面框架。**

------------------------------------------------------------------------

## 3. 建议目录结构

以下是建议结构，实际目录可按现有项目组织方式调整，但职责边界应保持一致。

``` text
src/
├── styles/
│   ├── tokens.css              # 全局 Design Tokens
│   ├── reset.css               # 基础样式重置
│   ├── theme.css               # 主题映射
│   └── index.css               # 样式入口
│
├── components/
│   └── erp/
│       ├── ErpPageShell/
│       ├── ErpPageHeader/
│       ├── ErpStandardSearchBar/
│       ├── ErpActionToolbar/
│       ├── ErpDataTable/
│       ├── ErpTreeTableLayout/
│       ├── ErpStatusTag/
│       ├── ErpRowActions/
│       ├── ErpPaginationBar/
│       ├── ErpEmptyState/
│       ├── ErpDetailDrawer/
│       └── ErpFormDialog/
│
├── layouts/
│   ├── AdminLayout.vue
│   └── WorkbenchLayout.vue
│
├── templates/
│   ├── StandardListTemplate.vue
│   ├── TreeWorkspaceTemplate.vue
│   ├── MasterDetailTemplate.vue
│   ├── DashboardTemplate.vue
│   └── GanttWorkspaceTemplate.vue
│
├── composables/
│   ├── useErpTable.ts
│   ├── useErpSearch.ts
│   ├── useErpSelection.ts
│   └── useErpPageState.ts
│
└── modules/
    ├── material/
    ├── bom/
    ├── process/
    ├── production/
    ├── equipment/
    ├── warehouse/
    └── aps/
```

目录名可按项目实际命名规范调整；禁止把所有公共组件、业务组件和页面逻辑混放在一个目录。

------------------------------------------------------------------------

## 4. Design Tokens 代码规范

### 4.1 CSS Variables

建议在 `src/styles/tokens.css` 中集中定义：

``` css
:root {
  /* Brand */
  --erp-color-primary: #3986FF;
  --erp-color-primary-hover: #5B9CFF;
  --erp-color-primary-active: #236EDB;
  --erp-color-primary-soft: #EAF2FF;

  /* Surface */
  --erp-color-page-bg: #F5F7FB;
  --erp-color-surface: #FFFFFF;
  --erp-color-border: #E5EAF2;

  /* Text */
  --erp-color-text-primary: #182033;
  --erp-color-text-secondary: #687386;
  --erp-color-text-muted: #98A2B3;

  /* Semantic */
  --erp-color-success: #16A34A;
  --erp-color-warning: #D97706;
  --erp-color-danger: #DC2626;
  --erp-color-info: #3986FF;

  /* Spacing: 4px base */
  --erp-space-1: 4px;
  --erp-space-2: 8px;
  --erp-space-3: 12px;
  --erp-space-4: 16px;
  --erp-space-5: 20px;
  --erp-space-6: 24px;
  --erp-space-8: 32px;

  /* Radius */
  --erp-radius-control: 6px;
  --erp-radius-card: 8px;
  --erp-radius-dialog: 10px;
  --erp-radius-login: 22px;

  /* Layout */
  --erp-sidebar-width: 220px;
  --erp-sidebar-collapsed-width: 64px;
  --erp-header-height: 60px;
  --erp-tabs-height: 42px;
  --erp-page-padding: 12px;

  /* Table */
  --erp-table-header-height: 40px;
  --erp-table-row-height: 48px;
  --erp-table-row-height-compact: 40px;

  /* Typography */
  --erp-font-size-xs: 12px;
  --erp-font-size-sm: 13px;
  --erp-font-size-base: 14px;
  --erp-font-size-lg: 16px;
  --erp-font-size-title: 20px;

  /* Motion */
  --erp-motion-fast: 160ms;
  --erp-motion-normal: 200ms;
}
```

### 4.2 Tokens 使用规则

-   业务页面优先引用 CSS Variables。
-   组件内部允许根据 Tokens 派生局部样式，不允许另起一套视觉数值。
-   第三方图表和甘特图必须映射到相同语义色。
-   主题切换通过覆盖 CSS Variables 实现。
-   禁止通过大范围 `!important` 覆盖全局组件样式。
-   新增 Token 必须同步更新 `ui-design-spec.md` 和本文件。

------------------------------------------------------------------------

## 5. 公共组件清单与职责

第一批公共组件按以下优先级建设：

  优先级   组件                     主要职责
  -------- ------------------------ --------------------------------------------------
  P0       `ErpPageShell`           统一页面容器和内容间距
  P0       `ErpStandardSearchBar`   统一查询条件、搜索、重置和高级筛选
  P0       `ErpActionToolbar`       统一页面级操作按钮
  P0       `ErpDataTable`           统一数据表格、选择、固定列和加载状态
  P0       `ErpPaginationBar`       统一分页
  P0       `ErpStatusTag`           统一状态标签和语义颜色
  P0       `ErpRowActions`          统一行内操作图标按钮
  P1       `ErpTreeTableLayout`     统一左树右工作区
  P1       `ErpEmptyState`          统一空数据、无结果、无权限等状态
  P1       `ErpDetailDrawer`        统一详情抽屉
  P1       `ErpFormDialog`          统一新增、修改表单弹窗
  P2       页面模板                 标准列表、树工作区、主从编辑、工作台、甘特工作区

公共组件应保持单一职责。复杂业务逻辑放在业务模块或 composable 中，不把
BOM、工艺、采购等领域逻辑塞入通用组件。

------------------------------------------------------------------------

## 6. 公共组件接口约定

以下接口是建议的组件契约。具体 TypeScript
类型可根据项目实际数据结构完善，但命名、职责和行为应保持一致。

### 6.1 ErpPageShell

**职责：** 统一页面内容容器、页面边距和页面级布局。

建议 Props：

  属性               类型        默认值   说明
  ------------------ ----------- -------- --------------------------------
  `title`            `string`    ---      页面标题
  `description`      `string`    ---      页面说明
  `contentPadding`   `boolean`   `true`   是否应用标准内边距
  `fullHeight`       `boolean`   `true`   是否占满可用高度
  `gap`              `number`    `12`     页面模块间距，必须使用标准档位

建议 Slots：

-   `header`：页面标题区。
-   `actions`：页面级操作区。
-   `default`：页面主体。
-   `footer`：页面底部内容。

规则：

-   页面不重复创建全局导航和页签。
-   页面高度应适配主内容区，避免整页出现不必要的双重滚动条。
-   标准列表页的搜索卡片和数据卡片由主体内容组合，不强制所有页面再套额外卡片。

### 6.2 ErpStandardSearchBar

**职责：** 统一搜索条件、常用条件展示、高级筛选、搜索和重置。

建议 Props：

  属性                    类型                        默认值    说明
  ----------------------- --------------------------- --------- ------------------
  `modelValue`            `Record<string, unknown>`   `{}`      查询条件
  `fields`                `SearchField[]`             `[]`      查询字段配置
  `defaultVisibleCount`   `number`                    `4`       默认展示字段数
  `collapsible`           `boolean`                   `true`    是否支持高级筛选
  `loading`               `boolean`                   `false`   查询中状态

建议 Events：

-   `update:modelValue`
-   `search`
-   `reset`
-   `expand-change`

`SearchField` 建议结构：

``` ts
interface SearchField {
  prop: string;
  label: string;
  type: 'input' | 'select' | 'date' | 'dateRange' |
        'number' | 'remoteSelect' | 'custom';
  placeholder?: string;
  options?: Array<{ label: string; value: string | number }>;
  clearable?: boolean;
  visible?: boolean;
  advanced?: boolean;
  span?: number;
}
```

规则：

-   搜索按钮和重置按钮位置固定在查询区域右侧或末端。
-   回车可触发搜索，但多行输入框内回车不得误触发。
-   重置必须恢复默认查询值，而不只是清空当前控件。
-   高级筛选展开后不能改变搜索按钮的语义和位置。
-   日期范围的开始、结束值及提交格式必须由业务接口约定统一。

### 6.3 ErpActionToolbar

**职责：** 统一页面级操作按钮及批量操作状态。

建议 Props：

  属性               类型                默认值    说明
  ------------------ ------------------- --------- ------------------
  `actions`          `ToolbarAction[]`   `[]`      操作配置
  `selectionCount`   `number`            `0`       当前选中数量
  `compact`          `boolean`           `false`   紧凑模式
  `loadingAction`    `string`            ---       当前执行中的操作

`ToolbarAction` 建议结构：

``` ts
interface ToolbarAction {
  key: string;
  label: string;
  icon?: string;
  type?: 'primary' | 'default' | 'danger' | 'success';
  permission?: string;
  requiresSelection?: boolean;
  minSelection?: number;
  maxSelection?: number;
  confirm?: boolean;
  disabled?: boolean;
  hidden?: boolean;
}
```

建议 Events：

-   `action`：返回被触发的 action key 和当前选择数据。

规则：

-   默认按钮顺序：新增、修改、删除、导入、导出。
-   高频主操作直接显示，低频操作可放入更多菜单。
-   批量操作必须根据选中数量启用或禁用。
-   权限控制在按钮展示和后端接口两端都必须执行，前端隐藏不能替代后端鉴权。
-   危险操作的确认内容由业务模块提供具体影响说明。

### 6.4 ErpDataTable

**职责：** 统一数据表格的外观、选择、固定列、加载状态和空状态。

建议 Props：

  属性           类型                       默认值      说明
  -------------- -------------------------- ----------- ----------------
  `rows`         `unknown[]`                `[]`        当前页数据
  `columns`      `ErpTableColumn[]`         `[]`        列配置
  `rowKey`       `string`                   `id`        唯一行标识
  `loading`      `boolean`                  `false`     加载状态
  `selectable`   `boolean`                  `false`     是否允许选择
  `size`         `'default' \| 'compact'`   `default`   行高模式
  `border`       `boolean`                  `true`      是否显示细边框
  `height`       `number \| string`         ---         表格高度
  `emptyType`    `string`                   `no-data`   空状态类型

`ErpTableColumn` 建议结构：

``` ts
interface ErpTableColumn {
  prop?: string;
  label: string;
  width?: number | string;
  minWidth?: number | string;
  fixed?: 'left' | 'right';
  align?: 'left' | 'center' | 'right';
  sortable?: boolean;
  searchable?: boolean;
  ellipsis?: boolean;
  formatter?: (row: unknown) => string;
  slot?: string;
}
```

建议 Events：

-   `selection-change`
-   `sort-change`
-   `row-click`
-   `row-dblclick`
-   `cell-action`

规则：

-   普通表格默认表头 40px、行高 48px；高密度场景使用 40px 紧凑行高。
-   操作列固定右侧，宽度按实际操作数量设置，不允许按钮换行。
-   选择列固定左侧。
-   物料编码、工单号等关键字段可配置等宽数字或等宽字体。
-   超长文本默认省略并提供 Tooltip；不允许任意撑宽整张表格。
-   服务端分页、排序和筛选由业务层负责请求，表格组件负责发出事件。
-   大数据量必须使用虚拟滚动或服务端分页，不能一次性渲染无上限数据。
-   表格组件不负责决定业务权限，也不直接调用业务 API。

### 6.5 ErpPaginationBar

**职责：** 统一分页位置、页码、每页条数和总数展示。

建议 Props：

-   `currentPage: number`
-   `pageSize: number`
-   `total: number`
-   `pageSizes: number[]`，默认 `[10, 20, 50, 100]`
-   `disabled?: boolean`

建议 Events：

-   `update:currentPage`
-   `update:pageSize`
-   `change`

规则：

-   固定放置在数据卡片底部。
-   数据量较少时仍保持稳定位置。
-   页码或每页条数变化后，由业务层重新请求数据。
-   切换查询条件时是否回到第一页必须统一，默认回到第一页。

### 6.6 ErpStatusTag

**职责：** 统一业务状态标签的颜色、圆角和文字表现。

建议 Props：

-   `status: string`
-   `label?: string`
-   `size?: 'small' | 'default'`
-   `showIcon?: boolean`

建议语义映射：

  语义类型       颜色   示例
  -------------- ------ ------------------------
  `success`      绿色   已完成、已入库、已通过
  `processing`   蓝色   执行中、审批中、已提交
  `warning`      橙色   待审核、临期、待处理
  `danger`       红色   异常、超期、失败、作废
  `neutral`      灰色   草稿、停用、未知

规则：

-   状态文字必须可见。
-   状态到语义类型的映射集中维护。
-   不允许业务页面传入任意 HEX 色值。
-   业务状态字典与视觉语义映射分离，避免状态名称变化时到处修改样式。

### 6.7 ErpRowActions

**职责：** 统一表格行内图标操作。

建议 Props：

-   `actions: RowAction[]`
-   `maxVisible?: number`，默认 3
-   `row: unknown`
-   `size?: 'small' | 'default'`

`RowAction` 建议结构：

``` ts
interface RowAction {
  key: string;
  label: string;
  icon: string;
  danger?: boolean;
  permission?: string;
  disabled?: boolean;
  confirm?: boolean;
}
```

规则：

-   所有图标按钮必须提供 Tooltip 和可访问名称。
-   默认最多直接展示 3 个常用操作，其余放入更多菜单。
-   删除、作废等危险操作使用危险语义色并二次确认。
-   操作列宽度必须稳定，禁止图标按钮换行。

### 6.8 ErpTreeTableLayout

**职责：** 统一左侧资源树与右侧业务区的布局和联动。

建议 Props：

-   `treeData`
-   `selectedKey`
-   `treeWidth`，默认 260
-   `minTreeWidth`，默认 236
-   `maxTreeWidth`，默认 420
-   `loading`
-   `lazy`
-   `nodeKey`，默认 `id`

建议 Events：

-   `node-select`
-   `node-expand`
-   `tree-width-change`
-   `refresh`

建议 Slots：

-   `tree-header`
-   `tree-toolbar`
-   `tree-node`
-   `default`：右侧业务工作区
-   `tree-footer`

规则：

-   左侧宽度可拖动调整、可折叠。
-   用户宽度偏好可以持久化，但必须限制最小和最大值。
-   选中节点样式统一。
-   大型树支持懒加载和虚拟滚动。
-   树节点变更只更新必要分支。
-   小于 1100px 时允许切换为抽屉式树面板。

### 6.9 ErpEmptyState

**职责：** 统一空数据、无查询结果、未选择节点、无权限和错误状态。

建议 `type`：

-   `no-data`
-   `no-result`
-   `no-selection`
-   `no-permission`
-   `error`

建议 Props：

-   `type`
-   `title`
-   `description`
-   `actionText`
-   `loading`

建议 Events：

-   `action`

规则：

-   不同状态使用不同文案，不得所有情况都显示"暂无数据"。
-   无查询结果应提供清除筛选或重置条件入口。
-   未选择节点应提示用户先选择左侧节点。
-   无权限状态不得显示可能误导用户的新增、修改入口。
-   插画应轻量、克制，不能抢占业务内容。

### 6.10 ErpDetailDrawer

**职责：** 统一详情查看和上下文内快速编辑抽屉。

建议 Props：

-   `modelValue: boolean`
-   `title: string`
-   `width?: number | string`
-   `mode?: 'view' | 'edit'`
-   `loading?: boolean`
-   `confirmLoading?: boolean`

建议 Events：

-   `update:modelValue`
-   `confirm`
-   `cancel`

建议 Slots：

-   `default`
-   `footer`

规则：

-   标题、内容、底部按钮区域统一。
-   详情模式默认只读。
-   编辑模式必须有明确保存和取消入口。
-   关闭时存在未保存变更，应按业务规则提醒。
-   抽屉不适合承载复杂多步骤业务流程；复杂编制使用独立页面。

### 6.11 ErpFormDialog

**职责：** 统一基础信息新增、修改弹窗。

建议 Props：

-   `modelValue: boolean`
-   `title: string`
-   `size?: 'small' | 'default' | 'large' | 'xlarge'`
-   `loading?: boolean`
-   `submitText?: string`
-   `cancelText?: string`

建议 Events：

-   `update:modelValue`
-   `submit`
-   `cancel`

建议 Slots：

-   `default`
-   `footer`

规则：

-   弹窗宽度只能使用统一档位。
-   底部按钮顺序统一：主操作在右侧优先位置，取消在其旁边；全系统保持同一排列规则。
-   提交中禁用重复提交。
-   校验失败定位到字段。
-   表单内容较长时只滚动内容区，不滚动整个弹窗外框。

------------------------------------------------------------------------

## 7. 页面模板标准

### 7.1 StandardListTemplate

组合：

-   `ErpPageShell`
-   `ErpStandardSearchBar`
-   `ErpActionToolbar`
-   `ErpDataTable`
-   `ErpPaginationBar`

适用于绝大多数 CRUD 页面。

### 7.2 TreeWorkspaceTemplate

组合：

-   `ErpPageShell`
-   `ErpTreeTableLayout`
-   右侧可组合查询栏、工具栏、表格或详情面板。

适用于 BOM、分类、设备层级和组织结构。

### 7.3 MasterDetailTemplate

组合：

-   页面基本信息区域。
-   明细表格。
-   统一底部操作区。
-   业务状态和版本信息。

适用于 BOM、工艺路线和订单明细。

### 7.4 DashboardTemplate

组合：

-   KPI 卡片。
-   趋势图和分布图。
-   预警和待办。
-   高频功能入口。

图表颜色必须映射到 Tokens，不得每个图表随机生成色板。

### 7.5 GanttWorkspaceTemplate

组合：

-   资源/订单树。
-   甘特图主画布。
-   右侧冲突和调整面板。
-   底部设备能力、工序详情和调整日志。

允许专属交互，但不允许另建一套按钮、字体、状态标签和颜色规范。

------------------------------------------------------------------------

## 8. 表单与表格开发约定

### 8.1 表单

-   标签位置和宽度在同类页面保持一致。
-   必填项标识统一。
-   校验规则在业务层定义，组件负责展示。
-   字段错误必须显示具体原因和修正建议。
-   只读、禁用和不可见是不同状态，不得混用。
-   物料、设备、供应商等关联选择器应复用对应业务选择组件。
-   日期、时间、数量、金额和计量单位的格式必须统一。

### 8.2 表格

-   必须设置稳定的 `rowKey`。
-   默认服务端分页。
-   排序、筛选和分页状态应可恢复。
-   固定列应谨慎使用，避免左右固定列过多压缩内容区。
-   金额、数量、工时等数值列统一对齐方式。
-   长文本省略展示，详情通过 Tooltip 或抽屉查看。
-   空状态、加载状态和错误状态必须统一。
-   行内操作不能因数据变化而改变列宽。

------------------------------------------------------------------------

## 9. 统一交互与反馈规则

  场景       统一行为
  ---------- ------------------------------------
  新增       打开标准表单弹窗或独立业务页
  修改       选中记录后进入编辑态
  删除       二次确认，说明影响范围
  批量删除   显示选中记录数量并确认
  搜索       点击搜索执行，支持约定的回车行为
  重置       恢复默认查询条件并回到第一页
  保存       显示提交中状态，成功后反馈
  发布       二次确认，明确发布范围
  加载       骨架或局部 Loading
  无结果     提供清除条件入口
  网络错误   提供重试入口
  无权限     明确提示权限不足
  版本冲突   提示数据已变化，要求刷新或重新处理

反馈文案统一使用"保存成功""提交成功""已发布"等明确表达，不使用"OK""处理完成啦"等不稳定用语。

------------------------------------------------------------------------

## 10. 权限与业务安全边界

-   前端按钮权限只负责控制可见性和可操作性。
-   后端接口必须独立完成身份、角色、数据范围和操作权限校验。
-   隐藏按钮不代表接口安全。
-   高风险操作必须在前端确认，并由后端再次校验业务状态。
-   不允许在前端硬编码管理员账号、固定用户身份或绕过权限的调试逻辑。
-   导入、导出、批量更新、发布和作废等操作必须记录必要审计信息。

------------------------------------------------------------------------

## 11. 性能与状态管理约定

-   列表查询、排序、筛选和分页默认由服务端处理。
-   大型树采用懒加载和虚拟滚动。
-   大表格避免一次性渲染全部记录。
-   图表和甘特图按需初始化。
-   隐藏页签暂停非必要刷新。
-   组件卸载时清理事件监听、定时器、观察器和图表实例。
-   业务状态与展示状态分离，避免把 UI 临时状态写入业务实体。
-   页面缓存应有数量上限和明确清理策略。
-   不允许为实现局部刷新而无条件刷新整个页面。

------------------------------------------------------------------------

## 12. AI 开发工作流

AI 每次接到 UI 页面开发任务时，必须按以下顺序执行：

### 第一步：理解业务

明确：

-   页面属于哪个业务模块。
-   用户角色和权限。
-   核心业务对象及字段。
-   页面主要操作和风险操作。
-   数据量级及性能要求。

### 第二步：选择页面母版

从以下母版中选择：

-   标准查询列表页。
-   左树右工作区。
-   主从编辑页。
-   工作台/分析页。
-   APS 甘特图工作区。
-   登录页或特殊流程页。

若不属于现有母版，先说明原因和拟采用结构，不得直接自行创造一套风格。

### 第三步：检查公共组件

开发前检索：

-   是否已有相同公共组件。
-   是否已有相同业务选择器。
-   是否已有可复用页面模板。
-   是否已有统一状态映射和格式化函数。

优先复用，确实无法满足时再提出扩展。

### 第四步：实现页面

-   使用 Design Tokens。
-   使用 `Erp*` 公共组件。
-   将业务逻辑放在业务模块。
-   将可复用状态逻辑放在 composable。
-   不在页面中散落硬编码样式。
-   保持接口调用、权限控制和 UI 展示职责清晰。

### 第五步：自检与验收

-   检查加载、空数据、错误、无权限和提交中状态。
-   检查按钮权限和危险操作确认。
-   检查表格选择、分页、排序和固定列。
-   检查 1920×1080、1440×900、1366×768。
-   检查控制台错误、资源泄漏和无必要的重复请求。
-   与已有同类页面进行视觉对比。

------------------------------------------------------------------------

## 13. 可直接复制给 AI 的开发约束提示词

``` text
你正在开发本 ERP/MES 系统的前端页面。必须严格遵守以下约束：

1. 先阅读 `ui-design-spec.md` 和 `ui-development-standards.md`。
2. 先判断业务场景，并选择已有页面母版；禁止自行重新设计全局布局。
3. 开发前检索现有 Erp* 公共组件、页面模板、业务选择器和 composable，优先复用。
4. 所有颜色、字体、间距、圆角、阴影和尺寸只能使用 Design Tokens。
5. 不得在业务页面中直接混用其他 UI 组件库；底层 UI 库通过项目适配层使用。
6. 必须实现加载、空数据、无结果、错误、无权限、提交中等必要状态。
7. 删除、作废、发布、撤销发布、覆盖排产等危险操作必须二次确认。
8. 图标按钮必须有 Tooltip 和可访问名称；表格操作列固定且不能换行。
9. 保留页面查询条件、分页、树展开状态等合理的页面状态。
10. 不得修改全局导航、页签、主题和基础布局，除非任务明确要求并获得确认。
11. 如果现有公共组件不能满足需求，先说明缺口、拟扩展接口和影响范围，再实施。
12. 完成后按 1920×1080、1440×900、1366×768 检查视觉和交互，并报告未完成项。

交付时说明：
- 使用的页面母版；
- 复用的公共组件；
- 新增或修改的组件；
- 涉及的 Design Tokens；
- 已验证的交互；
- 尚未完成或需要后端配合的内容。
```

------------------------------------------------------------------------

## 14. 页面开发验收清单

每个页面提交前逐项检查：

### 结构与视觉

-   [ ] 使用正确的页面母版。
-   [ ] 页面没有重复实现全局导航和页签。
-   [ ] 使用统一 Design Tokens。
-   [ ] 字体、字号、圆角、边框和间距符合规范。
-   [ ] 卡片没有不必要的嵌套。
-   [ ] 页面在三个基准分辨率下布局正常。

### 组件与交互

-   [ ] 优先复用了已有公共组件。
-   [ ] 搜索、重置和高级筛选行为正确。
-   [ ] 表格行高、固定列、操作列符合规范。
-   [ ] 分页、排序和选择行为正确。
-   [ ] 图标按钮有 Tooltip。
-   [ ] 危险操作有二次确认。
-   [ ] 提交中可以防止重复点击。

### 页面状态

-   [ ] 首次加载状态完整。
-   [ ] 无数据状态完整。
-   [ ] 无查询结果状态完整。
-   [ ] 网络错误和重试入口完整。
-   [ ] 无权限状态完整。
-   [ ] 表单校验定位到具体字段。
-   [ ] 版本冲突等业务异常有明确提示。

### 工程质量

-   [ ] 无控制台错误。
-   [ ] 无明显重复请求。
-   [ ] 组件卸载时清理监听和定时器。
-   [ ] 大数据量页面采用分页或虚拟化。
-   [ ] 没有未经批准修改全局样式。
-   [ ] 已记录未完成项和后端依赖。

------------------------------------------------------------------------

## 15. 公共组件建设实施顺序

建议按以下顺序实施，先解决覆盖面最大、复用率最高的组件。

### 阶段 A：基础视觉与框架

1.  `tokens.css`
2.  全局字体、重置样式和主题变量
3.  后台主布局与多页签
4.  `ErpPageShell`
5.  `ErpPageHeader`

### 阶段 B：标准 CRUD 基础组件

1.  `ErpStandardSearchBar`
2.  `ErpActionToolbar`
3.  `ErpDataTable`
4.  `ErpPaginationBar`
5.  `ErpStatusTag`
6.  `ErpRowActions`

完成后先交付一个完整的"物料管理"或"设备管理"示范页面，验证新增、修改、删除、查询、分页、权限和视觉一致性。

### 阶段 C：复杂业务布局

1.  `ErpTreeTableLayout`
2.  `ErpEmptyState`
3.  `ErpDetailDrawer`
4.  `ErpFormDialog`
5.  `TreeWorkspaceTemplate`
6.  `MasterDetailTemplate`

完成后用 BOM 管理和工艺路线管理验证。

### 阶段 D：专用业务工作区

1.  `DashboardTemplate`
2.  `GanttWorkspaceTemplate`
3.  APS 甘特图交互组件
4.  图表与甘特图语义色映射

APS 不应先于基础组件体系建设，否则容易形成独立且难以维护的 UI 分支。

------------------------------------------------------------------------

## 16. 规范变更与版本管理

-   公共组件接口变更必须检查全部调用方。
-   破坏性变更应提供迁移说明。
-   新增 Tokens 必须同步更新设计总纲。
-   公共组件修改必须至少回归一个标准列表页和一个复杂业务页。
-   不允许通过局部覆盖样式掩盖公共组件缺陷。
-   每次发布记录版本、变更点、影响范围和回归结果。

------------------------------------------------------------------------

## 17. 版本记录

  --------------------------------------------------------------------------------------------
  版本                    日期                    变更说明
  ----------------------- ----------------------- --------------------------------------------
  V1.0                    2026-11-08              首次建立 AI 开发约束、Design Tokens
                                                  代码规范、公共组件接口、页面模板和验收流程

  --------------------------------------------------------------------------------------------

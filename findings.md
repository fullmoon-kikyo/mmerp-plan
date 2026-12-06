# RuoYi 复用快速结论

已读主仓库规则、system 领域、UI 规范/总体方案相关约束，浏览官方仓库并取得固定源码。

1. 原版 HEAD 4e14bfa603015ed5a372f7ae29531e745e5b5f57，Plus 6.X HEAD 835246ebeb7b70ee9b5c9b8dd20c935f736be4d2。二者当前已为 Boot4；本项目不能以不支持 Boot4 为理由拒绝复用。
2. Plus SaToken1.46 比原版SpringSecurity更近，然而 MyBatis-Plus/common/tenant 与当前Flex、独立system登录和车间授权不同。关联 Vben5 前端也为 Antdv-next，不能直接当 Naive UI 页面。
3. 角色：name/key各自唯一、保护内置管理员key、已分配拒删/拒停用、禁止改自己的人员角色。关系写入事务化；上游在线用户清理，本项目可换每请求DB权限即时生效并明示差异。
4. 参数：key唯一、内置不可删、改key清旧缓存；本轮优先实际有消费者的非凭证参数。
5. 部门：同父名称唯一、有效父级、子节点/用户引用保护；上游UI排除后代，服务端需补完整循环防护；不推定部门=车间。
6. MIT许可，实质拷贝须保存版权/许可；规则借鉴与代码导入须分开如实记载。

交付 docs/reference/system-foundation-reuse.md 位于本独立工作区，供主负责人整合。sources/ 为只读固定源码核对文件，不建议直接整包提交或加入依赖。

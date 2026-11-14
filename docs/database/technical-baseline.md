# 技术验证数据字典

迁移 V1__init_technical_baseline.sql，与正式主数据隔离，执行后不重写。

- tech_validation_record：BIGINT Identity；正数 workshop_id；非空 title（120）；description（1000）；created/updated_by；TIMESTAMPTZ created/updated_at；非负 version。
- tech_validation_audit：BIGINT Identity；workshop_id；record_id 外键；CREATE/UPDATE；actor_id；TIMESTAMPTZ occurred_at。
- 记录按 workshop_id、id 倒序查询并建立组合索引；记录与审计写入同事务。

不初始化生产账号、车间或库存数据，没有修改既有迁移历史。

后续迁移：V2 为审计查询增加 (workshop_id,record_id,id) 索引；V3 新建 tech_validation_job，含 UUID 唯一请求键、JSONB 类型化版本输入/结果、任务状态、尝试上限、Worker、租约 token/时点、心跳、可领取时点和完成/错误元数据。已执行脚本保持原文，修正通过新增版本完成。

事务配置采用共享 FlexDataSource（一个 Hikari 物理池），JDBC 与 Mapper 使用同一事务资源，Spring JdbcTransactionManager 管理事务，Mapper 使用 SpringManagedTransactionFactory；由身份断言和混合读写回滚测试验证。

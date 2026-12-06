# 旧版分块任务升级处理

旧版本的分块事件没有可靠任务记录。升级时如果有文档保持 `RUNNING`，新调度器无法判断旧进程是否仍在写向量，不能自动重跑。

先停止所有旧版知识服务实例，确认旧分块进程已退出，并备份数据库。应用 `resouces/migrations/2026-12-03-kb-reliable-task.sql` 后，先查询待处理文档：

```sql
SELECT d.id, d.title, d.status
FROM kb_document d
WHERE d.deleted = 0 AND d.status = 'RUNNING'
  AND NOT EXISTS (
      SELECT 1 FROM kb_reliable_task t
      WHERE t.biz_id = d.id AND t.task_type = 'CHUNK_TASK'
        AND t.status IN ('PENDING', 'RUNNING')
  );
```

确认结果只包含已停止的旧任务后，在维护窗口执行：

```sql
UPDATE kb_document d
SET d.status = 'FAILED', d.updated_at = NOW()
WHERE d.deleted = 0 AND d.status = 'RUNNING'
  AND NOT EXISTS (
      SELECT 1 FROM kb_reliable_task t
      WHERE t.biz_id = d.id AND t.task_type = 'CHUNK_TASK'
        AND t.status IN ('PENDING', 'RUNNING')
  );
```

重启新版服务后，对这些文档重新提交分块。不要在旧实例仍运行时执行该更新，否则旧实例可能继续写入向量。

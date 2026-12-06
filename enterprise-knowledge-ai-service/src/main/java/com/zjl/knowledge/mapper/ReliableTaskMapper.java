package com.zjl.knowledge.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import com.zjl.knowledge.entity.ReliableTaskLease;
import java.util.List;

/** 可靠任务租约的原子状态变更。 */
@Mapper
public interface ReliableTaskMapper {
    /** 基于类型和幂等键创建任务；并发重复请求复用已有任务。 */
    @Insert("INSERT INTO kb_reliable_task (id, task_type, biz_id, idempotency_key, status, payload_json, max_retry_count) "
            + "VALUES (#{id}, #{type}, #{bizId}, #{key}, 'PENDING', #{payload}, #{maxRetries}) "
            + "ON DUPLICATE KEY UPDATE id=id")
    int enqueue(@Param("id") long id, @Param("type") String type, @Param("bizId") Long bizId,
                @Param("key") String key, @Param("payload") String payload, @Param("maxRetries") int maxRetries);

    /** 查询同一业务动作的任务 ID。 */
    @Select("SELECT id FROM kb_reliable_task WHERE task_type=#{type} AND idempotency_key=#{key}")
    Long findId(@Param("type") String type, @Param("key") String key);

    /** 查询超时租约快照，最终回收仍由条件更新裁决。 */
    @Select("SELECT id, lock_token AS lockToken FROM kb_reliable_task WHERE status='RUNNING' "
            + "AND task_type IN ('OBJECT_DELETE_TASK', 'VECTOR_DELETE_TASK', 'CHUNK_TASK') "
            + "AND lock_token IS NOT NULL AND COALESCE(heartbeat_at, locked_at) "
            + "< TIMESTAMPADD(SECOND, -#{timeout}, NOW()) ORDER BY heartbeat_at, id LIMIT #{limit} FOR UPDATE SKIP LOCKED")
    List<ReliableTaskLease> findExpired(@Param("timeout") int timeout, @Param("limit") int limit);

    /** 锁住当前租约，确保外部删除期间不会被回收。 */
    @Select("SELECT id, lock_token AS lockToken, task_type AS taskType, payload_json AS payloadJson, stage "
            + "FROM kb_reliable_task WHERE id=#{id} AND status='RUNNING' AND lock_token=#{token} FOR UPDATE")
    ReliableTaskLease lockLease(@Param("id") Long id, @Param("token") String token);

    /** 在分块事务内持久化后续索引同步阶段。 */
    @Update("UPDATE kb_reliable_task SET stage=#{stage}, heartbeat_at=NOW(), updated_at=NOW() "
            + "WHERE id=#{id} AND status='RUNNING' AND lock_token=#{token}")
    int markChunkPrepared(@Param("id") Long id, @Param("token") String token, @Param("stage") String stage);

    /** 查询到期待处理的补偿任务。 */
    @Select("SELECT id FROM kb_reliable_task WHERE status='PENDING' "
            + "AND task_type IN ('OBJECT_DELETE_TASK', 'VECTOR_DELETE_TASK') "
            + "AND (next_retry_at IS NULL OR next_retry_at <= NOW()) ORDER BY created_at, id LIMIT #{limit}")
    List<Long> findDueDeletions(@Param("limit") int limit);

    /** 查询到期待处理的分块任务。 */
    @Select("SELECT id FROM kb_reliable_task WHERE status='PENDING' AND task_type='CHUNK_TASK' "
            + "AND (next_retry_at IS NULL OR next_retry_at <= NOW()) ORDER BY created_at, id LIMIT #{limit}")
    List<Long> findDueChunks(@Param("limit") int limit);

    /** 仅在分块任务耗尽重试且无其他分块任务运行时结束文档状态。 */
    @Update("UPDATE kb_document d JOIN kb_reliable_task t ON t.biz_id=d.id "
            + "SET d.status='FAILED', d.updated_at=NOW() "
            + "WHERE t.id=#{taskId} AND t.task_type='CHUNK_TASK' AND t.status='FAILED' "
            + "AND d.status='RUNNING' AND d.deleted=0 AND NOT EXISTS "
            + "(SELECT 1 FROM kb_reliable_task active WHERE active.biz_id=d.id "
            + "AND active.task_type='CHUNK_TASK' AND active.status IN ('PENDING', 'RUNNING'))")
    int failDocumentForExhaustedChunk(@Param("taskId") Long taskId);

    /** 锁定各文档最新且冷却完成的失败分块任务。 */
    @Select("SELECT t.id, t.biz_id AS bizId FROM kb_reliable_task t "
            + "WHERE t.task_type='CHUNK_TASK' AND t.status='FAILED' "
            + "AND t.error_code IN ('CHUNK_FAILED','RUNNING_TIMEOUT') "
            + "AND t.updated_at < TIMESTAMPADD(MINUTE, -#{cooldown}, NOW()) "
            + "AND NOT EXISTS (SELECT 1 FROM kb_reliable_task newer WHERE newer.biz_id=t.biz_id "
            + "AND newer.task_type='CHUNK_TASK' AND (newer.created_at > t.created_at "
            + "OR (newer.created_at = t.created_at AND newer.id > t.id))) "
            + "ORDER BY t.updated_at, t.id LIMIT #{limit} FOR UPDATE SKIP LOCKED")
    List<ReliableTaskLease> findFailedChunksForRetry(@Param("cooldown") int cooldown, @Param("limit") int limit);

    /** 将持锁的失败分块任务重置为待执行。 */
    @Update("UPDATE kb_reliable_task SET status='PENDING', stage=NULL, retry_count=0, next_retry_at=NULL, updated_at=NOW() "
            + "WHERE id=#{id} AND task_type='CHUNK_TASK' AND status='FAILED'")
    int requeueFailedChunk(@Param("id") Long id);

    /** 检查文档是否已有未完成的分块任务。 */
    @Select("SELECT COUNT(*) FROM kb_reliable_task WHERE biz_id=#{documentId} "
            + "AND task_type='CHUNK_TASK' AND status IN ('PENDING','RUNNING')")
    int countActiveChunks(@Param("documentId") Long documentId);

    /** 冷却后重新尝试失败的删除任务，避免短暂故障永久遗留外部数据。 */
    @Update("UPDATE kb_reliable_task SET status='PENDING', retry_count=0, next_retry_at=NULL, updated_at=NOW() "
            + "WHERE status='FAILED' AND task_type IN ('OBJECT_DELETE_TASK', 'VECTOR_DELETE_TASK') "
            + "AND error_code IN ('DELETE_FAILED', 'RUNNING_TIMEOUT') "
            + "AND updated_at < TIMESTAMPADD(MINUTE, -#{cooldownMinutes}, NOW())")
    int requeueFailedDeletions(@Param("cooldownMinutes") int cooldownMinutes);

    /** 仅领取到期的待执行任务。 */
    @Update("UPDATE kb_reliable_task SET status='RUNNING', locked_by=#{worker}, lock_token=#{token}, "
            + "locked_at=NOW(), heartbeat_at=NOW(), updated_at=NOW() WHERE id=#{id} AND status='PENDING' "
            + "AND (next_retry_at IS NULL OR next_retry_at <= NOW())")
    int claim(@Param("id") Long id, @Param("worker") String worker, @Param("token") String token);

    /** 仅当前租约可刷新心跳。 */
    @Update("UPDATE kb_reliable_task SET heartbeat_at=NOW(), updated_at=NOW() "
            + "WHERE id=#{id} AND status='RUNNING' AND lock_token=#{token}")
    int heartbeat(@Param("id") Long id, @Param("token") String token);

    /** 仅当前租约可提交成功终态。 */
    @Update("UPDATE kb_reliable_task SET status='SUCCESS', locked_by=NULL, locked_at=NULL, "
            + "lock_token=NULL, heartbeat_at=NULL, updated_at=NOW() "
            + "WHERE id=#{id} AND status='RUNNING' AND lock_token=#{token}")
    int complete(@Param("id") Long id, @Param("token") String token);

    /** 仅当前租约可记录失败并进入重试或失败终态。 */
    @Update("UPDATE kb_reliable_task SET next_retry_at=CASE WHEN retry_count+1 >= max_retry_count THEN NULL "
            + "ELSE TIMESTAMPADD(SECOND, #{retryDelay}, NOW()) END, "
            + "status=CASE WHEN retry_count+1 >= max_retry_count THEN 'FAILED' ELSE 'PENDING' END, "
            + "retry_count=retry_count+1, error_code=#{errorCode}, error_message=#{errorMessage}, "
            + "locked_by=NULL, locked_at=NULL, lock_token=NULL, heartbeat_at=NULL, updated_at=NOW() "
            + "WHERE id=#{id} AND status='RUNNING' AND lock_token=#{token}")
    int fail(@Param("id") Long id, @Param("token") String token, @Param("errorCode") String errorCode,
             @Param("errorMessage") String errorMessage, @Param("retryDelay") int retryDelay);

    /** 仅回收仍超时且令牌未变的任务。 */
    @Update("UPDATE kb_reliable_task SET "
            + "next_retry_at=CASE WHEN retry_count+1 >= max_retry_count THEN NULL "
            + "ELSE TIMESTAMPADD(SECOND, #{retryDelay}, NOW()) END, "
            + "status=CASE WHEN retry_count+1 >= max_retry_count THEN 'FAILED' ELSE 'PENDING' END, "
            + "retry_count=retry_count+1, error_code='RUNNING_TIMEOUT', "
            + "locked_by=NULL, locked_at=NULL, lock_token=NULL, heartbeat_at=NULL, updated_at=NOW() "
            + "WHERE id=#{id} AND status='RUNNING' AND lock_token=#{token} "
            + "AND COALESCE(heartbeat_at, locked_at) < TIMESTAMPADD(SECOND, -#{timeout}, NOW())")
    int recoverTimedOut(@Param("id") Long id, @Param("token") String token,
                        @Param("timeout") int timeout, @Param("retryDelay") int retryDelay);
}

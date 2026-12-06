package com.zjl.knowledge.service.reliable;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.zjl.knowledge.mapper.ReliableTaskMapper;
import com.zjl.knowledge.entity.ReliableTaskLease;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.UUID;
import org.springframework.transaction.annotation.Transactional;

/** 通过数据库条件更新领取和维护任务租约。 */
@Service
@RequiredArgsConstructor
public class ReliableTaskService {
    private final ReliableTaskMapper mapper;

    /** 幂等创建任务并返回持久化的任务 ID。 */
    @Transactional(rollbackFor = Exception.class)
    public Long enqueue(String type, Long bizId, String key, String payload, int maxRetries) {
        if (!StringUtils.hasText(type) || type.length() > 32 || !StringUtils.hasText(key)
                || key.length() > 128 || maxRetries <= 0) {
            throw new IllegalArgumentException("任务类型、幂等键或重试次数无效");
        }
        mapper.enqueue(IdWorker.getId(), type, bizId, key, payload, maxRetries);
        Long id = mapper.findId(type, key);
        if (id == null) throw new IllegalStateException("创建可靠任务失败");
        return id;
    }

    /** 返回本次唯一租约令牌；竞争失败返回 null。 */
    public String claim(Long taskId, String worker) {
        requireIdentity(taskId, worker);
        String token = UUID.randomUUID().toString();
        return mapper.claim(taskId, worker, token) == 1 ? token : null;
    }

    /** 当前租约仍有效时延长心跳。 */
    public boolean heartbeat(Long taskId, String token) {
        requireIdentity(taskId, token);
        return mapper.heartbeat(taskId, token) == 1;
    }

    /** 当前租约仍有效时提交任务成功。 */
    public boolean complete(Long taskId, String token) {
        requireIdentity(taskId, token);
        return mapper.complete(taskId, token) == 1;
    }

    /** 记录当前租约的失败，未耗尽次数时延迟重试。 */
    public boolean fail(Long taskId, String token, String code, String message, int retryDelaySeconds) {
        requireIdentity(taskId, token);
        if (retryDelaySeconds < 0 || !StringUtils.hasText(code) || code.length() > 64) {
            throw new IllegalArgumentException("任务失败参数无效");
        }
        String safeMessage = message != null && message.length() > 4000 ? message.substring(0, 4000) : message;
        return mapper.fail(taskId, token, code, safeMessage, retryDelaySeconds) == 1;
    }

    /** 回收持有旧令牌且心跳仍超时的任务。 */
    public boolean recoverTimedOut(Long taskId, String token, int timeoutSeconds, int retryDelaySeconds) {
        requireIdentity(taskId, token);
        if (timeoutSeconds <= 0 || retryDelaySeconds < 0) {
            throw new IllegalArgumentException("任务超时与重试间隔无效");
        }
        return mapper.recoverTimedOut(taskId, token, timeoutSeconds, retryDelaySeconds) == 1;
    }

    /** 扫描并回收仍属于已观察租约的超时任务。 */
    @Transactional(rollbackFor = Exception.class)
    public int recoverExpired(int timeoutSeconds, int retryDelaySeconds, int limit) {
        if (timeoutSeconds <= 0 || retryDelaySeconds < 0 || limit <= 0 || limit > 1000) {
            throw new IllegalArgumentException("任务恢复参数无效");
        }
        int recovered = 0;
        for (ReliableTaskLease lease : mapper.findExpired(timeoutSeconds, limit)) {
            if (recoverTimedOut(lease.getId(), lease.getLockToken(), timeoutSeconds, retryDelaySeconds)) {
                mapper.failDocumentForExhaustedChunk(lease.getId());
                recovered++;
            }
        }
        return recovered;
    }

    private static void requireIdentity(Long taskId, String value) {
        if (taskId == null || taskId <= 0 || !StringUtils.hasText(value)) {
            throw new IllegalArgumentException("任务 ID 与租约标识不能为空");
        }
    }
}

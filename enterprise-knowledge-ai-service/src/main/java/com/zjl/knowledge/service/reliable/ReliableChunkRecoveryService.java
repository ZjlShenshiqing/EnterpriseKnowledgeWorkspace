package com.zjl.knowledge.service.reliable;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.zjl.knowledge.entity.KbDocument;
import com.zjl.knowledge.entity.ReliableTaskLease;
import com.zjl.knowledge.mapper.KbDocumentMapper;
import com.zjl.knowledge.mapper.ReliableTaskMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 冷却后恢复最新的失败分块任务。 */
@Service
@RequiredArgsConstructor
public class ReliableChunkRecoveryService {
    private final ReliableTaskMapper tasks;
    private final KbDocumentMapper documents;

    /** 仅重试当前仍为 FAILED 且没有其他在途任务的文档。 */
    @Transactional(rollbackFor = Exception.class)
    public int retryFailedChunks() {
        int count = 0;
        for (ReliableTaskLease task : tasks.findFailedChunksForRetry(60, 100)) {
            if (task.getBizId() == null) continue;
            KbDocument doc = documents.selectForUpdate(task.getBizId());
            if (doc == null || !"FAILED".equals(doc.getStatus()) || tasks.countActiveChunks(task.getBizId()) != 0) {
                continue;
            }
            int updated = documents.update(null, Wrappers.lambdaUpdate(KbDocument.class)
                    .eq(KbDocument::getId, task.getBizId()).eq(KbDocument::getStatus, "FAILED")
                    .set(KbDocument::getStatus, "RUNNING"));
            if (updated != 1 || tasks.requeueFailedChunk(task.getId()) != 1) {
                throw new IllegalStateException("恢复分块任务时状态发生变化");
            }
            count++;
        }
        return count;
    }
}

package com.zjl.knowledge.service.reliable;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zjl.knowledge.entity.KbDocument;
import com.zjl.knowledge.entity.ReliableTaskLease;
import com.zjl.knowledge.mapper.KbDocumentMapper;
import com.zjl.knowledge.mapper.KbDocumentChunkMapper;
import com.zjl.knowledge.mapper.KbDocumentChunkLogMapper;
import com.zjl.knowledge.mapper.KbChunkStagingMapper;
import com.zjl.knowledge.mapper.ReliableTaskMapper;
import com.zjl.knowledge.service.DocumentChunkingService;
import com.zjl.knowledge.service.VectorSyncService;
import com.zjl.knowledge.entity.KbDocumentChunk;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

/** 持有任务及文档行锁执行持久化分块任务。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReliableChunkWorker {
    private final ReliableTaskService tasks;
    private final ReliableTaskMapper mapper;
    private final KbDocumentMapper documents;
    private final DocumentChunkingService chunking;
    private final TransactionTemplate transactions;
    private final ObjectMapper objectMapper;
    private final KbDocumentChunkMapper chunks;
    private final KbDocumentChunkLogMapper logs;
    private final VectorSyncService vectors;
    private final KbChunkStagingMapper staging;
    private final String workerId = UUID.randomUUID().toString();

    /** 领取任务后在持有租约和文档锁的事务中执行分块。 */
    public void process(Long taskId) {
        String token = tasks.claim(taskId, workerId);
        if (token == null) return;
        try {
            Boolean prepared = transactions.execute(status -> {
                ReliableTaskLease lease = mapper.lockLease(taskId, token);
                if (lease == null) return false;
                if (!"CHUNK_TASK".equals(lease.getTaskType())) throw new IllegalArgumentException("任务类型无效");
                JsonNode payload = payload(lease);
                long documentId = payload.path("documentId").asLong();
                long operatorId = payload.path("operatorUserId").asLong();
                KbDocument document = documents.selectForUpdate(documentId);
                if (document == null || !"RUNNING".equals(document.getStatus())) {
                    throw new IllegalStateException("文档已删除或不在分块状态");
                }
                if (lease.getStage() == null) {
                    boolean shouldEmbed = chunking.prepareChunk(documentId, operatorId, taskId);
                    if (mapper.markChunkPrepared(taskId, token, shouldEmbed ? "VECTOR_SYNC" : "NO_VECTOR") != 1) {
                        throw new IllegalStateException("无法保存分块任务阶段");
                    }
                } else if (!"VECTOR_SYNC".equals(lease.getStage()) && !"NO_VECTOR".equals(lease.getStage())) {
                    throw new IllegalStateException("分块任务阶段无效");
                }
                return true;
            });
            if (!Boolean.TRUE.equals(prepared)) return;
            transactions.execute(status -> {
                ReliableTaskLease lease = mapper.lockLease(taskId, token);
                if (lease == null) return null;
                long documentId = payload(lease).path("documentId").asLong();
                KbDocument document = documents.selectForUpdate(documentId);
                if (document == null || !"RUNNING".equals(document.getStatus())) {
                    throw new IllegalStateException("文档已删除或不在分块状态");
                }
                Integer expected = staging.expectedCount(taskId, documentId);
                var rows = staging.selectItems(taskId, documentId);
                if (expected == null || rows.size() != expected) {
                    throw new IllegalStateException("暂存分块不完整");
                }
                if ("VECTOR_SYNC".equals(lease.getStage())) {
                    document.setStatus("SUCCESS");
                    vectors.deleteDocumentVectors(document);
                    vectors.syncChunks(document, rows);
                } else if (!"NO_VECTOR".equals(lease.getStage())) {
                    throw new IllegalStateException("分块任务阶段无效");
                }
                chunks.delete(Wrappers.lambdaQuery(KbDocumentChunk.class)
                        .eq(KbDocumentChunk::getDocumentId, documentId));
                if (expected > 0 && staging.publishItems(taskId, documentId) != expected) {
                    throw new IllegalStateException("分块发布数量不一致");
                }
                if (staging.publishDocument(taskId, documentId) != 1) throw new IllegalStateException("文档状态已变更");
                logs.finishRunning(documentId);
                if (!tasks.complete(taskId, token)) throw new IllegalStateException("分块任务租约已失效");
                staging.deleteItems(taskId);
                staging.deleteHeader(taskId);
                return null;
            });
        } catch (Exception ex) {
            log.warn("持久化分块任务执行失败: taskId={}", taskId, ex);
            transactions.execute(status -> {
                if (tasks.fail(taskId, token, "CHUNK_FAILED", ex.getMessage(), 30)) {
                    mapper.failDocumentForExhaustedChunk(taskId);
                }
                return null;
            });
        }
    }

    private JsonNode payload(ReliableTaskLease lease) {
        try {
            JsonNode payload = objectMapper.readTree(lease.getPayloadJson());
            if (payload == null || !payload.path("documentId").canConvertToLong()
                    || !payload.path("operatorUserId").canConvertToLong()) {
                throw new IllegalArgumentException("分块任务缺少文档或用户 ID");
            }
            return payload;
        } catch (Exception ex) {
            throw new IllegalArgumentException("分块任务载荷无效", ex);
        }
    }
}

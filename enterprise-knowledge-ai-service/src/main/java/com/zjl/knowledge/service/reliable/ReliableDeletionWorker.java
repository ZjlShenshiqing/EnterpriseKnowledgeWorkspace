package com.zjl.knowledge.service.reliable;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zjl.knowledge.entity.ReliableTaskLease;
import com.zjl.knowledge.mapper.ReliableTaskMapper;
import com.zjl.knowledge.milvus.MilvusVectorWriter;
import com.zjl.knowledge.service.FileStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

/** 持有数据库行锁执行可幂等重试的外部删除。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReliableDeletionWorker {
    private final ReliableTaskService tasks;
    private final ReliableTaskMapper mapper;
    private final FileStorageService storage;
    private final MilvusVectorWriter vectors;
    private final TransactionTemplate transactions;
    private final ObjectMapper objectMapper;
    private final String workerId = UUID.randomUUID().toString();

    /** 竞争任务并在租约仍有效时执行删除。 */
    public void process(Long id) {
        String token = tasks.claim(id, workerId);
        if (token == null) return;
        try {
            transactions.execute(status -> {
                ReliableTaskLease lease = mapper.lockLease(id, token);
                if (lease == null) return null;
                delete(lease);
                if (!tasks.complete(id, token)) throw new IllegalStateException("任务租约已失效");
                return null;
            });
        } catch (Exception ex) {
            log.warn("可靠删除任务执行失败: taskId={}", id, ex);
            tasks.fail(id, token, "DELETE_FAILED", ex.getMessage(), 30);
        }
    }

    private void delete(ReliableTaskLease lease) {
        try {
            JsonNode payload = objectMapper.readTree(lease.getPayloadJson());
            if ("OBJECT_DELETE_TASK".equals(lease.getTaskType())) {
                String key = payload.path("objectKey").asText();
                if (key.isBlank()) throw new IllegalArgumentException("缺少文件路径");
                storage.delete(key);
            } else if ("VECTOR_DELETE_TASK".equals(lease.getTaskType())) {
                String documentId = payload.path("documentId").asText();
                String collection = payload.path("collection").asText();
                if (!documentId.matches("[0-9]+") || collection.isBlank()) {
                    throw new IllegalArgumentException("向量删除参数无效");
                }
                vectors.deleteByDocumentId(collection, documentId);
            } else {
                throw new IllegalArgumentException("未知可靠删除任务类型");
            }
        } catch (Exception ex) {
            throw new IllegalStateException("外部删除失败", ex);
        }
    }
}

package com.zjl.knowledge.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zjl.common.enums.ErrorCode;
import com.zjl.common.exception.BizException;
import com.zjl.common.toolkit.Assert;
import com.zjl.knowledge.domain.DocumentStatus;
import com.zjl.knowledge.entity.KbDocument;
import com.zjl.knowledge.entity.KbDocumentChunk;
import com.zjl.knowledge.entity.KbDocumentChunkLog;
import com.zjl.knowledge.entity.KbDocumentPermission;
import com.zjl.knowledge.mapper.KbDocumentChunkLogMapper;
import com.zjl.knowledge.mapper.KbDocumentChunkMapper;
import com.zjl.knowledge.mapper.KbDocumentMapper;
import com.zjl.knowledge.mapper.KbDocumentPermissionMapper;
import com.zjl.knowledge.mapper.KbChunkStagingMapper;
import com.zjl.knowledge.service.DocumentDeleteService;
import com.zjl.knowledge.service.VectorSyncService;
import com.zjl.knowledge.service.reliable.ReliableTaskService;
import com.zjl.knowledge.config.MilvusProperties;
import com.zjl.knowledge.config.RagRetrievalProperties;
import com.zjl.knowledge.util.ContentHashUtil;
import com.zjl.knowledge.web.UserContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Objects;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 文档删除服务：先删 DB 关联数据，再删 Milvus 向量和 S3 文件
 * 
 * <p>设计说明：为保证 MySQL、Milvus、S3 的数据一致性，采用"先删数据库，后删外部存储"策略：
 * 1. 在事务中删除数据库记录（chunk、log、permission、document）
 * 2. 事务提交成功后，异步删除 Milvus 向量
 * 3. 删除 S3 文件
 * 
 * <p>这样即使外部存储删除失败，数据库记录已删除，不会出现数据不一致。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentDeleteServiceImpl implements DocumentDeleteService {

    private final KbDocumentMapper kbDocumentMapper;
    private final KbDocumentChunkMapper kbDocumentChunkMapper;
    private final KbDocumentChunkLogMapper kbDocumentChunkLogMapper;
    private final KbDocumentPermissionMapper kbDocumentPermissionMapper;
    private final VectorSyncService vectorSyncService;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper;
    private final ReliableTaskService reliableTasks;
    private final MilvusProperties milvusProperties;
    private final RagRetrievalProperties retrievalProperties;
    private final KbChunkStagingMapper staging;

    /**
     * 删除文档：校验权限与状态 → 删 DB 记录 → 删 Milvus 向量 → 删 S3 文件
     */
    @Override
    public void deleteVisible(Long id, UserContext user) {
        transactionTemplate.execute(status -> {
            KbDocument doc = kbDocumentMapper.selectForUpdate(id);
            Assert.notNull(doc, ErrorCode.NOT_FOUND);
            if (!user.isAdmin() && !Objects.equals(doc.getOwnerId(), user.getUserId())) {
                throw new BizException(ErrorCode.FORBIDDEN);
            }
            if (DocumentStatus.RUNNING.name().equals(doc.getStatus())) {
                throw new BizException(ErrorCode.PARAM_INVALID, "文档正在分块中，无法删除");
            }
            String fileUrl = doc.getFileUrl();
            String structureUrl = structureUrl(doc.getMetadata());
            String collection = vectorSyncService.resolveCollectionOrDefault(doc);
            Set<String> collections = new LinkedHashSet<>();
            collections.add(collection == null || collection.isBlank() ? milvusProperties.getCollection() : collection);
            if (retrievalProperties.getMode() == RagRetrievalProperties.RetrievalMode.HYBRID_MILVUS) {
                collections.add(milvusProperties.getHybridCollection());
            }
            if (collections.stream().anyMatch(name -> name == null || name.isBlank())) {
                throw new BizException(ErrorCode.SYSTEM_ERROR, "向量集合配置无效");
            }
            List<Long> created = new ArrayList<>();
            for (String target : collections) {
                created.add(reliableTasks.enqueue("VECTOR_DELETE_TASK", id,
                        "vector:" + id + ":" + ContentHashUtil.sha256Hex(target),
                        payload(Map.of("documentId", id.toString(), "collection", target)), 3));
            }
            for (String path : java.util.stream.Stream.of(fileUrl, structureUrl)
                    .filter(value -> value != null && !value.isBlank()).distinct().toList()) {
                created.add(reliableTasks.enqueue("OBJECT_DELETE_TASK", id,
                        "object:" + id + ":" + ContentHashUtil.sha256Hex(path),
                        payload(Map.of("objectKey", path)), 3));
            }
            kbDocumentChunkMapper.delete(new LambdaQueryWrapper<KbDocumentChunk>().eq(KbDocumentChunk::getDocumentId, id));
            kbDocumentChunkLogMapper.delete(new LambdaQueryWrapper<KbDocumentChunkLog>().eq(KbDocumentChunkLog::getDocumentId, id));
            kbDocumentPermissionMapper.delete(
                    new LambdaQueryWrapper<KbDocumentPermission>().eq(KbDocumentPermission::getDocumentId, id));
            staging.deleteItemsForDocument(id);
            staging.deleteHeadersForDocument(id);
            kbDocumentMapper.deleteById(id);
            log.info("数据库记录已删除: docId={}", id);
            return created;
        });

    }

    private String payload(Map<String, String> values) {
        try {
            return objectMapper.writeValueAsString(values);
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "删除任务载荷构建失败");
        }
    }

    private String structureUrl(String metadata) {
        if (metadata == null || metadata.isBlank()) {
            return null;
        }
        try {
            JsonNode value = objectMapper.readTree(metadata).path("parentChildJsonUrl");
            return value.isTextual() && !value.asText().isBlank() ? value.asText() : null;
        } catch (Exception ex) {
            log.warn("读取结构文件路径失败", ex);
            return null;
        }
    }
}

package com.zjl.knowledge.service.retrieval;

import java.util.List;
import java.util.Map;

/**
 * RAG 检索结果：包含匹配文档列表
 */
public record RetrievalResult(List<DocumentResult> documents) {

    /**
     * 检索命中的单个文档及其匹配 chunk
     */
    public record DocumentResult(
            Long documentId,
            String title,
            String summary,
            String fileType,
            String fileName,
            Long fileSize,
            Object createdAt,
            Map<String, Object> metadata,
            List<ChunkResult> matchedChunks,
            List<ParentContext> parentContexts
    ) {
        /** 兼容原有构造方式。 */
        public DocumentResult(Long documentId, String title, String summary, String fileType, String fileName,
                              Long fileSize, Object createdAt, Map<String, Object> metadata, List<ChunkResult> matchedChunks) {
            this(documentId, title, summary, fileType, fileName, fileSize, createdAt, metadata, matchedChunks, List.of());
        }
    }

    /** 同一父节点下当前用户可见的正文。 */
    public record ParentContext(String parentNodeId, List<Integer> chunkIndexes, String text) {}

    /**
     * 检索命中的单个 chunk，包含 rerank 调试字段
     */
    public record ChunkResult(
            Long chunkId,
            int chunkIndex,
            String text,
            float score,
            Map<String, Object> metadata,
            /** rerank 得分，未启用时为原始分数 */
            float rerankScore,
            /** 使用的 rerank 策略 */
            String rerankStrategy,
            /** rerank 排序原因 */
            String rerankReason
    ) {
        /** 兼容没有分块 ID 的检索结果。 */
        public ChunkResult(int chunkIndex, String text, float score, Map<String, Object> metadata,
                           float rerankScore, String rerankStrategy, String rerankReason) {
            this(null, chunkIndex, text, score, metadata, rerankScore, rerankStrategy, rerankReason);
        }

        /** 兼容构造：没有 rerank 元数据 */
        public ChunkResult(int chunkIndex, String text, float score, Map<String, Object> metadata) {
            this(null, chunkIndex, text, score, metadata, score, "NONE", "");
        }
    }
}

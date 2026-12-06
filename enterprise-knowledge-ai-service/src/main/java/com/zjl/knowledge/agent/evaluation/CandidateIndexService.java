package com.zjl.knowledge.agent.evaluation;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.zjl.common.enums.ErrorCode;
import com.zjl.common.exception.BizException;
import com.zjl.knowledge.config.RagRetrievalProperties;
import com.zjl.knowledge.entity.KbDocument;
import com.zjl.knowledge.entity.KbDocumentChunk;
import com.zjl.knowledge.mapper.KbDocumentChunkMapper;
import com.zjl.knowledge.mapper.KbDocumentMapper;
import com.zjl.knowledge.mapper.KbKnowledgeBaseMapper;
import com.zjl.knowledge.milvus.MilvusCollectionHelper;
import com.zjl.knowledge.service.VectorSyncService;
import com.zjl.knowledge.web.UserContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** 为只读评估创建独立候选向量快照。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CandidateIndexService {
    private static final int MAX_DOCUMENTS = 1000;
    private final KbKnowledgeBaseMapper bases;
    private final KbDocumentMapper documents;
    private final KbDocumentChunkMapper chunks;
    private final MilvusCollectionHelper collections;
    private final VectorSyncService vectors;
    private final RagRetrievalProperties retrieval;
    private final CandidateGenerationRegistry registry;

    /** 构建结果只说明本次处理情况，不代表可安全切换生产流量。 */
    public record Result(String collection, int documents, int indexed, int skipped,
                         List<String> failedDocumentIds, boolean complete, boolean productionReady, String generationId) {}

    /** 创建全新集合并逐个索引当前知识库的成功文档。 */
    public Result build(Long kbId, UserContext user) {
        if (user == null || !user.isAdmin() || user.getUserId() == null) throw new BizException(ErrorCode.FORBIDDEN);
        if (kbId == null || kbId <= 0) throw new BizException(ErrorCode.PARAM_INVALID);
        if (bases.selectById(kbId) == null) throw new BizException(ErrorCode.NOT_FOUND);
        List<KbDocument> selected = documents.selectList(Wrappers.lambdaQuery(KbDocument.class)
                .eq(KbDocument::getKbId, kbId).eq(KbDocument::getStatus, "SUCCESS")
                .and(q -> q.isNull(KbDocument::getEnabled).or().eq(KbDocument::getEnabled, 1))
                .orderByAsc(KbDocument::getId).last("LIMIT 1001"));
        if (selected.size() > MAX_DOCUMENTS) throw new BizException(ErrorCode.PARAM_INVALID, "候选索引暂不支持超过 1000 个文档");
        String collection = "kb_candidate_" + UUID.randomUUID().toString().replace("-", "");
        RagRetrievalProperties.RetrievalMode mode = retrieval.getMode();
        long generationId = registry.start(kbId, collection, mode.name(), user.getUserId(), selected.size());
        log.info("候选索引开始: userId={}, kbId={}, collection={}, documentCount={}", user.getUserId(), kbId, collection, selected.size());
        try {
            return buildRegistered(selected, collection, kbId, user, generationId, mode);
        } catch (RuntimeException ex) {
            try { registry.fail(generationId); }
            catch (RuntimeException recordFailure) { ex.addSuppressed(recordFailure); }
            throw ex;
        }
    }

    private Result buildRegistered(List<KbDocument> selected, String collection, Long kbId, UserContext user, long generationId,
                                   RagRetrievalProperties.RetrievalMode mode) {
        if (mode == RagRetrievalProperties.RetrievalMode.HYBRID_MILVUS) {
            collections.ensureHybridCollectionLoaded(collection);
        } else collections.ensureCollectionLoaded(collection);
        int indexed = 0, skipped = 0;
        List<String> failed = new ArrayList<>();
        for (KbDocument document : selected) {
            try {
                List<KbDocumentChunk> rows = chunks.selectList(Wrappers.lambdaQuery(KbDocumentChunk.class)
                        .eq(KbDocumentChunk::getDocumentId, document.getId()).orderByAsc(KbDocumentChunk::getChunkIndex))
                        .stream().filter(c -> c.getChunkText() != null && !c.getChunkText().isBlank())
                        .filter(c -> !Integer.valueOf(0).equals(c.getEnabled())).toList();
                if (rows.isEmpty()) { skipped++; continue; }
                if (!vectors.shouldEmbed(document)) throw new IllegalStateException("未启用向量写入或 embedding 模型");
                vectors.indexCandidateChunks(document, rows, collection, mode);
                indexed++;
            } catch (Exception ex) {
                failed.add(String.valueOf(document.getId()));
                log.warn("候选索引构建失败: documentId={}, errorType={}", document.getId(), ex.getClass().getSimpleName());
            }
        }
        log.info("候选索引完成: userId={}, kbId={}, collection={}, indexed={}, skipped={}, failed={}",
                user.getUserId(), kbId, collection, indexed, skipped, failed.size());
        registry.finish(generationId, indexed, skipped, failed);
        return new Result(collection, selected.size(), indexed, skipped, List.copyOf(failed), failed.isEmpty(), false, String.valueOf(generationId));
    }

    /** 查看本人的候选版本，包含中断时的 BUILDING 状态。 */
    public List<java.util.Map<String, Object>> list(UserContext user) {
        if (user == null || !user.isAdmin() || user.getUserId() == null) throw new BizException(ErrorCode.FORBIDDEN);
        return registry.list(user.getUserId());
    }
}

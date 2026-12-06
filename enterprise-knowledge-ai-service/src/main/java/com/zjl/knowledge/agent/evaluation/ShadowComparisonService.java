package com.zjl.knowledge.agent.evaluation;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zjl.common.enums.ErrorCode;
import com.zjl.common.exception.BizException;
import com.zjl.knowledge.agent.CitationTrace;
import com.zjl.knowledge.service.retrieval.RagRetrievalService;
import com.zjl.knowledge.service.retrieval.RetrievalResult;
import com.zjl.knowledge.web.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.util.List;
import java.util.Objects;

/** 对生产集合与候选集合执行无业务写入的检索对比。 */
@Service
@RequiredArgsConstructor
public class ShadowComparisonService {
    private final RagRetrievalService retrieval;
    private final EvaluationMapper mapper;
    private final ObjectMapper json;

    /** 不包含文档内容的对比结果。 */
    public record Comparison(String id, int productionCount, int candidateCount, int overlapCount) {}

    /** 使用当前用户权限分别执行生产及候选检索。 */
    public Comparison compare(Long kbId, String query, int topK, String collection, UserContext user) throws JsonProcessingException {
        requireAdmin(user);
        if (kbId == null || kbId <= 0 || query == null || query.isBlank() || query.length() > 2000
                || topK < 1 || topK > 10 || collection == null || !collection.matches("[A-Za-z_][A-Za-z0-9_]{0,254}")) {
            throw new BizException(ErrorCode.PARAM_INVALID);
        }
        List<String> active = documentIds(retrieval.retrieve(query, topK, user, kbId));
        List<String> candidate = documentIds(retrieval.retrieveShadow(query, topK, user, kbId, collection));
        long id = IdWorker.getId();
        int overlap = (int) active.stream().filter(candidate::contains).count();
        var result = new Comparison(String.valueOf(id), active.size(), candidate.size(), overlap);
        mapper.insertShadow(id, kbId, collection, CitationTrace.fingerprint(query), json.writeValueAsString(result), user.getUserId());
        return result;
    }

    /** 查询自己的只读比较结果。 */
    public Comparison get(Long id, UserContext user) throws JsonProcessingException {
        requireAdmin(user);
        String stored = id == null ? null : mapper.findShadow(id, user.getUserId());
        if (stored == null) throw new BizException(ErrorCode.NOT_FOUND);
        return json.readValue(stored, Comparison.class);
    }

    private static List<String> documentIds(RetrievalResult result) {
        if (result == null || result.documents() == null) return List.of();
        return result.documents().stream().map(RetrievalResult.DocumentResult::documentId).filter(Objects::nonNull)
                .map(String::valueOf).distinct().toList();
    }

    private static void requireAdmin(UserContext user) {
        if (user == null || !user.isAdmin() || user.getUserId() == null) throw new BizException(ErrorCode.FORBIDDEN);
    }
}

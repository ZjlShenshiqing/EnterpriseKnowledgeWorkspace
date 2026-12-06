package com.zjl.knowledge.agent.evaluation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.zjl.common.enums.ErrorCode;
import com.zjl.common.exception.BizException;
import com.zjl.knowledge.config.RagRetrievalProperties;
import com.zjl.knowledge.web.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 将已登记候选版本用于只读影子比较。 */
@Service
@RequiredArgsConstructor
public class CandidateShadowService {
    private final CandidateGenerationRegistry registry;
    private final ShadowComparisonService comparison;
    private final RagRetrievalProperties retrieval;

    /** 只允许当前管理员使用自己的已完成候选版本。 */
    public ShadowComparisonService.Comparison compare(Long generationId, String query, int topK, UserContext user)
            throws JsonProcessingException {
        if (user == null || !user.isAdmin() || user.getUserId() == null) throw new BizException(ErrorCode.FORBIDDEN);
        if (generationId == null || generationId <= 0) throw new BizException(ErrorCode.PARAM_INVALID);
        var candidate = registry.findShadowReady(generationId, user.getUserId());
        if (!retrieval.getMode().name().equals(candidate.mode())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "候选索引检索模式与当前配置不一致");
        }
        return comparison.compare(candidate.knowledgeBaseId(), query, topK, candidate.collection(), user);
    }
}

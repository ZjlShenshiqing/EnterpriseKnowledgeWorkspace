package com.zjl.knowledge.agent.evaluation;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zjl.common.enums.ErrorCode;
import com.zjl.common.exception.BizException;
import com.zjl.knowledge.agent.AgentCitationService;
import com.zjl.knowledge.agent.AgentSessionService;
import com.zjl.knowledge.agent.CitationTrace;
import com.zjl.knowledge.agent.mapper.KbAgentMessageMapper;
import com.zjl.knowledge.web.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/** 基于本人回答中仍可访问的引用创建审核候选。 */
@Service
@RequiredArgsConstructor
public class EvaluationFromMessageService {
    private static final Pattern CITATION = Pattern.compile("\\[(E\\d+)]");
    private final KbAgentMessageMapper messages;
    private final AgentSessionService sessions;
    private final AgentCitationService citations;
    private final EvaluationCandidateService candidates;
    private final EvaluationMapper mapper;
    private final ObjectMapper json;

    /** 使用管理员提供的问题及回答中实际引用的证据生成候选。 */
    @Transactional(rollbackFor = Exception.class)
    public String create(Long messageId, String question, UserContext user) throws JsonProcessingException {
        if (user == null || !user.isAdmin() || user.getUserId() == null) throw new BizException(ErrorCode.FORBIDDEN);
        if (messageId == null || question == null || question.isBlank() || question.length() > 2000) {
            throw new BizException(ErrorCode.PARAM_INVALID);
        }
        var message = messages.selectById(messageId);
        if (message == null || !"assistant".equals(message.getRole())) throw new BizException(ErrorCode.NOT_FOUND);
        sessions.requireSession(message.getSessionId(), user.getUserId());
        List<CitationTrace.Source> sources;
        try {
            sources = json.readValue(message.getSourceCards(), new TypeReference<>() {});
        } catch (Exception ex) {
            throw new BizException(ErrorCode.PARAM_INVALID, "回答没有可用引用");
        }
        if (sources == null || message.getContent() == null) throw new BizException(ErrorCode.PARAM_INVALID, "回答没有可用引用");
        var matcher = CITATION.matcher(message.getContent());
        var used = new LinkedHashSet<String>();
        while (matcher.find()) used.add(matcher.group(1));
        if (used.isEmpty() || used.size() > 20) throw new BizException(ErrorCode.PARAM_INVALID, "回答没有可用引用");
        var anchors = new ArrayList<RetrievalEvaluation.Anchor>();
        for (String id : used) {
            var source = sources.stream().filter(Objects::nonNull).filter(s -> id.equals(s.citationId()))
                    .findFirst().orElseThrow(() -> new BizException(ErrorCode.PARAM_INVALID, "回答包含无效引用"));
            var preview = citations.preview(messageId, id, user);
            String text = preview.content();
            if (source.documentId() == null || text == null || text.isBlank()) throw new BizException(ErrorCode.PARAM_INVALID);
            anchors.add(new RetrievalEvaluation.Anchor(source.documentId(), text.length() > 2000 ? text.substring(0, 2000) : text));
        }
        String candidateId = candidates.create(new RetrievalEvaluation.Sample(question.trim(), anchors), user);
        mapper.insertCandidateAudit(IdWorker.getId(), Long.parseLong(candidateId), "FROM_MESSAGE", String.valueOf(messageId), user.getUserId());
        return candidateId;
    }
}

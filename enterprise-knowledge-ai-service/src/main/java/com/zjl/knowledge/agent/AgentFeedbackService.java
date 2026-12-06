package com.zjl.knowledge.agent;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.zjl.common.enums.ErrorCode;
import com.zjl.common.exception.BizException;
import com.zjl.knowledge.agent.entity.KbAgentMessage;
import com.zjl.knowledge.agent.mapper.AgentFeedbackMapper;
import com.zjl.knowledge.agent.mapper.KbAgentMessageMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Locale;

/** 校验会话归属并保存回答反馈。 */
@Service
@RequiredArgsConstructor
public class AgentFeedbackService {
    private final KbAgentMessageMapper messages;
    private final AgentSessionService sessions;
    private final AgentFeedbackMapper feedback;

    /** 对本人会话中的助手回答提交评价。 */
    public void submit(Long messageId, Long userId, String rating, String comment) {
        if (userId == null || rating == null || !rating.matches("(?i)good|bad")
                || (comment != null && comment.length() > 1000)) {
            throw new BizException(ErrorCode.PARAM_INVALID);
        }
        KbAgentMessage message = messageId == null ? null : messages.selectById(messageId);
        if (message == null || !"assistant".equals(message.getRole())) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        sessions.requireSession(message.getSessionId(), userId);
        feedback.upsert(IdWorker.getId(), messageId, message.getSessionId(), userId,
                rating.toLowerCase(Locale.ROOT), comment);
    }
}

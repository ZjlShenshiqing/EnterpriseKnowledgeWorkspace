package com.zjl.knowledge.agent;

import com.zjl.common.exception.BizException;
import com.zjl.knowledge.agent.entity.KbAgentMessage;
import com.zjl.knowledge.agent.mapper.KbAgentMessageMapper;
import com.zjl.knowledge.agent.mapper.AgentFeedbackMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class AgentFeedbackServiceTest {
    @Test
    void savesFeedbackOnlyAfterCheckingMessageOwnership() {
        KbAgentMessageMapper messages = mock(KbAgentMessageMapper.class);
        AgentSessionService sessions = mock(AgentSessionService.class);
        AgentFeedbackMapper feedback = mock(AgentFeedbackMapper.class);
        KbAgentMessage message = new KbAgentMessage();
        message.setId(10L);
        message.setSessionId(20L);
        message.setRole("assistant");
        when(messages.selectById(10L)).thenReturn(message);
        new AgentFeedbackService(messages, sessions, feedback).submit(10L, 30L, "good", "helpful");
        var order = inOrder(sessions, feedback);
        order.verify(sessions).requireSession(20L, 30L);
        order.verify(feedback).upsert(anyLong(), eq(10L), eq(20L), eq(30L), eq("good"), eq("helpful"));
    }

    @Test
    void rejectsFeedbackForOtherUsersSessions() {
        KbAgentMessageMapper messages = mock(KbAgentMessageMapper.class);
        AgentSessionService sessions = mock(AgentSessionService.class);
        AgentFeedbackMapper feedback = mock(AgentFeedbackMapper.class);
        KbAgentMessage message = new KbAgentMessage();
        message.setSessionId(20L);
        message.setRole("assistant");
        when(messages.selectById(10L)).thenReturn(message);
        when(sessions.requireSession(20L, 30L)).thenThrow(new BizException(com.zjl.common.enums.ErrorCode.NOT_FOUND));
        assertThrows(BizException.class, () -> new AgentFeedbackService(messages, sessions, feedback)
                .submit(10L, 30L, "bad", null));
        verifyNoInteractions(feedback);
    }
}

package com.zjl.knowledge.agent.evaluation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zjl.common.exception.BizException;
import com.zjl.knowledge.agent.AgentCitationService;
import com.zjl.knowledge.agent.AgentSessionService;
import com.zjl.knowledge.agent.CitationTrace;
import com.zjl.knowledge.agent.entity.KbAgentMessage;
import com.zjl.knowledge.agent.mapper.KbAgentMessageMapper;
import com.zjl.knowledge.web.UserContext;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class EvaluationFromMessageServiceTest {
    @Test
    void createsCandidateOnlyFromUsedAndCurrentlyAuthorizedCitations() throws Exception {
        var messages = mock(KbAgentMessageMapper.class);
        var sessions = mock(AgentSessionService.class);
        var citations = mock(AgentCitationService.class);
        var candidates = mock(EvaluationCandidateService.class);
        var mapper = mock(EvaluationMapper.class);
        var json = new ObjectMapper();
        var user = UserContext.builder().userId(7L).admin(true).build();
        var message = new KbAgentMessage(); message.setRole("assistant"); message.setSessionId(4L); message.setContent("answer [E1]");
        message.setSourceCards(json.writeValueAsString(List.of(new CitationTrace.Source("E1", 3L, 5L, "f"), new CitationTrace.Source("E2", 6L, 8L, "f"))));
        when(messages.selectById(1L)).thenReturn(message);
        when(citations.preview(1L, "E1", user)).thenReturn(new AgentCitationService.Preview("E1", "doc", "evidence"));
        when(candidates.create(any(), eq(user))).thenReturn("22");
        var service = new EvaluationFromMessageService(messages, sessions, citations, candidates, mapper, json);
        assertEquals("22", service.create(1L, "question", user));
        verify(sessions).requireSession(4L, 7L);
        verify(citations, never()).preview(1L, "E2", user);
        verify(mapper).insertCandidateAudit(anyLong(), eq(22L), eq("FROM_MESSAGE"), eq("1"), eq(7L));
        assertThrows(BizException.class, () -> service.create(1L, "q", UserContext.builder().userId(8L).build()));
    }

    @Test
    void rejectsFabricatedCitationAndNeverCreatesCandidate() throws Exception {
        var messages = mock(KbAgentMessageMapper.class); var candidates = mock(EvaluationCandidateService.class);
        var message = new KbAgentMessage(); message.setRole("assistant"); message.setSessionId(4L);
        message.setContent("bad [E9]"); message.setSourceCards("[]"); when(messages.selectById(1L)).thenReturn(message);
        var service = new EvaluationFromMessageService(messages, mock(AgentSessionService.class), mock(AgentCitationService.class),
                candidates, mock(EvaluationMapper.class), new ObjectMapper());
        assertThrows(BizException.class, () -> service.create(1L, "q", UserContext.builder().userId(7L).admin(true).build()));
        verifyNoInteractions(candidates);
    }

    @Test
    void doesNotReadCitationsFromAnotherUsersSession() {
        var messages = mock(KbAgentMessageMapper.class); var sessions = mock(AgentSessionService.class);
        var citations = mock(AgentCitationService.class); var candidates = mock(EvaluationCandidateService.class);
        var message = new KbAgentMessage(); message.setRole("assistant"); message.setSessionId(4L);
        when(messages.selectById(1L)).thenReturn(message);
        when(sessions.requireSession(4L, 7L)).thenThrow(new BizException(com.zjl.common.enums.ErrorCode.NOT_FOUND));
        var service = new EvaluationFromMessageService(messages, sessions, citations, candidates, mock(EvaluationMapper.class), new ObjectMapper());
        assertThrows(BizException.class, () -> service.create(1L, "q", UserContext.builder().userId(7L).admin(true).build()));
        verifyNoInteractions(citations, candidates);
    }
}

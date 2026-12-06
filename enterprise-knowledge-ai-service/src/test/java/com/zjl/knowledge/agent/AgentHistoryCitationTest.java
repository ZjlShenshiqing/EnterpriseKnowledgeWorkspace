package com.zjl.knowledge.agent;

import com.zjl.knowledge.agent.entity.KbAgentMessage;
import com.zjl.knowledge.agent.impl.AgentSessionServiceImpl;
import com.zjl.knowledge.agent.mapper.KbAgentMessageMapper;
import com.zjl.knowledge.agent.mapper.KbAgentSessionMapper;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AgentHistoryCitationTest {
    @Test
    void hidesHistoricalRagTextAndRestoresOnlyCitationIds() {
        var messages = mock(KbAgentMessageMapper.class);
        var service = new AgentSessionServiceImpl(mock(KbAgentSessionMapper.class), messages);
        var tool = new KbAgentMessage(); tool.setRole("tool"); tool.setToolName("rag_qa");
        tool.setToolOutput("revoked source content");
        var answer = new KbAgentMessage(); answer.setRole("assistant"); answer.setContent("answer [E1]");
        answer.setSourceCards("[{\"citationId\":\"E1\",\"documentId\":7,\"chunkId\":11}]");
        when(messages.selectList(any())).thenReturn(new ArrayList<>(List.of(answer, tool)));
        var history = service.loadHistory(2L, 20);
        assertNull(history.get(0).getContent());
        assertEquals(List.of("E1"), history.get(1).getCitations());
    }
}

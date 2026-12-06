package com.zjl.knowledge.agent;

import com.zjl.knowledge.agent.config.AgentProperties;
import com.zjl.knowledge.agent.entity.KbAgentSession;
import com.zjl.knowledge.agent.llm.LlmClient;
import com.zjl.knowledge.agent.llm.StreamListener;
import com.zjl.knowledge.agent.mcp.ToolRegistry;
import com.zjl.knowledge.agent.mcp.ToolResult;
import com.zjl.knowledge.agent.model.ToolCall;
import com.zjl.knowledge.web.UserContext;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AgentFeedbackSseTest {
    @Test
    void sendsSavedAssistantMessageIdWithDoneEvent() {
        LlmClient llm = mock(LlmClient.class);
        ToolRegistry tools = mock(ToolRegistry.class);
        AgentSessionService sessions = mock(AgentSessionService.class);
        AgentSseEmitter emitter = mock(AgentSseEmitter.class);
        KbAgentSession session = new KbAgentSession();
        session.setId(100L);
        UserContext user = UserContext.builder().userId(3L).build();
        when(sessions.loadHistoryForLlm(eq(100L), anyInt())).thenReturn(List.of());
        when(tools.getDefinitionsFor(user)).thenReturn(List.of());
        doAnswer(invocation -> {
            StreamListener listener = invocation.getArgument(2);
            listener.onTextDelta("hello");
            listener.onDone(null);
            return null;
        }).when(llm).chatStream(anyList(), anyList(), any());
        when(sessions.saveAssistantMessage(100L, "hello", null)).thenReturn(200L);
        new AgentLoop(llm, tools, sessions, new AgentProperties()).run(session, user, emitter, false);
        verify(emitter).send("done", Map.of("sessionId", "100", "messageId", "200"));
    }

    @Test
    void rejectsFabricatedCitationBeforeSendingOrSavingAnswer() {
        LlmClient llm = mock(LlmClient.class);
        ToolRegistry tools = mock(ToolRegistry.class);
        AgentSessionService sessions = mock(AgentSessionService.class);
        AgentSseEmitter emitter = mock(AgentSseEmitter.class);
        KbAgentSession session = new KbAgentSession(); session.setId(100L);
        UserContext user = UserContext.builder().userId(3L).build();
        when(sessions.loadHistoryForLlm(eq(100L), anyInt())).thenReturn(List.of());
        when(tools.getDefinitionsFor(user)).thenReturn(List.of());
        Map<String, Object> chunk = new LinkedHashMap<>(Map.of("chunkId", "11", "text", "source"));
        when(tools.execute(eq("rag_qa"), any(), eq(user))).thenReturn(ToolResult.success(Map.of("documents", List.of(
                Map.of("documentId", 7L, "matchedChunks", List.of(chunk))))));
        AtomicInteger turn = new AtomicInteger();
        doAnswer(invocation -> {
            StreamListener listener = invocation.getArgument(2);
            if (turn.getAndIncrement() == 0) {
                listener.onToolCall(ToolCall.builder().id("1").name("rag_qa").arguments(Map.of()).build());
            } else {
                listener.onTextDelta("虚构的结论 [E99]");
            }
            listener.onDone(null);
            return null;
        }).when(llm).chatStream(anyList(), anyList(), any());
        new AgentLoop(llm, tools, sessions, new AgentProperties()).run(session, user, emitter, false);
        verify(emitter, never()).send(eq("message"), argThat(value -> value.toString().contains("E99")));
        verify(sessions).saveAssistantMessage(eq(100L),
                eq("检索到的资料不足以支持可靠回答，请调整问题后重试。"), isNull(), anyList());
    }

    @Test
    void rejectsUnsupportedAnswerWhenRetrievalFindsNoSources() {
        LlmClient llm = mock(LlmClient.class);
        ToolRegistry tools = mock(ToolRegistry.class);
        AgentSessionService sessions = mock(AgentSessionService.class);
        AgentSseEmitter emitter = mock(AgentSseEmitter.class);
        KbAgentSession session = new KbAgentSession(); session.setId(100L);
        UserContext user = UserContext.builder().userId(3L).build();
        when(sessions.loadHistoryForLlm(eq(100L), anyInt())).thenReturn(List.of());
        when(tools.getDefinitionsFor(user)).thenReturn(List.of());
        when(tools.execute(eq("rag_qa"), any(), eq(user)))
                .thenReturn(ToolResult.success(Map.of("documents", List.of())));
        AtomicInteger turn = new AtomicInteger();
        doAnswer(invocation -> {
            StreamListener listener = invocation.getArgument(2);
            if (turn.getAndIncrement() == 0) {
                listener.onToolCall(ToolCall.builder().id("1").name("rag_qa").arguments(Map.of()).build());
            } else {
                listener.onTextDelta("无依据的结论");
            }
            listener.onDone(null);
            return null;
        }).when(llm).chatStream(anyList(), anyList(), any());
        new AgentLoop(llm, tools, sessions, new AgentProperties()).run(session, user, emitter, false);
        verify(emitter, never()).send(eq("message"), argThat(value -> value.toString().contains("无依据的结论")));
        verify(sessions).saveAssistantMessage(100L, "检索到的资料不足以支持可靠回答，请调整问题后重试。", null);
    }
}

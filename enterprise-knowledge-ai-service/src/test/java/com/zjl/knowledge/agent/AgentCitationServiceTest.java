package com.zjl.knowledge.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zjl.common.exception.BizException;
import com.zjl.knowledge.agent.entity.KbAgentMessage;
import com.zjl.knowledge.agent.mapper.KbAgentMessageMapper;
import com.zjl.knowledge.entity.KbDocument;
import com.zjl.knowledge.entity.KbDocumentChunk;
import com.zjl.knowledge.mapper.KbDocumentChunkMapper;
import com.zjl.knowledge.mapper.KbDocumentMapper;
import com.zjl.knowledge.mapper.KbDocumentPermissionMapper;
import com.zjl.knowledge.service.DocumentVisibilityService;
import com.zjl.knowledge.web.UserContext;
import org.junit.jupiter.api.Test;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AgentCitationServiceTest {
    @Test
    void checksOwnershipAndCurrentDocumentPermissionBeforeReturningContent() throws Exception {
        var messages = mock(KbAgentMessageMapper.class);
        var sessions = mock(AgentSessionService.class);
        var docs = mock(KbDocumentMapper.class);
        var chunks = mock(KbDocumentChunkMapper.class);
        var permissions = mock(KbDocumentPermissionMapper.class);
        var visibility = mock(DocumentVisibilityService.class);
        var service = new AgentCitationService(messages, sessions, docs, chunks, permissions, visibility, new ObjectMapper());
        var message = new KbAgentMessage();
        message.setRole("assistant"); message.setSessionId(2L);
        message.setSourceCards(new ObjectMapper().writeValueAsString(List.of(
                new CitationTrace.Source("E1", 7L, 11L, CitationTrace.fingerprint("source")))));
        when(messages.selectById(1L)).thenReturn(message);
        var doc = new KbDocument(); doc.setStatus("SUCCESS"); doc.setEnabled(1);
        when(docs.selectById(7L)).thenReturn(doc);
        var chunk = new KbDocumentChunk(); chunk.setDocumentId(7L); chunk.setEnabled(1); chunk.setChunkText("source");
        when(chunks.selectById(11L)).thenReturn(chunk);
        UserContext user = UserContext.builder().userId(3L).departmentId(4L).projectId(5L).build();
        when(visibility.canView(eq(doc), eq(user), anyList())).thenReturn(true);
        assertEquals("source", service.preview(1L, "E1", user).content());
        chunk.setChunkText("changed source");
        assertThrows(BizException.class, () -> service.preview(1L, "E1", user));
        chunk.setChunkText("source");
        verify(sessions, times(2)).requireSession(2L, 3L);
        chunk.setMetadataJson("{\"sensitivityLevel\":\"ADMIN_ONLY\"}");
        assertThrows(BizException.class, () -> service.preview(1L, "E1", user));
        chunk.setMetadataJson(null);
        when(visibility.canView(eq(doc), eq(user), anyList())).thenReturn(false);
        assertThrows(BizException.class, () -> service.preview(1L, "E1", user));
        assertThrows(BizException.class, () -> service.preview(1L, "E2", user));
    }
}

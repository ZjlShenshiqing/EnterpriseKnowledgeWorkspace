package com.zjl.knowledge.agent.evaluation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zjl.common.exception.BizException;
import com.zjl.knowledge.service.retrieval.RagRetrievalService;
import com.zjl.knowledge.service.retrieval.RetrievalResult;
import com.zjl.knowledge.web.UserContext;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ShadowComparisonServiceTest {
    @Test
    void comparesAuthorizedResultsWithoutExecutingWritesOrExposingText() throws Exception {
        var rag = mock(RagRetrievalService.class);
        var mapper = mock(EvaluationMapper.class);
        var user = UserContext.builder().userId(7L).admin(true).build();
        var one = new RetrievalResult.DocumentResult(1L, "secret title", null, null, null, null, null, Map.of(), List.of());
        var two = new RetrievalResult.DocumentResult(2L, "another", null, null, null, null, null, Map.of(), List.of());
        when(rag.retrieve("q", 5, user, 9L)).thenReturn(new RetrievalResult(List.of(one)));
        when(rag.retrieveShadow("q", 5, user, 9L, "candidate_v2")).thenReturn(new RetrievalResult(List.of(one, two)));
        var service = new ShadowComparisonService(rag, mapper, new ObjectMapper());
        var result = service.compare(9L, "q", 5, "candidate_v2", user);
        assertEquals(1, result.overlapCount());
        assertEquals(2, result.candidateCount());
        verify(mapper).insertShadow(anyLong(), eq(9L), eq("candidate_v2"), anyString(), argThat(s -> !s.contains("secret")), eq(7L));
        assertThrows(BizException.class, () -> service.compare(9L, "q", 5, "candidate_v2", UserContext.builder().userId(8L).build()));
    }
}

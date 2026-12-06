package com.zjl.knowledge.agent.evaluation;

import com.zjl.common.exception.BizException;
import com.zjl.knowledge.config.RagRetrievalProperties;
import com.zjl.knowledge.web.UserContext;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CandidateShadowServiceTest {
    @Test
    void usesOwnedReadyCandidateAndCurrentRetrievalMode() throws Exception {
        var registry = mock(CandidateGenerationRegistry.class);
        var compare = mock(ShadowComparisonService.class);
        var user = UserContext.builder().userId(7L).admin(true).build();
        var properties = new RagRetrievalProperties();
        when(registry.findShadowReady(5L, 7L)).thenReturn(new CandidateGenerationRegistry.Candidate(9L, "kb_candidate_1234567890abcdef1234567890abcdef", "HYBRID_MILVUS"));
        var expected = new ShadowComparisonService.Comparison("10", 1, 1, 1);
        when(compare.compare(9L, "q", 5, "kb_candidate_1234567890abcdef1234567890abcdef", user)).thenReturn(expected);
        var service = new CandidateShadowService(registry, compare, properties);
        assertEquals(expected, service.compare(5L, "q", 5, user));
        verify(registry).findShadowReady(5L, 7L);
        properties.setMode(RagRetrievalProperties.RetrievalMode.VECTOR_ONLY);
        assertThrows(BizException.class, () -> service.compare(5L, "q", 5, user));
        assertThrows(BizException.class, () -> service.compare(5L, "q", 5, UserContext.builder().userId(8L).build()));
    }
}

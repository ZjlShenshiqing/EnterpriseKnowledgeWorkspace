package com.zjl.knowledge.agent.evaluation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zjl.common.exception.BizException;
import com.zjl.knowledge.web.UserContext;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class EvaluationCandidateServiceTest {
    private final EvaluationMapper mapper = mock(EvaluationMapper.class);
    private final EvaluationService datasets = mock(EvaluationService.class);
    private final EvaluationCandidateService service = new EvaluationCandidateService(mapper, datasets, new ObjectMapper());
    private final UserContext admin = UserContext.builder().userId(7L).admin(true).build();

    @Test
    void reviewIsConditionalAndAudited() {
        when(mapper.reviewCandidate(eq(5L), eq("APPROVED"), eq("reason"), eq(7L))).thenReturn(1);
        service.review(5L, "APPROVED", "reason", admin);
        verify(mapper).insertCandidateAudit(anyLong(), eq(5L), eq("APPROVED"), eq("reason"), eq(7L));
        assertThrows(BizException.class, () -> service.review(6L, "APPROVED", "reason", admin));
        assertThrows(BizException.class, () -> service.review(5L, "APPROVED", "reason", UserContext.builder().userId(8L).build()));
    }

    @Test
    void publishesOnlyApprovedLockedCandidates() throws Exception {
        when(mapper.lockCandidate(5L)).thenReturn(Map.of("status", "APPROVED", "sample_json", "{\"question\":\"q\",\"anchors\":[{\"documentId\":3,\"evidence\":\"x\"}]}"));
        when(datasets.createDataset(any(), eq(admin))).thenReturn("42");
        assertEquals("42", service.publish("v1", "name", List.of(5L), admin));
        verify(mapper).lockCandidate(5L);
        when(mapper.lockCandidate(6L)).thenReturn(Map.of("status", "PENDING_REVIEW", "sample_json", "{}"));
        assertThrows(BizException.class, () -> service.publish("v2", "name", List.of(6L), admin));
        assertThrows(BizException.class, () -> service.publish("v2", "name", List.of(5L, 5L), admin));
    }

    @Test
    void candidateDetailsRequireAdminAndExposeSampleForReview() throws Exception {
        when(mapper.findCandidate(5L)).thenReturn(Map.of("id", 5L, "status", "PENDING_REVIEW", "sample_json", "{\"question\":\"q\",\"anchors\":[{\"documentId\":3,\"evidence\":\"x\"}]}"));
        var candidate = service.get(5L, admin);
        assertEquals("5", candidate.get("id"));
        assertEquals("q", ((RetrievalEvaluation.Sample) candidate.get("sample")).question());
        assertThrows(BizException.class, () -> service.get(5L, UserContext.builder().userId(8L).build()));
    }
}

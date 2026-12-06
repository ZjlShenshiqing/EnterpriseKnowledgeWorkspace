package com.zjl.knowledge.agent.evaluation;

import com.zjl.knowledge.entity.KbDocument;
import com.zjl.knowledge.mapper.KbDocumentMapper;
import com.zjl.knowledge.mapper.KbDocumentPermissionMapper;
import com.zjl.knowledge.service.DocumentVisibilityService;
import com.zjl.knowledge.service.retrieval.RagRetrievalService;
import com.zjl.knowledge.service.retrieval.RetrievalResult;
import com.zjl.knowledge.web.UserContext;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RetrievalEvaluationTest {
    @Test
    void computesRetrievalMetricsAndExcludesInaccessibleAnchors() {
        var retrieval = mock(RagRetrievalService.class);
        var documents = mock(KbDocumentMapper.class);
        var permissions = mock(KbDocumentPermissionMapper.class);
        var visibility = mock(DocumentVisibilityService.class);
        var user = UserContext.builder().userId(7L).build();
        var doc = new KbDocument(); doc.setId(10L); doc.setKbId(2L); doc.setStatus("SUCCESS"); doc.setEnabled(1);
        when(documents.selectById(10L)).thenReturn(doc);
        when(visibility.canView(eq(doc), eq(user), anyList())).thenReturn(true);
        var chunk = new RetrievalResult.ChunkResult(0, "发票 原件", 0.8f, Map.of());
        var hit = new RetrievalResult.DocumentResult(10L, "标题", null, null, null, null, null, Map.of(), List.of(chunk));
        when(retrieval.retrieve(eq("报销"), eq(5), eq(user), eq(2L))).thenReturn(new RetrievalResult(List.of(hit)));
        var engine = new RetrievalEvaluation(retrieval, documents, permissions, visibility);
        var valid = new RetrievalEvaluation.Sample("报销", List.of(new RetrievalEvaluation.Anchor(10L, "发票 原件")));
        var missing = new RetrievalEvaluation.Sample("其他", List.of(new RetrievalEvaluation.Anchor(99L, "秘密")));
        var result = engine.evaluate(List.of(valid, missing), 5, 2L, user);
        assertEquals(1, result.eligible());
        assertEquals(1, result.unsupported());
        assertEquals(1.0, result.hitRate());
        assertEquals(1.0, result.recall());
        assertEquals(1.0, result.mrr());
        assertEquals("HIT", result.samples().get(0).status());
        assertEquals(1, result.samples().get(0).firstHitRank());
        assertEquals("UNSUPPORTED", result.samples().get(1).status());
        verify(retrieval, never()).retrieve(eq("其他"), anyInt(), any(), any());
    }

    @Test
    void failedRetrievalCountsAgainstMetricsAndDeduplicatesAnchors() {
        var retrieval = mock(RagRetrievalService.class);
        var documents = mock(KbDocumentMapper.class);
        var permissions = mock(KbDocumentPermissionMapper.class);
        var visibility = mock(DocumentVisibilityService.class);
        var user = UserContext.builder().userId(7L).build();
        var doc = new KbDocument(); doc.setId(10L); doc.setKbId(2L); doc.setStatus("SUCCESS");
        when(documents.selectById(10L)).thenReturn(doc);
        when(visibility.canView(eq(doc), eq(user), anyList())).thenReturn(true);
        when(retrieval.retrieve(eq("查询"), eq(5), eq(user), eq(2L))).thenThrow(new IllegalStateException("provider"));
        var engine = new RetrievalEvaluation(retrieval, documents, permissions, visibility);
        var anchor = new RetrievalEvaluation.Anchor(10L, "证据");
        var result = engine.evaluate(List.of(new RetrievalEvaluation.Sample("查询", List.of(anchor, anchor))), 5, 2L, user);
        assertEquals(1, result.failed());
        assertEquals(1, result.eligible());
        assertEquals(0.0, result.hitRate());
        assertEquals(0.0, result.recall());
        assertEquals("FAILED", result.samples().get(0).status());
    }
}

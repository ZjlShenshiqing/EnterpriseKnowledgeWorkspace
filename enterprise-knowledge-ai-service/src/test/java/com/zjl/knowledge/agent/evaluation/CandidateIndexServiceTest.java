package com.zjl.knowledge.agent.evaluation;

import com.zjl.common.exception.BizException;
import com.zjl.knowledge.config.RagRetrievalProperties;
import com.zjl.knowledge.entity.KbDocument;
import com.zjl.knowledge.entity.KbDocumentChunk;
import com.zjl.knowledge.entity.KbKnowledgeBase;
import com.zjl.knowledge.mapper.KbDocumentChunkMapper;
import com.zjl.knowledge.mapper.KbDocumentMapper;
import com.zjl.knowledge.mapper.KbKnowledgeBaseMapper;
import com.zjl.knowledge.milvus.MilvusCollectionHelper;
import com.zjl.knowledge.service.VectorSyncService;
import com.zjl.knowledge.web.UserContext;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CandidateIndexServiceTest {
    @Test
    void buildKeepsRegisteredModeWhenConfigurationChanges() {
        var bases = mock(KbKnowledgeBaseMapper.class); var docs = mock(KbDocumentMapper.class);
        var helper = mock(MilvusCollectionHelper.class); var registry = mock(CandidateGenerationRegistry.class);
        var properties = new RagRetrievalProperties();
        when(bases.selectById(1L)).thenReturn(new KbKnowledgeBase());
        when(docs.selectList(any())).thenReturn(List.of());
        when(registry.start(eq(1L), anyString(), eq("HYBRID_MILVUS"), eq(7L), eq(0))).thenAnswer(invocation -> {
            properties.setMode(RagRetrievalProperties.RetrievalMode.VECTOR_ONLY);
            return 99L;
        });
        var service = new CandidateIndexService(bases, docs, mock(KbDocumentChunkMapper.class), helper,
                mock(VectorSyncService.class), properties, registry);
        var result = service.build(1L, UserContext.builder().userId(7L).admin(true).build());
        verify(helper).ensureHybridCollectionLoaded(result.collection());
        verify(helper, never()).ensureCollectionLoaded(anyString());
    }

    @Test
    void buildsIsolatedCandidateAndReportsFailures() {
        var docs = mock(KbDocumentMapper.class); var chunks = mock(KbDocumentChunkMapper.class);
        var bases = mock(KbKnowledgeBaseMapper.class); var helper = mock(MilvusCollectionHelper.class);
        var registry = mock(CandidateGenerationRegistry.class);
        var vectors = mock(VectorSyncService.class); var properties = new RagRetrievalProperties();
        when(bases.selectById(1L)).thenReturn(new KbKnowledgeBase());
        var a = new KbDocument(); a.setId(10L); var b = new KbDocument(); b.setId(11L);
        when(docs.selectList(any())).thenReturn(List.of(a, b));
        var chunk = new KbDocumentChunk(); chunk.setChunkText("evidence"); chunk.setEnabled(1);
        when(chunks.selectList(any())).thenReturn(List.of(chunk));
        when(vectors.shouldEmbed(any())).thenReturn(true);
        doThrow(new IllegalStateException("unavailable")).when(vectors).indexCandidateChunks(eq(b), anyList(), anyString(), any());
        when(registry.start(eq(1L), anyString(), anyString(), eq(7L), eq(2))).thenReturn(99L);
        var result = new CandidateIndexService(bases, docs, chunks, helper, vectors, properties, registry)
                .build(1L, UserContext.builder().userId(7L).admin(true).build());
        assertTrue(result.collection().startsWith("kb_candidate_"));
        assertEquals(1, result.indexed()); assertEquals(List.of("11"), result.failedDocumentIds());
        assertFalse(result.complete());
        assertFalse(result.productionReady());
        verify(helper).ensureHybridCollectionLoaded(result.collection());
        var order = inOrder(registry, helper);
        order.verify(registry).start(eq(1L), eq(result.collection()), anyString(), eq(7L), eq(2));
        order.verify(helper).ensureHybridCollectionLoaded(result.collection());
        verify(registry).finish(eq(99L), eq(1), eq(0), eq(List.of("11")));
        verify(vectors).indexCandidateChunks(eq(a), anyList(), eq(result.collection()), eq(RagRetrievalProperties.RetrievalMode.HYBRID_MILVUS));
    }

    @Test
    void nonAdminCannotCreateCandidate() {
        var bases = mock(KbKnowledgeBaseMapper.class);
        var service = new CandidateIndexService(bases, mock(KbDocumentMapper.class), mock(KbDocumentChunkMapper.class),
                mock(MilvusCollectionHelper.class), mock(VectorSyncService.class), new RagRetrievalProperties(), mock(CandidateGenerationRegistry.class));
        assertThrows(BizException.class, () -> service.build(1L, UserContext.builder().userId(8L).build()));
        verifyNoInteractions(bases);
    }

    @Test
    void collectionCreationFailureIsRecordedForRecovery() {
        var bases = mock(KbKnowledgeBaseMapper.class); var docs = mock(KbDocumentMapper.class);
        var helper = mock(MilvusCollectionHelper.class); var registry = mock(CandidateGenerationRegistry.class);
        when(bases.selectById(1L)).thenReturn(new KbKnowledgeBase());
        when(docs.selectList(any())).thenReturn(List.of());
        when(registry.start(eq(1L), anyString(), anyString(), eq(7L), eq(0))).thenReturn(99L);
        doThrow(new IllegalStateException("milvus unavailable")).when(helper).ensureHybridCollectionLoaded(anyString());
        var service = new CandidateIndexService(bases, docs, mock(KbDocumentChunkMapper.class), helper,
                mock(VectorSyncService.class), new RagRetrievalProperties(), registry);
        assertThrows(IllegalStateException.class, () -> service.build(1L, UserContext.builder().userId(7L).admin(true).build()));
        verify(registry).fail(99L);
    }

    @Test
    void onlyAdminCanReadTheirCandidateRecords() {
        var registry = mock(CandidateGenerationRegistry.class);
        var service = new CandidateIndexService(mock(KbKnowledgeBaseMapper.class), mock(KbDocumentMapper.class),
                mock(KbDocumentChunkMapper.class), mock(MilvusCollectionHelper.class), mock(VectorSyncService.class),
                new RagRetrievalProperties(), registry);
        assertThrows(BizException.class, () -> service.list(UserContext.builder().userId(7L).build()));
        verifyNoInteractions(registry);
        service.list(UserContext.builder().userId(8L).admin(true).build());
        verify(registry).list(8L);
    }
}

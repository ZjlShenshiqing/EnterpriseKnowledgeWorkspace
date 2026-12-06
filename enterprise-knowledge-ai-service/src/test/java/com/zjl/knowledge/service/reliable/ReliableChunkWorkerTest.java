package com.zjl.knowledge.service.reliable;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zjl.knowledge.entity.KbDocument;
import com.zjl.knowledge.entity.ReliableTaskLease;
import com.zjl.knowledge.mapper.KbDocumentMapper;
import com.zjl.knowledge.mapper.ReliableTaskMapper;
import com.zjl.knowledge.mapper.KbDocumentChunkMapper;
import com.zjl.knowledge.mapper.KbDocumentChunkLogMapper;
import com.zjl.knowledge.mapper.KbChunkStagingMapper;
import com.zjl.knowledge.service.DocumentChunkingService;
import com.zjl.knowledge.service.VectorSyncService;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ReliableChunkWorkerTest {
    @Test
    void retryUsesCommittedChunksInsteadOfPreparingAnotherGeneration() {
        ReliableTaskService tasks = mock(ReliableTaskService.class);
        ReliableTaskMapper mapper = mock(ReliableTaskMapper.class);
        KbDocumentMapper documents = mock(KbDocumentMapper.class);
        DocumentChunkingService chunking = mock(DocumentChunkingService.class);
        VectorSyncService vectors = mock(VectorSyncService.class);
        KbChunkStagingMapper staging = mock(KbChunkStagingMapper.class);
        when(tasks.claim(eq(10L), anyString())).thenReturn("retry");
        ReliableTaskLease prepared = new ReliableTaskLease();
        prepared.setTaskType("CHUNK_TASK");
        prepared.setPayloadJson("{\"documentId\":1,\"operatorUserId\":2}");
        prepared.setStage("VECTOR_SYNC");
        when(mapper.lockLease(10L, "retry")).thenReturn(prepared);
        KbDocument doc = new KbDocument();
        doc.setStatus("RUNNING");
        when(documents.selectForUpdate(1L)).thenReturn(doc);
        when(staging.expectedCount(10L, 1L)).thenReturn(0);
        when(staging.publishDocument(10L, 1L)).thenReturn(1);
        when(tasks.complete(10L, "retry")).thenReturn(true);
        new ReliableChunkWorker(tasks, mapper, documents, chunking, transactions(), new ObjectMapper(),
                mock(KbDocumentChunkMapper.class), mock(KbDocumentChunkLogMapper.class), vectors, staging).process(10L);
        verify(chunking, never()).prepareChunk(anyLong(), anyLong(), anyLong());
        verify(vectors).deleteDocumentVectors(any());
        verify(vectors).syncChunks(any(), any());
        verify(tasks).complete(10L, "retry");
    }

    @Test
    void staleLeaseCannotRunChunking() {
        ReliableTaskService tasks = mock(ReliableTaskService.class);
        ReliableTaskMapper mapper = mock(ReliableTaskMapper.class);
        DocumentChunkingService chunking = mock(DocumentChunkingService.class);
        TransactionTemplate tx = transactions();
        when(tasks.claim(eq(10L), anyString())).thenReturn("old");
        new ReliableChunkWorker(tasks, mapper, mock(KbDocumentMapper.class), chunking, tx,
                new ObjectMapper(), mock(KbDocumentChunkMapper.class), mock(KbDocumentChunkLogMapper.class),
                mock(VectorSyncService.class), mock(KbChunkStagingMapper.class)).process(10L);
        verifyNoInteractions(chunking);
    }

    @Test
    void locksLeaseAndDocumentBeforeRunningAndCompleting() {
        ReliableTaskService tasks = mock(ReliableTaskService.class);
        ReliableTaskMapper mapper = mock(ReliableTaskMapper.class);
        KbDocumentMapper documents = mock(KbDocumentMapper.class);
        DocumentChunkingService chunking = mock(DocumentChunkingService.class);
        when(tasks.claim(eq(10L), anyString())).thenReturn("lease");
        ReliableTaskLease row = new ReliableTaskLease();
        row.setTaskType("CHUNK_TASK");
        row.setPayloadJson("{\"documentId\":1,\"operatorUserId\":2}");
        ReliableTaskLease prepared = new ReliableTaskLease();
        prepared.setTaskType("CHUNK_TASK");
        prepared.setPayloadJson(row.getPayloadJson());
        prepared.setStage("VECTOR_SYNC");
        when(mapper.lockLease(10L, "lease")).thenReturn(row, prepared);
        KbDocument document = new KbDocument();
        document.setStatus("RUNNING");
        when(documents.selectForUpdate(1L)).thenReturn(document);
        when(chunking.prepareChunk(1L, 2L, 10L)).thenReturn(true);
        when(mapper.markChunkPrepared(10L, "lease", "VECTOR_SYNC")).thenReturn(1);
        KbChunkStagingMapper staging = mock(KbChunkStagingMapper.class);
        when(staging.expectedCount(10L, 1L)).thenReturn(0);
        when(staging.publishDocument(10L, 1L)).thenReturn(1);
        VectorSyncService vectorSync = mock(VectorSyncService.class);
        KbDocumentChunkMapper chunks = mock(KbDocumentChunkMapper.class);
        KbDocumentChunkLogMapper logs = mock(KbDocumentChunkLogMapper.class);
        when(tasks.complete(10L, "lease")).thenReturn(true);
        new ReliableChunkWorker(tasks, mapper, documents, chunking, transactions(), new ObjectMapper(),
                chunks, logs, vectorSync, staging).process(10L);
        var order = inOrder(mapper, documents, chunking, tasks, vectorSync, staging);
        order.verify(mapper).lockLease(10L, "lease");
        order.verify(documents).selectForUpdate(1L);
        order.verify(chunking).prepareChunk(1L, 2L, 10L);
        order.verify(mapper).markChunkPrepared(10L, "lease", "VECTOR_SYNC");
        order.verify(mapper).lockLease(10L, "lease");
        order.verify(vectorSync).deleteDocumentVectors(any());
        order.verify(vectorSync).syncChunks(any(), any());
        order.verify(staging).publishDocument(10L, 1L);
        order.verify(tasks).complete(10L, "lease");
    }

    private static TransactionTemplate transactions() {
        TransactionTemplate tx = mock(TransactionTemplate.class);
        when(tx.execute(any(TransactionCallback.class))).thenAnswer(invocation ->
                ((TransactionCallback<?>) invocation.getArgument(0)).doInTransaction(null));
        return tx;
    }
}

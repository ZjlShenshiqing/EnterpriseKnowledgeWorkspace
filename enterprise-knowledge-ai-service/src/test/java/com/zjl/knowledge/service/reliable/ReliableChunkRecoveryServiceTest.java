package com.zjl.knowledge.service.reliable;

import com.zjl.knowledge.entity.KbDocument;
import com.zjl.knowledge.entity.ReliableTaskLease;
import com.zjl.knowledge.mapper.KbDocumentMapper;
import com.zjl.knowledge.mapper.ReliableTaskMapper;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ReliableChunkRecoveryServiceTest {
    @Test
    void requeuesOnlyFailedDocumentWithoutAnotherActiveChunkTask() {
        ReliableTaskMapper tasks = mock(ReliableTaskMapper.class);
        KbDocumentMapper documents = mock(KbDocumentMapper.class);
        ReliableTaskLease task = new ReliableTaskLease();
        task.setId(10L);
        task.setBizId(20L);
        KbDocument doc = new KbDocument();
        doc.setStatus("FAILED");
        when(tasks.findFailedChunksForRetry(60, 100)).thenReturn(List.of(task));
        when(documents.selectForUpdate(20L)).thenReturn(doc);
        when(documents.update(eq(null), any())).thenReturn(1);
        when(tasks.requeueFailedChunk(10L)).thenReturn(1);
        assertEquals(1, new ReliableChunkRecoveryService(tasks, documents).retryFailedChunks());
        verify(tasks).requeueFailedChunk(10L);
    }

    @Test
    void doesNotRestartWhenAnotherTaskIsActive() {
        ReliableTaskMapper tasks = mock(ReliableTaskMapper.class);
        KbDocumentMapper documents = mock(KbDocumentMapper.class);
        ReliableTaskLease task = new ReliableTaskLease();
        task.setId(10L);
        task.setBizId(20L);
        KbDocument doc = new KbDocument();
        doc.setStatus("FAILED");
        when(tasks.findFailedChunksForRetry(60, 100)).thenReturn(List.of(task));
        when(documents.selectForUpdate(20L)).thenReturn(doc);
        when(tasks.countActiveChunks(20L)).thenReturn(1);
        assertEquals(0, new ReliableChunkRecoveryService(tasks, documents).retryFailedChunks());
        verify(tasks, never()).requeueFailedChunk(anyLong());
    }
}

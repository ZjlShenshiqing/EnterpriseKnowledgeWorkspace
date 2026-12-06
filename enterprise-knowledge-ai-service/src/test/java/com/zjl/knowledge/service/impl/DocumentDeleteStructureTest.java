package com.zjl.knowledge.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zjl.knowledge.entity.KbDocument;
import com.zjl.knowledge.mapper.KbDocumentChunkLogMapper;
import com.zjl.knowledge.mapper.KbDocumentChunkMapper;
import com.zjl.knowledge.mapper.KbDocumentMapper;
import com.zjl.knowledge.mapper.KbDocumentPermissionMapper;
import com.zjl.knowledge.mapper.KbChunkStagingMapper;
import com.zjl.knowledge.service.VectorSyncService;
import com.zjl.knowledge.service.reliable.ReliableTaskService;
import com.zjl.knowledge.config.MilvusProperties;
import com.zjl.knowledge.config.RagRetrievalProperties;
import com.zjl.knowledge.web.UserContext;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DocumentDeleteStructureTest {
    @Test
    void onlyEnqueuesTasksInsideOutermostTransaction() {
        KbDocumentMapper documents = mock(KbDocumentMapper.class);
        TransactionTemplate tx = mock(TransactionTemplate.class);
        ReliableTaskService tasks = mock(ReliableTaskService.class);
        KbDocument document = new KbDocument();
        document.setId(1L);
        document.setOwnerId(2L);
        when(documents.selectForUpdate(1L)).thenReturn(document);
        when(tasks.enqueue(anyString(), eq(1L), anyString(), anyString(), eq(3))).thenReturn(11L, 12L);
        when(tx.execute(any(TransactionCallback.class))).thenAnswer(invocation ->
                ((TransactionCallback<?>) invocation.getArgument(0)).doInTransaction(null));
        var service = new DocumentDeleteServiceImpl(documents, mock(KbDocumentChunkMapper.class),
                mock(KbDocumentChunkLogMapper.class), mock(KbDocumentPermissionMapper.class),
                mock(VectorSyncService.class), tx, new ObjectMapper(), tasks,
                new MilvusProperties(), new RagRetrievalProperties(), mock(KbChunkStagingMapper.class));
        TransactionSynchronizationManager.initSynchronization();
        try {
            service.deleteVisible(1L, UserContext.builder().userId(2L).build());
            assertTrue(TransactionSynchronizationManager.getSynchronizations().isEmpty());
            verify(tasks, times(2)).enqueue(eq("VECTOR_DELETE_TASK"), eq(1L), anyString(), anyString(), eq(3));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void runningDocumentCannotBeDeletedOrQueued() {
        KbDocumentMapper documents = mock(KbDocumentMapper.class);
        TransactionTemplate tx = mock(TransactionTemplate.class);
        ReliableTaskService tasks = mock(ReliableTaskService.class);
        KbDocument document = new KbDocument();
        document.setId(1L);
        document.setOwnerId(2L);
        document.setStatus("RUNNING");
        when(documents.selectForUpdate(1L)).thenReturn(document);
        when(tx.execute(any(TransactionCallback.class))).thenAnswer(invocation ->
                ((TransactionCallback<?>) invocation.getArgument(0)).doInTransaction(null));
        var service = new DocumentDeleteServiceImpl(documents, mock(KbDocumentChunkMapper.class),
                mock(KbDocumentChunkLogMapper.class), mock(KbDocumentPermissionMapper.class),
                mock(VectorSyncService.class), tx, new ObjectMapper(), tasks,
                new MilvusProperties(), new RagRetrievalProperties(), mock(KbChunkStagingMapper.class));
        assertThrows(com.zjl.common.exception.BizException.class,
                () -> service.deleteVisible(1L, UserContext.builder().userId(2L).build()));
        verifyNoInteractions(tasks);
        verify(documents, never()).deleteById(anyLong());
    }

    @Test
    void doesNotDeleteDocumentWhenCompensationCannotBePersisted() {
        KbDocumentMapper documents = mock(KbDocumentMapper.class);
        TransactionTemplate transactions = mock(TransactionTemplate.class);
        KbDocument document = new KbDocument();
        document.setId(1L);
        document.setOwnerId(2L);
        when(documents.selectForUpdate(1L)).thenReturn(document);
        when(transactions.execute(any(TransactionCallback.class))).thenAnswer(invocation ->
                ((TransactionCallback<?>) invocation.getArgument(0)).doInTransaction(null));
        ReliableTaskService tasks = mock(ReliableTaskService.class);
        when(tasks.enqueue(anyString(), eq(1L), anyString(), anyString(), eq(3)))
                .thenThrow(new IllegalStateException("database unavailable"));
        var service = new DocumentDeleteServiceImpl(documents, mock(KbDocumentChunkMapper.class),
                mock(KbDocumentChunkLogMapper.class), mock(KbDocumentPermissionMapper.class),
                mock(VectorSyncService.class), transactions, new ObjectMapper(),
                tasks, new MilvusProperties(), new RagRetrievalProperties(), mock(KbChunkStagingMapper.class));
        assertThrows(IllegalStateException.class,
                () -> service.deleteVisible(1L, UserContext.builder().userId(2L).build()));
        verify(documents, never()).deleteById(anyLong());
    }

    @Test
    void enqueuesBothDocumentAndStructureDeletes() {
        KbDocumentMapper documents = mock(KbDocumentMapper.class);
        TransactionTemplate transactions = mock(TransactionTemplate.class);
        KbDocument document = new KbDocument();
        document.setId(1L);
        document.setOwnerId(2L);
        document.setFileUrl("pdf");
        document.setMetadata("{\"parentChildJsonUrl\":\"structure\"}");
        when(documents.selectForUpdate(1L)).thenReturn(document);
        when(transactions.execute(any(TransactionCallback.class))).thenAnswer(invocation -> {
            TransactionCallback<?> action = invocation.getArgument(0);
            return action.doInTransaction(null);
        });
        ReliableTaskService tasks = mock(ReliableTaskService.class);
        when(tasks.enqueue(anyString(), eq(1L), anyString(), anyString(), eq(3))).thenReturn(11L, 12L, 13L, 14L);
        var service = new DocumentDeleteServiceImpl(documents, mock(KbDocumentChunkMapper.class),
                mock(KbDocumentChunkLogMapper.class), mock(KbDocumentPermissionMapper.class),
                mock(VectorSyncService.class), transactions, new ObjectMapper(), tasks,
                new MilvusProperties(), new RagRetrievalProperties(), mock(KbChunkStagingMapper.class));
        service.deleteVisible(1L, UserContext.builder().userId(2L).build());
        verify(tasks, times(2)).enqueue(eq("OBJECT_DELETE_TASK"), eq(1L), anyString(), anyString(), eq(3));
        verify(tasks, times(2)).enqueue(eq("VECTOR_DELETE_TASK"), eq(1L), anyString(), anyString(), eq(3));
    }
}

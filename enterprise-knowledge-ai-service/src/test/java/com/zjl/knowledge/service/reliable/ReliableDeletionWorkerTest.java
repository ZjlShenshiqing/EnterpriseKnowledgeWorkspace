package com.zjl.knowledge.service.reliable;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zjl.knowledge.entity.ReliableTaskLease;
import com.zjl.knowledge.mapper.ReliableTaskMapper;
import com.zjl.knowledge.milvus.MilvusVectorWriter;
import com.zjl.knowledge.service.FileStorageService;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ReliableDeletionWorkerTest {
    @Test
    void failedExternalDeleteIsRecordedForRetry() throws Exception {
        ReliableTaskService tasks = mock(ReliableTaskService.class);
        ReliableTaskMapper mapper = mock(ReliableTaskMapper.class);
        FileStorageService storage = mock(FileStorageService.class);
        TransactionTemplate tx = mock(TransactionTemplate.class);
        when(tasks.claim(eq(10L), anyString())).thenReturn("lease");
        ReliableTaskLease row = new ReliableTaskLease();
        row.setTaskType("OBJECT_DELETE_TASK");
        row.setPayloadJson("{\"objectKey\":\"key\"}");
        when(mapper.lockLease(10L, "lease")).thenReturn(row);
        doThrow(new java.io.IOException("offline")).when(storage).delete("key");
        when(tx.execute(any(TransactionCallback.class))).thenAnswer(invocation ->
                ((TransactionCallback<?>) invocation.getArgument(0)).doInTransaction(null));
        new ReliableDeletionWorker(tasks, mapper, storage, mock(MilvusVectorWriter.class), tx,
                new ObjectMapper()).process(10L);
        verify(tasks).fail(eq(10L), eq("lease"), eq("DELETE_FAILED"), anyString(), eq(30));
        verify(tasks, never()).complete(anyLong(), anyString());
    }

    @Test
    void deletesObjectOnlyWhileCurrentLeaseIsLocked() throws Exception {
        ReliableTaskService tasks = mock(ReliableTaskService.class);
        ReliableTaskMapper mapper = mock(ReliableTaskMapper.class);
        FileStorageService storage = mock(FileStorageService.class);
        TransactionTemplate tx = mock(TransactionTemplate.class);
        when(tasks.claim(eq(10L), anyString())).thenReturn("lease");
        ReliableTaskLease row = new ReliableTaskLease();
        row.setTaskType("OBJECT_DELETE_TASK");
        row.setPayloadJson("{\"objectKey\":\"key\"}");
        when(mapper.lockLease(10L, "lease")).thenReturn(row);
        when(tasks.complete(10L, "lease")).thenReturn(true);
        when(tx.execute(any(TransactionCallback.class))).thenAnswer(invocation ->
                ((TransactionCallback<?>) invocation.getArgument(0)).doInTransaction(null));

        new ReliableDeletionWorker(tasks, mapper, storage, mock(MilvusVectorWriter.class), tx,
                new ObjectMapper()).process(10L);

        var order = inOrder(mapper, storage, tasks);
        order.verify(mapper).lockLease(10L, "lease");
        order.verify(storage).delete("key");
        order.verify(tasks).complete(10L, "lease");
    }

    @Test
    void expiredLeaseNeverPerformsSideEffects() throws Exception {
        ReliableTaskService tasks = mock(ReliableTaskService.class);
        ReliableTaskMapper mapper = mock(ReliableTaskMapper.class);
        FileStorageService storage = mock(FileStorageService.class);
        TransactionTemplate tx = mock(TransactionTemplate.class);
        when(tasks.claim(eq(10L), anyString())).thenReturn("old");
        when(tx.execute(any(TransactionCallback.class))).thenAnswer(invocation ->
                ((TransactionCallback<?>) invocation.getArgument(0)).doInTransaction(null));
        new ReliableDeletionWorker(tasks, mapper, storage, mock(MilvusVectorWriter.class), tx,
                new ObjectMapper()).process(10L);
        verifyNoInteractions(storage);
        verify(tasks, never()).complete(anyLong(), anyString());
    }
}

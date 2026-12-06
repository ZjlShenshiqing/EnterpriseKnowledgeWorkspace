package com.zjl.knowledge.scheduler;

import com.zjl.knowledge.mapper.ReliableTaskMapper;
import com.zjl.knowledge.service.reliable.ReliableChunkWorker;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.ArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import static org.mockito.Mockito.*;

class ReliableChunkSchedulerTest {
    @Test
    void rejectsBusyDispatchWithoutRunningWorkOnSchedulerThread() {
        var mapper = mock(ReliableTaskMapper.class);
        var worker = mock(ReliableChunkWorker.class);
        when(mapper.findDueChunks(10)).thenReturn(List.of(1L, 2L));
        Executor busy = task -> { throw new RejectedExecutionException("busy"); };
        new ReliableChunkScheduler(mapper, worker, busy).dispatch();
        verifyNoInteractions(worker);
        verify(mapper).findDueChunks(10);
    }

    @Test
    void dispatchDoesNotWaitForWorkerCompletion() {
        var mapper = mock(ReliableTaskMapper.class);
        var worker = mock(ReliableChunkWorker.class);
        when(mapper.findDueChunks(10)).thenReturn(List.of(1L, 2L));
        var pending = new ArrayList<Runnable>();
        new ReliableChunkScheduler(mapper, worker, pending::add).dispatch();
        verifyNoInteractions(worker);
        org.junit.jupiter.api.Assertions.assertEquals(2, pending.size());
        pending.get(0).run();
        verify(worker).process(1L);
    }
}

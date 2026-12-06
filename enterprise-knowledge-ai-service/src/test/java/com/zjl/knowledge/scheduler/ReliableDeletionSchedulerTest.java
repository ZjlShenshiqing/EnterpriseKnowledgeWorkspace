package com.zjl.knowledge.scheduler;

import com.zjl.knowledge.mapper.ReliableTaskMapper;
import com.zjl.knowledge.service.reliable.ReliableDeletionWorker;
import com.zjl.knowledge.service.reliable.ReliableTaskService;
import com.zjl.knowledge.service.reliable.ReliableChunkRecoveryService;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.mockito.Mockito.*;

class ReliableDeletionSchedulerTest {
    @Test
    void schedulerAndItsExecutorCanBeCreatedBySpring() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.registerBean(ReliableTaskService.class, () -> mock(ReliableTaskService.class));
            context.registerBean(ReliableTaskMapper.class, () -> mock(ReliableTaskMapper.class));
            context.registerBean(ReliableDeletionWorker.class, () -> mock(ReliableDeletionWorker.class));
            context.registerBean(ReliableChunkRecoveryService.class, () -> mock(ReliableChunkRecoveryService.class));
            context.register(ReliableDeletionScheduler.class);
            context.refresh();
            org.junit.jupiter.api.Assertions.assertNotNull(context.getBean(ReliableDeletionScheduler.class));
            org.junit.jupiter.api.Assertions.assertNotNull(context.getBean("reliableDeletionExecutor"));
        }
    }

    @Test
    void stuckDeleteDoesNotBlockRecoveryScheduler() throws Exception {
        var tasks = mock(ReliableTaskService.class);
        var mapper = mock(ReliableTaskMapper.class);
        var worker = mock(ReliableDeletionWorker.class);
        var recovery = mock(ReliableChunkRecoveryService.class);
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(mapper.findDueDeletions(100)).thenReturn(List.of(1L));
        doAnswer(call -> { started.countDown(); release.await(); return null; }).when(worker).process(1L);
        var deletionExecutor = Executors.newSingleThreadExecutor();
        var scheduler = new ReliableDeletionScheduler(tasks, mapper, worker, recovery, deletionExecutor);
        var runner = Executors.newSingleThreadExecutor();
        try {
            var result = runner.submit(scheduler::recoverAndDispatch);
            org.junit.jupiter.api.Assertions.assertTrue(started.await(2, TimeUnit.SECONDS));
            result.get(1, TimeUnit.SECONDS);
        } finally {
            release.countDown();
            runner.shutdownNow();
            deletionExecutor.shutdownNow();
        }
    }

    @Test
    void recoversBeforeDispatchAndContinuesAfterOneFailure() {
        ReliableTaskService tasks = mock(ReliableTaskService.class);
        ReliableTaskMapper mapper = mock(ReliableTaskMapper.class);
        ReliableDeletionWorker worker = mock(ReliableDeletionWorker.class);
        ReliableChunkRecoveryService chunkRecovery = mock(ReliableChunkRecoveryService.class);
        when(mapper.findDueDeletions(100)).thenReturn(List.of(1L, 2L));
        doThrow(new IllegalStateException("unavailable")).when(worker).process(1L);
        new ReliableDeletionScheduler(tasks, mapper, worker, chunkRecovery, Runnable::run).recoverAndDispatch();
        var order = inOrder(tasks, mapper, worker, chunkRecovery);
        order.verify(tasks).recoverExpired(600, 30, 100);
        order.verify(chunkRecovery).retryFailedChunks();
        order.verify(mapper).requeueFailedDeletions(60);
        order.verify(mapper).findDueDeletions(100);
        order.verify(worker).process(1L);
        order.verify(worker).process(2L);
    }
}

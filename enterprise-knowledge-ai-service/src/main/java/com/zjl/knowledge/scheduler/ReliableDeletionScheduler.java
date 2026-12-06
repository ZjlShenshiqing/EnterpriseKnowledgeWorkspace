package com.zjl.knowledge.scheduler;

import com.zjl.knowledge.mapper.ReliableTaskMapper;
import com.zjl.knowledge.service.reliable.ReliableDeletionWorker;
import com.zjl.knowledge.service.reliable.ReliableTaskService;
import com.zjl.knowledge.service.reliable.ReliableChunkRecoveryService;
import org.springframework.beans.factory.annotation.Qualifier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** 定期恢复并派发已持久化的外部删除任务。 */
@Slf4j
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(prefix = "app.knowledge.reliable-task", name = "enabled", havingValue = "true", matchIfMissing = true)
public class ReliableDeletionScheduler {
    private final ReliableTaskService tasks;
    private final ReliableTaskMapper mapper;
    private final ReliableDeletionWorker worker;
    private final ReliableChunkRecoveryService chunkRecovery;
    private final Executor deletionExecutor;

    public ReliableDeletionScheduler(ReliableTaskService tasks, ReliableTaskMapper mapper, ReliableDeletionWorker worker,
                                     ReliableChunkRecoveryService chunkRecovery,
                                     @Qualifier("reliableDeletionExecutor") Executor deletionExecutor) {
        this.tasks = tasks;
        this.mapper = mapper;
        this.worker = worker;
        this.chunkRecovery = chunkRecovery;
        this.deletionExecutor = deletionExecutor;
    }

    /** 隔离删除执行线程，避免外部存储挂起阻塞租约扫描。 */
    @Bean(name = "reliableDeletionExecutor", destroyMethod = "shutdown")
    public static ExecutorService reliableDeletionExecutor() {
        return new ThreadPoolExecutor(2, 2, 0, TimeUnit.MILLISECONDS, new SynchronousQueue<>());
    }

    /** 隔离定时任务线程，避免单个外部调用阻塞全部定时任务。 */
    @Bean(name = "taskScheduler")
    public ThreadPoolTaskScheduler taskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(2);
        scheduler.setThreadNamePrefix("knowledge-scheduler-");
        return scheduler;
    }

    /** 限制耗时分块并发，线程占满时留待下次扫描。 */
    @Bean(name = "reliableChunkExecutor", destroyMethod = "shutdown")
    public ExecutorService reliableChunkExecutor() {
        return new ThreadPoolExecutor(2, 2, 0, TimeUnit.MILLISECONDS, new SynchronousQueue<>());
    }

    /** 回收过期租约并逐个执行到期任务。 */
    @Scheduled(fixedDelayString = "${app.knowledge.reliable-task.poll-interval-ms:30000}")
    public void recoverAndDispatch() {
        try {
            tasks.recoverExpired(600, 30, 100);
            chunkRecovery.retryFailedChunks();
            mapper.requeueFailedDeletions(60);
            for (Long id : mapper.findDueDeletions(100)) {
                try {
                    deletionExecutor.execute(() -> {
                        try {
                            worker.process(id);
                        } catch (Exception ex) {
                            log.warn("可靠删除任务执行失败: taskId={}", id, ex);
                        }
                    });
                } catch (RejectedExecutionException ex) {
                    log.warn("删除执行线程已满，等待下次扫描: taskId={}", id);
                    break;
                }
            }
        } catch (Exception ex) {
            log.warn("可靠删除任务扫描失败", ex);
        }
    }
}

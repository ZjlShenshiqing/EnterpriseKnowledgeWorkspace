package com.zjl.knowledge.scheduler;

import com.zjl.knowledge.mapper.ReliableTaskMapper;
import com.zjl.knowledge.service.reliable.ReliableChunkWorker;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/** 派发事务中持久化的文档分块任务。 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "app.knowledge.reliable-task", name = "enabled", havingValue = "true", matchIfMissing = true)
public class ReliableChunkScheduler {
    private final ReliableTaskMapper mapper;
    private final ReliableChunkWorker worker;
    private final Executor executor;

    /** 单独派发耗时工作，扫描线程不执行外部调用。 */
    public ReliableChunkScheduler(ReliableTaskMapper mapper, ReliableChunkWorker worker,
                                  @Qualifier("reliableChunkExecutor") Executor executor) {
        this.mapper = mapper;
        this.worker = worker;
        this.executor = executor;
    }

    /** 逐个领取到期分块任务。 */
    @Scheduled(fixedDelayString = "${app.knowledge.reliable-task.poll-interval-ms:30000}")
    public void dispatch() {
        try {
            for (Long id : mapper.findDueChunks(10)) {
                try {
                    executor.execute(() -> {
                        try {
                            worker.process(id);
                        } catch (Exception ex) {
                            log.warn("分块任务执行失败: taskId={}", id, ex);
                        }
                    });
                } catch (RejectedExecutionException ex) {
                    log.warn("分块执行线程已满，等待下次扫描: taskId={}", id);
                    break;
                }
            }
        } catch (Exception ex) {
            log.warn("分块任务扫描失败", ex);
        }
    }
}

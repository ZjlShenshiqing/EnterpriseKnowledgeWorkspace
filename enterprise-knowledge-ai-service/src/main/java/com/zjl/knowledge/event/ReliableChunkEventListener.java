package com.zjl.knowledge.event;

import com.zjl.knowledge.service.reliable.ReliableChunkWorker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** 在事务提交后快速派发持久化分块任务。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReliableChunkEventListener {
    private final ReliableChunkWorker worker;

    /** 事件丢失时由定时任务扫描补偿。 */
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRequested(ReliableChunkRequestedEvent event) {
        try {
            worker.process(event.taskId());
        } catch (Exception ex) {
            log.warn("分块任务等待定时恢复: taskId={}", event.taskId(), ex);
        }
    }
}

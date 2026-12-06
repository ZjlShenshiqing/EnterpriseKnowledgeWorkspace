package com.zjl.knowledge.config;

import io.grpc.Context;
import java.util.concurrent.Callable;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** 为每次 Milvus 调用创建独立的 gRPC 截止时间。 */
public final class MilvusRpcDeadline {
    private static final ScheduledExecutorService TIMER = timer();

    private MilvusRpcDeadline() {}

    private static ScheduledExecutorService timer() {
        ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1, r -> {
            Thread thread = new Thread(r, "milvus-deadline");
            thread.setDaemon(true);
            return thread;
        });
        executor.setRemoveOnCancelPolicy(true);
        return executor;
    }

    /** 在当前上下文执行一次有界 RPC，结束时释放定时器。 */
    public static <T> T call(long milliseconds, Callable<T> action) throws Exception {
        if (milliseconds <= 0) return action.call();
        try (Context.CancellableContext context = Context.current().withDeadlineAfter(milliseconds, TimeUnit.MILLISECONDS, TIMER)) {
            return context.call(action);
        }
    }
}

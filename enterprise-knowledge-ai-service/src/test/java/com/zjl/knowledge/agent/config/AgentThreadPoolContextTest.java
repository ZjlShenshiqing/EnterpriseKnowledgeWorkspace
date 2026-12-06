package com.zjl.knowledge.agent.config;

import com.zjl.common.trace.TraceIdHolder;
import com.zjl.knowledge.config.ContextPropagatingTaskDecorator;
import com.zjl.knowledge.web.UserContext;
import com.zjl.knowledge.web.UserContextHolder;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AgentThreadPoolContextTest {

    @Test
    void carriesUserProjectAndTraceToWorker() throws Exception {
        ExecutorService executor = new AgentThreadPoolConfig(new AgentProperties(),
                new ContextPropagatingTaskDecorator()).agentExecutor();
        try {
            UserContextHolder.set(UserContext.builder().userId(1L).projectId(2L).build());
            MDC.put(TraceIdHolder.key(), "trace-1");
            assertEquals("1:2:trace-1", executor.submit(() -> UserContextHolder.get().getUserId()
                    + ":" + UserContextHolder.get().getProjectId() + ":" + MDC.get(TraceIdHolder.key()))
                    .get(5, TimeUnit.SECONDS));
        } finally {
            UserContextHolder.clear();
            MDC.remove(TraceIdHolder.key());
            executor.shutdownNow();
        }
    }
}

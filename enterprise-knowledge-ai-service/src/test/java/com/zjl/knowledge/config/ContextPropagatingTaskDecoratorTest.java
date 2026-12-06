package com.zjl.knowledge.config;

import com.zjl.common.trace.TraceIdHolder;
import com.zjl.knowledge.web.UserContext;
import com.zjl.knowledge.web.UserContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import static org.junit.jupiter.api.Assertions.*;

class ContextPropagatingTaskDecoratorTest {

    @AfterEach
    void clear() {
        UserContextHolder.clear();
        MDC.clear();
    }

    @Test
    void capturesSubmissionContextAndRestoresWorkerContextOnFailure() {
        UserContext submitter = UserContext.builder().userId(1L).projectId(2L).build();
        UserContext worker = UserContext.builder().userId(3L).projectId(4L).build();
        UserContextHolder.set(submitter);
        MDC.put(TraceIdHolder.key(), "request-trace");
        Runnable task = new ContextPropagatingTaskDecorator().decorate(() -> {
            assertSame(submitter, UserContextHolder.get());
            assertEquals(2L, UserContextHolder.get().getProjectId());
            assertEquals("request-trace", MDC.get(TraceIdHolder.key()));
            throw new IllegalStateException("failed");
        });
        UserContextHolder.set(worker);
        MDC.put(TraceIdHolder.key(), "worker-trace");
        assertThrows(IllegalStateException.class, task::run);
        assertSame(worker, UserContextHolder.get());
        assertEquals("worker-trace", MDC.get(TraceIdHolder.key()));
    }

    @Test
    void emptySubmissionDoesNotInheritWorkerIdentity() {
        Runnable task = new ContextPropagatingTaskDecorator().decorate(() -> {
            assertNull(UserContextHolder.get());
            assertNull(MDC.get(TraceIdHolder.key()));
        });
        UserContextHolder.set(UserContext.builder().userId(3L).build());
        MDC.put(TraceIdHolder.key(), "worker-trace");
        task.run();
        assertEquals(3L, UserContextHolder.get().getUserId());
        assertEquals("worker-trace", MDC.get(TraceIdHolder.key()));
    }
}

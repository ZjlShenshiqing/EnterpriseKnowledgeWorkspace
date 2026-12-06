package com.zjl.knowledge.config;

import io.grpc.Context;
import org.junit.jupiter.api.Test;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

class MilvusRpcDeadlineTest {
    @Test
    void eachCallGetsFreshDeadlineAndRestoresContext() throws Exception {
        Context original = Context.current();
        long first = MilvusRpcDeadline.call(100, () -> Context.current().getDeadline().timeRemaining(TimeUnit.MILLISECONDS));
        Thread.sleep(150);
        long second = MilvusRpcDeadline.call(100, () -> Context.current().getDeadline().timeRemaining(TimeUnit.MILLISECONDS));
        assertTrue(first > 0);
        assertTrue(second > 0);
        assertSame(original, Context.current());
    }
}

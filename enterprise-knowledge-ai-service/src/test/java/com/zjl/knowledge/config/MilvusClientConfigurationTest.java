package com.zjl.knowledge.config;

import io.milvus.v2.client.ConnectConfig;
import io.milvus.v2.client.MilvusClientV2;
import org.junit.jupiter.api.Test;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mockConstruction;

class MilvusClientConfigurationTest {
    @Test
    void longLivedClientDoesNotAttachAbsoluteDeadlineAtConstruction() {
        var properties = new MilvusProperties();
        properties.setRpcDeadlineMs(50);
        var deadline = new AtomicLong(-1);
        try (var construction = mockConstruction(MilvusClientV2.class,
                (client, context) -> deadline.set(((ConnectConfig) context.arguments().get(0)).getRpcDeadlineMs()))) {
            new MilvusClientConfiguration().milvusClientV2(properties);
            assertEquals(1, construction.constructed().size());
            assertEquals(0L, deadline.get());
        }
    }
}

package com.zjl.knowledge.config;

import io.milvus.v2.service.collection.request.HasCollectionReq;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "KNOWLEDGE_TEST_MILVUS_URI", matches = ".+")
class MilvusDeadlineIntegrationTest {
    @Test
    void clientContinuesToWorkAfterPreviousDeadlineWindow() throws Exception {
        String uri = System.getenv("KNOWLEDGE_TEST_MILVUS_URI");
        assertEquals("http://127.0.0.1:19530", uri);
        var properties = new MilvusProperties(); properties.setUri(uri); properties.setRpcDeadlineMs(1000);
        var client = new MilvusClientConfiguration().milvusClientV2(properties);
        try {
            var request = HasCollectionReq.builder().collectionName("ekw_test_absent_" + UUID.randomUUID().toString().replace("-", "")).build();
            assertFalse(MilvusRpcDeadline.call(1000, () -> client.hasCollection(request)));
            Thread.sleep(1200);
            assertFalse(MilvusRpcDeadline.call(1000, () -> client.hasCollection(request)));
        } finally {
            client.close();
        }
    }
}

package com.zjl.knowledge.metadata;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ChunkMetadataExtensionTest {
    @Test
    void retainsSensitivityAndUnknownFieldsWhenMetadataIsReadAndUpdated() {
        ChunkMetadata metadata = ChunkMetadata.fromJson("{\"sensitivityLevel\":\"ADMIN_ONLY\","
                + "\"parentNodeId\":\"p1\",\"sourceChildId\":\"c1\"}");
        assertNotNull(metadata);
        assertEquals("ADMIN_ONLY", metadata.getSensitivityLevel());
        metadata.setSensitivityLevel("ALL");
        ChunkMetadata updated = ChunkMetadata.fromJson(metadata.toJson());
        assertEquals("ALL", updated.getSensitivityLevel());
        assertEquals("p1", updated.toMap().get("parentNodeId"));
        assertEquals("c1", updated.toMap().get("sourceChildId"));
    }
}
